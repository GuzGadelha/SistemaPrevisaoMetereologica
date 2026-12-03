package dashboard;

import common.Config;
import common.Log;
import common.RequisicaoBootstrap;
import common.RespostaBootstrap;
import compute.ComputeService;

import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

/**
 * Dashboard - cliente (Defesa Civil) que consome o estado do Datacenter.
 *
 * <p>Fluxo pedido no enunciado:</p>
 * <ol>
 *   <li><b>Bootstrap/autenticacao</b> - o operador se autentica no Servico
 *       Unificado e recebe o endereco da replica lider.</li>
 *   <li><b>Consumo via RMI</b> - obtem o stub do {@link ComputeService} do lider
 *       e consulta status das zonas, analises e eventos.</li>
 *   <li><b>Failover automatico</b> - se o lider cair (CT-05), a chamada RMI
 *       falha; o Dashboard redescobre o novo lider e reconecta sem perder o
 *       historico de graficos (que esta replicado nos Storage Nodes).</li>
 * </ol>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #id} e {@link #senha} - credenciais do operador.</li>
 *   <li>{@link #rmiPortaLider} - porta RMI da replica lider atual.</li>
 *   <li>{@link #rodando} - flag do laco de monitoramento.</li>
 * </ul>
 */
public class Dashboard implements Runnable {

    private final String id;
    private final String senha;
    private volatile boolean rodando = true;
    private volatile int rmiPortaLider = Config.COMPUTE_RMI_PORTS[0];

    public Dashboard(String id, String senha) {
        this.id = id;
        this.senha = senha;
    }

    public void parar() {
        rodando = false;
    }

    /**
     * Ponto de entrada para executar o Dashboard como processo independente:
     * {@code java -cp out dashboard.Dashboard}.
     */
    public static void main(String[] args) {
        new Dashboard("operador_defesa_civil", "senha123").run();
    }

    @Override
    public void run() {
        if (!bootstrap()) {
            Log.evento(id, "autenticacao falhou; dashboard encerrado.");
            return;
        }

        Log.info(id, "monitorando o Datacenter (failover automatico ativo)");

        while (rodando) {
            try {
                ComputeService lider = conectar();
                if (lider != null) {
                    Log.info(id, "[" + lider.getNome() + "] " + lider.getStatusZonas());
                    for (String evento : lider.getEventos()) {
                        // eventos ja sao exibidos quando ocorrem; aqui apenas reconecta
                    }
                }
            } catch (Exception e) {
                Log.erro(id, "lider indisponivel, tentando failover: " + e.getMessage());
            }

            try {
                Thread.sleep(3000 / Math.max(1, Config.FATOR_TEMPO));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Fase 1: autenticacao e roteamento via Servico Unificado. */
    private boolean bootstrap() {
        try (Socket socket = new Socket(Config.HOST, Config.AUTH_TCP_PORT);
             ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

            saida.writeObject(new RequisicaoBootstrap(id, senha, RequisicaoBootstrap.TIPO_DASHBOARD));
            saida.flush();
            RespostaBootstrap resp = (RespostaBootstrap) entrada.readObject();

            if (!resp.isSucesso()) {
                Log.evento(id, "rejeitado: " + resp.getMensagem());
                return false;
            }
            rmiPortaLider = resp.getPortaDestino();
            Log.info(id, "autenticado (token " + resp.getToken().getValor()
                    + ") e roteado para o lider " + resp.getNomeDestino());
            return true;

        } catch (Exception e) {
            Log.erro(id, "falha no bootstrap: " + e.getMessage());
            return false;
        }
    }

    /**
     * Conecta ao lider atual, realizando failover se necessario. Primeiro
     * consulta o Servico Unificado; se falhar, varre as 3 replicas procurando a
     * que responde {@code isLider() == true}.
     *
     * @return o stub do lider, ou {@code null} se nenhum lider estiver acessivel
     */
    private ComputeService conectar() {
        // 1) Tenta o lider conhecido (anunciado pelo Servico Unificado).
        ComputeService stub = lookup(rmiPortaLider);
        if (stub != null && ehLider(stub)) {
            return stub;
        }

        // 2) Redescobre via Servico Unificado.
        int novaPorta = descobrirLider();
        if (novaPorta > 0 && novaPorta != rmiPortaLider) {
            Log.evento(id, "failover: lider mudou para porta RMI " + novaPorta);
            rmiPortaLider = novaPorta;
        }
        stub = lookup(rmiPortaLider);
        if (stub != null && ehLider(stub)) {
            return stub;
        }

        // 3) Varre todas as replicas como ultimo recurso.
        for (int porta : Config.COMPUTE_RMI_PORTS) {
            stub = lookup(porta);
            if (stub != null && ehLider(stub)) {
                Log.evento(id, "failover: lider encontrado na porta RMI " + porta);
                rmiPortaLider = porta;
                return stub;
            }
        }
        return null;
    }

    private ComputeService lookup(int porta) {
        try {
            Registry registro = LocateRegistry.getRegistry(Config.HOST, porta);
            return (ComputeService) registro.lookup("Compute");
        } catch (Exception e) {
            return null;
        }
    }

    private boolean ehLider(ComputeService stub) {
        try {
            return stub.isLider();
        } catch (Exception e) {
            return false;
        }
    }

    /** Consulta o Servico Unificado pelo lider atual (porta RMI). */
    private int descobrirLider() {
        try (Socket socket = new Socket(Config.HOST, Config.AUTH_TCP_PORT);
             ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

            // Reautentica como DASHBOARD: o Servico Unificado devolve a porta
            // RMI da replica lider (nao a TCP, que e usada pelas Bordas).
            saida.writeObject(new RequisicaoBootstrap(id, senha, RequisicaoBootstrap.TIPO_DASHBOARD));
            saida.flush();
            RespostaBootstrap resp = (RespostaBootstrap) entrada.readObject();
            return resp.getPortaDestino();

        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Executa as duas consultas analiticas pedidas no roteiro de avaliacao:
     * Risco de Alagamento e Auditoria de Saude dos 10 sensores.
     */
    public void executarConsultas() {
        ComputeService lider = conectar();
        if (lider == null) {
            Log.erro(id, "nao foi possivel conectar a um lider para as consultas.");
            return;
        }
        try {
            Log.info(id, "=== CONSULTA 1 ===");
            Log.info(id, lider.consultaRiscoAlagamento());
            Log.info(id, "=== CONSULTA 2 ===");
            Log.info(id, lider.consultaAuditoriaSaude());
        } catch (Exception e) {
            Log.erro(id, "falha nas consultas: " + e.getMessage());
        }
    }
}

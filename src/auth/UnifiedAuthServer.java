package auth;

import common.AnuncioLider;
import common.Config;
import common.Log;
import common.PedidoLider;
import common.RequisicaoBootstrap;
import common.RespostaBootstrap;
import common.ServidorTempo;
import common.TokenSessao;

import java.io.EOFException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UnifiedAuthServer - Servico Unificado de Localizacao e Autenticacao.
 *
 * <p>Implementa o padrao "Control Plane / API Gateway de Bootstrap" descrito no
 * enunciado: em uma unica requisicao inicial, valida as credenciais, emite o
 * token de sessao e devolve o endereco/porta para onde o componente deve ir
 * (Borda-Norte, Borda-Sul ou a replica Lider do Datacenter). Isso reduz a
 * latencia e o numero de chamadas de rede dos microcontroladores.</p>
 *
 * <p>Tambem hospeda o {@link ServidorTempo} (UDP), que funciona como o "relogio
 * mestre" para a sincronizacao de relogios fisicos (Cristian/NTP - CT-04).</p>
 *
 * <p><b>Estrutura e funcionamento:</b></p>
 * <ul>
 *   <li>O laco principal ({@link #run}) aceita conexoes TCP e cria uma thread
 *       {@link AtendimentoBootstrap} por cliente (servidor multithread, como na
 *       pratica 3.4 do professor).</li>
 *   <li>{@link #credenciais} e um {@link ConcurrentHashMap} (colecao thread-safe
 *       vista nas praticas offline 1) com {@code usuario -> senha}.</li>
 *   <li>{@link #lider} guarda o {@link AnuncioLider} da replica lider atual;
 *       comeca apontando para o {@code Server-1} (lider inicial) e e atualizado
 *       quando uma replica anuncia a eleicao.</li>
 * </ul>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #credenciais} - mapa de credenciais validas.</li>
 *   <li>{@link #lider} - anuncio do lider atual do Compute.</li>
 *   <li>{@link #rodando} - flag do laco de aceitacao de conexoes.</li>
 * </ul>
 */
public class UnifiedAuthServer implements Runnable {

    /** Credenciais validas: usuario -> senha. */
    private final Map<String, String> credenciais = new ConcurrentHashMap<>();

    /** Anuncio da replica lider atual do Datacenter. */
    private volatile AnuncioLider lider;

    private volatile boolean rodando = true;
    private final int porta;

    /**
     * @param porta porta TCP do servico de bootstrap.
     */
    public UnifiedAuthServer(int porta) {
        this.porta = porta;
        // Lider inicial: Server-1 (replicado em Config).
        this.lider = new AnuncioLider(Config.COMPUTE_NAMES[0],
                Config.COMPUTE_TCP_PORTS[0], Config.COMPUTE_RMI_PORTS[0], 0);
    }

    /**
     * Registra uma credencial valida.
     *
     * @param usuario identificador do componente
     * @param senha   segredo associado
     */
    public void registrar(String usuario, String senha) {
        credenciais.put(usuario, senha);
    }

    /**
     * Registra as credenciais padrao do sistema: os 10 sensores (senha
     * {@code senha123}) e o operador da Defesa Civil ({@code senha123}).
     */
    public void registrarCredenciaisPadrao() {
        for (String id : Config.idsSensores()) {
            registrar(id, "senha123");
        }
        registrar("operador_defesa_civil", "senha123");
    }

    /** @return anuncio do lider atual. */
    public AnuncioLider getLider() {
        return lider;
    }

    @Override
    public void run() {
        try (ServerSocket serverSocket = new ServerSocket(porta)) {
            Log.info(Config.AUTH_NAME, "Servico Unificado pronto na porta TCP " + porta
                    + " (bootstrap) e tempo na UDP " + Config.AUTH_TIME_UDP_PORT);

            while (rodando) {
                Socket socket = serverSocket.accept();
                Thread t = new Thread(new AtendimentoBootstrap(socket), "auth-cliente");
                t.start();
            }
        } catch (Exception e) {
            Log.erro(Config.AUTH_NAME, "encerrado: " + e.getMessage());
        }
    }

    /** Encerra o laco de aceitacao. */
    public void parar() {
        rodando = false;
    }

    /**
     * Ponto de entrada para executar o Servico Unificado como processo
     * independente: {@code java -cp out auth.UnifiedAuthServer}. Inicia tambem
     * o servidor de tempo (UDP) no mesmo processo.
     */
    public static void main(String[] args) {
        UnifiedAuthServer server = new UnifiedAuthServer(Config.AUTH_TCP_PORT);
        server.registrarCredenciaisPadrao();
        new Thread(new ServidorTempo(Config.AUTH_TIME_UDP_PORT), "tempo").start();
        server.run();
    }

    /**
     * Thread que atende uma unica conexao de bootstrap.
     */
    private class AtendimentoBootstrap implements Runnable {

        private final Socket socket;

        AtendimentoBootstrap(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try (ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
                 ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

                Object obj = entrada.readObject();

                if (obj instanceof AnuncioLider anuncio) {
                    // Replica do Compute anunciou que e (ou deixou de ser) lider.
                    lider = anuncio;
                    Log.evento(Config.AUTH_NAME, "novo lider registrado: " + anuncio);
                    saida.writeObject(new RespostaBootstrap(true, null,
                            "Anuncio de lider aceito.", Config.HOST, anuncio.getTcpPort(),
                            anuncio.getNome()));
                    saida.flush();
                    return;
                }

                if (obj instanceof PedidoLider) {
                    // Borda/Dashboard quer saber quem e o lider atual.
                    AnuncioLider l = lider;
                    saida.writeObject(new RespostaBootstrap(true, null, "lider atual",
                            Config.HOST, l.getTcpPort(), l.getNome()));
                    saida.flush();
                    return;
                }

                if (obj instanceof RequisicaoBootstrap req) {
                    RespostaBootstrap resposta = processar(req);
                    saida.writeObject(resposta);
                    saida.flush();
                    return;
                }

                saida.writeObject(RespostaBootstrap.falha("Mensagem desconhecida."));
                saida.flush();

            } catch (EOFException eof) {
                // Cliente encerrou sem enviar nada; sem tratamento adicional.
            } catch (Exception e) {
                Log.erro(Config.AUTH_NAME, "falha no atendimento: " + e.getMessage());
            }
        }

        /**
         * Valida a credencial e monta a resposta de roteamento.
         *
         * @param req requisicao de bootstrap
         * @return resposta com token e destino (ou falha)
         */
        private RespostaBootstrap processar(RequisicaoBootstrap req) {
            String esperada = credenciais.get(req.getId());
            if (esperada == null || !esperada.equals(req.getSenha())) {
                Log.evento(Config.AUTH_NAME, "rejeitando credencial invalida de '" + req.getId() + "'");
                return RespostaBootstrap.falha("credencial invalida para '" + req.getId() + "'");
            }

            TokenSessao token = new TokenSessao(UUID.randomUUID().toString().substring(0, 8),
                    Config.AUTH_NAME, System.currentTimeMillis());

            if (RequisicaoBootstrap.TIPO_SENSOR.equals(req.getTipo())) {
                // Roteia o sensor para a borda da sua zona.
                boolean norte = req.getId().toUpperCase().contains("NORTE");
                String nomeBorda = norte ? Config.EDGE_NORTE : Config.EDGE_SUL;
                int portaBorda = norte ? Config.EDGE_NORTE_UDP_PORT : Config.EDGE_SUL_UDP_PORT;
                Log.info(Config.AUTH_NAME, "sensor '" + req.getId() + "' autenticado e roteado para "
                        + nomeBorda + " (UDP " + portaBorda + ")");
                return new RespostaBootstrap(true, token, "autenticado", Config.HOST,
                        portaBorda, nomeBorda);
            }

            if (RequisicaoBootstrap.TIPO_DASHBOARD.equals(req.getTipo())) {
                AnuncioLider l = lider;
                Log.info(Config.AUTH_NAME, "dashboard '" + req.getId() + "' autenticado e roteado para "
                        + l.getNome());
                return new RespostaBootstrap(true, token, "autenticado", Config.HOST,
                        l.getRmiPort(), l.getNome());
            }

            return RespostaBootstrap.falha("tipo de componente desconhecido: " + req.getTipo());
        }
    }
}

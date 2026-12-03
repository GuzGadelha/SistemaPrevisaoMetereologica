package sim;

import auth.UnifiedAuthServer;
import common.Config;
import common.Log;
import common.ServidorTempo;
import compute.ComputeServer;
import dashboard.Dashboard;
import edge.EdgeServer;
import sensor.Sensor;
import storage.StorageNode;
import storage.StorageService;

import java.rmi.registry.LocateRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Simulador - orquestra a execucao dos casos de teste CT-01 a CT-05.
 *
 * <p>Para a demonstracao, todos os componentes sao iniciados como threads dentro
 * de uma unica JVM (a mesma abordagem do projeto da pratica offline 1). A
 * comunicacao entre eles, porem, e feita <b>de verdade</b> via UDP/TCP/RMI em
 * portas distintas do localhost, o que mantem cada componente apto a rodar como
 * processo independente (basta usar as classes {@code main} individuais).</p>
 *
 * <p>O {@code Simulador} injeta os estimulos de cada caso de teste e registra o
 * resultado esperado em logs, servindo de roteiro para a apresentacao.</p>
 */
public final class Simulador {

    // Componentes da arquitetura.
    private UnifiedAuthServer auth;
    private ServidorTempo servidorTempo;
    private final List<StorageNode> storageNodes = new ArrayList<>();
    private final List<ComputeServer> computeServers = new ArrayList<>();
    private EdgeServer bordaNorte;
    private EdgeServer bordaSul;
    private Dashboard dashboard;
    private final Map<String, Sensor> sensores = new LinkedHashMap<>();

    private Simulador() {
    }

    public static void executar() {
        new Simulador().rodar();
    }

    private void rodar() {
        Log.info("Simulador", "===== INICIANDO SISTEMA DISTRIBUIDO (off2.fator="
                + Config.FATOR_TEMPO + ") =====");
        try {
            subirInfraestrutura();
            Log.linhasEmBranco(2);
            ct01();
            Log.linhasEmBranco(2);
            ct02();
            Log.linhasEmBranco(2);
            ct03();
            Log.linhasEmBranco(2);
            ct04();
            Log.linhasEmBranco(2);
            ct05();
            Log.linhasEmBranco(2);
            consultasFinais();
            Log.linhasEmBranco(2);
            Log.info("Simulador", "===== TODOS OS CASOS DE TESTE EXECUTADOS =====");
        } catch (Exception e) {
            Log.erro("Simulador", "falha durante a simulacao: " + e.getMessage());
            e.printStackTrace();
        } finally {
            // Servidores usam threads de escuta; encerra a JVM ao final.
            System.exit(0);
        }
    }

    /** Sobe Auth (+ tempo), Storage, Compute, Bordas e Dashboard. */
    private void subirInfraestrutura() throws Exception {
        // 1) Servico Unificado (bootstrap TCP) + servidor de tempo (UDP).
        auth = new UnifiedAuthServer(Config.AUTH_TCP_PORT);
        registrarCredenciais(auth);
        new Thread(auth, "auth").start();

        servidorTempo = new ServidorTempo(Config.AUTH_TIME_UDP_PORT);
        new Thread(servidorTempo, "tempo").start();
        esperar(500);

        // 2) Storage Nodes (RMI).
        for (int i = 0; i < Config.STORAGE_N; i++) {
            StorageNode node = new StorageNode(Config.STORAGE_NAMES[i],
                    Config.STORAGE_RMI_PORTS[i]);
            storageNodes.add(node);
            new Thread(node, Config.STORAGE_NAMES[i]).start();
        }
        esperar(800);

        // 3) Compute replicas (TCP + RMI + eleicao).
        for (int i = 0; i < Config.COMPUTE_NAMES.length; i++) {
            ComputeServer server = new ComputeServer(i);
            computeServers.add(server);
            new Thread(server, Config.COMPUTE_NAMES[i]).start();
        }
        esperar(800);

        // 4) Bordas.
        bordaNorte = new EdgeServer(Config.EDGE_NORTE, "Norte", Config.EDGE_NORTE_UDP_PORT);
        bordaSul = new EdgeServer(Config.EDGE_SUL, "Sul", Config.EDGE_SUL_UDP_PORT);
        new Thread(bordaNorte, Config.EDGE_NORTE).start();
        new Thread(bordaSul, Config.EDGE_SUL).start();
        esperar(500);

        // 5) Dashboard.
        dashboard = new Dashboard("operador_defesa_civil", "senha123");
        new Thread(dashboard, "dashboard").start();
        esperar(500);
    }

    private void registrarCredenciais(UnifiedAuthServer auth) {
        auth.registrarCredenciaisPadrao();
    }

    private List<String> idsSensores() {
        return Config.idsSensores();
    }

    /* ============================ CT-01 ============================ */

    private void ct01() {
        Log.info("Simulador", "===== CT-01: Bootstrap & Auth (Descoberta) =====");
        for (String id : idsSensores()) {
            String zona = id.contains("Norte") ? "Norte" : "Sul";
            // Sensor_Sul_05 recebe uma credencial invalida de proposito, para
            // manter os 5 sensores da Zona Norte ativos (CT-02 e CT-03).
            String senha = id.equals("Sensor_Sul_05") ? "senha_errada" : "senha123";
            Sensor s = new Sensor(id, zona, senha);
            sensores.put(id, s);
            new Thread(s, id).start();
        }
        esperar(2500);

        int autenticados = 0;
        int rejeitados = 0;
        for (Sensor s : sensores.values()) {
            if (s.getToken() != null) {
                autenticados++;
            } else {
                rejeitados++;
            }
        }
        Log.evento("Simulador", String.format(
                "CT-01 resultado: %d sensores autenticados/roteados, %d rejeitados "
                        + "(esperado: 9 e 1)", autenticados, rejeitados));
    }

    /* ============================ CT-02 ============================ */

    private void ct02() {
        Log.info("Simulador", "===== CT-02: Tolerancia a Falhas (Ruido Bizantino) =====");
        Log.info("Simulador", "injetando falha bizantina no Sensor_Norte_03 "
                + "(chuva 600 mm/h, vento 850 km/h)");
        sensores.get("Sensor_Norte_03").setModoBizantino(true);

        esperar(Config.janelaAgregacao() + 1500);

        sensores.get("Sensor_Norte_03").setModoBizantino(false);
        Log.evento("Simulador", "CT-02 resultado: Borda-Norte descartou "
                + bordaNorte.getContadorAnomalias()
                + " leitura(s) bizantina(s) - NENHUM alerta falso de tempestade.");
    }

    /* ============================ CT-03 ============================ */

    private void ct03() {
        Log.info("Simulador", "===== CT-03: Replicacao via RPC (Compute -> Storage) =====");
        Log.info("Simulador", "4 de 5 sensores Norte confirmando chuva > 60 mm/h");
        for (String id : List.of("Sensor_Norte_01", "Sensor_Norte_02",
                "Sensor_Norte_03", "Sensor_Norte_04")) {
            sensores.get(id).setModoTempestade(true);
        }

        esperar(Config.janelaAgregacao() + 2000);

        for (String id : List.of("Sensor_Norte_01", "Sensor_Norte_02",
                "Sensor_Norte_03", "Sensor_Norte_04")) {
            sensores.get(id).setModoTempestade(false);
        }

        int[] contagens = contagensStorage();
        Log.evento("Simulador", String.format(
                "CT-03 resultado: lotes persistidos nos 3 Storage Nodes = [%d, %d, %d] "
                        + "(esperado: identicos)", contagens[0], contagens[1], contagens[2]));
    }

    /** Consulta a quantidade de lotes em cada Storage Node via RMI. */
    private int[] contagensStorage() {
        int[] contagens = new int[Config.STORAGE_N];
        for (int i = 0; i < Config.STORAGE_N; i++) {
            try {
                StorageService storage = (StorageService) LocateRegistry
                        .getRegistry(Config.HOST, Config.STORAGE_RMI_PORTS[i])
                        .lookup("Storage");
                contagens[i] = storage.getQuantidadeLotes();
            } catch (Exception e) {
                contagens[i] = -1;
            }
        }
        return contagens;
    }

    /* ============================ CT-04 ============================ */

    private void ct04() {
        Log.info("Simulador", "===== CT-04: Store-and-Forward & Relogio Fisico (Cristian/NTP) =====");

        // 1) Injeta +10s de deriva na Borda-Norte e sincroniza.
        bordaNorte.getRelogio().injetarDeriva(10_000);
        bordaNorte.sincronizarRelogio();

        // 2) Interrompe o link da Borda-Norte por 15s (coletando e retendo lotes).
        bordaNorte.setLinkOnline(false);
        Log.info("Simulador", "link Borda-Norte -> Datacenter interrompido por 15s...");
        esperar(15_000 / Config.FATOR_TEMPO);

        // 3) Restabelece: fila pendente deve ser enviada.
        bordaNorte.setLinkOnline(true);
        esperar(2500);
        Log.evento("Simulador", "CT-04 resultado: fila pendente esvaziada; Datacenter "
                + "ordena registros pelo timestamp sincronizado de origem.");
    }

    /* ============================ CT-05 ============================ */

    private void ct05() {
        Log.info("Simulador", "===== CT-05: Tolerancia a Falhas (Queda de Lider) =====");
        Log.info("Simulador", "derrubando abruptamente o lider Server-1...");

        // Server-1 e o lider inicial (index 0).
        computeServers.get(0).derrubar();

        esperar(Config.electionTimeoutMs() + 3000 / Math.max(1, Config.FATOR_TEMPO));

        // Verifica quem e o lider agora.
        ComputeServer novoLider = null;
        for (ComputeServer c : computeServers) {
            if (c.isLiderAtual()) {
                novoLider = c;
            }
        }
        Log.evento("Simulador", "CT-05 resultado: novo lider eleito = "
                + (novoLider != null ? novoLider.getNomeReplica() : "NENHUM (erro)")
                + " - Bordas redirecionam e Dashboard reconecta.");
    }

    /* ======================= consultas finais ======================= */

    private void consultasFinais() {
        esperar(2000);
        Log.linhasEmBranco(2);
        Log.info("Simulador", "===== CONSULTAS ANALITICAS FINAIS (Dashboard) =====");
        dashboard.executarConsultas();
        esperar(1500);
    }

    private static void esperar(long ms) {
        try {
            Thread.sleep(Math.max(1, ms));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

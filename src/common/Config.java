package common;

/**
 * Config - central de enderecos, portas e constantes do sistema.
 *
 * <p>Todos os componentes (Auth, Sensores, Bordas, Compute, Storage e Dashboard)
 * leem os valores daqui, o que evita "numeros magicos" espalhados pelo codigo e
 * permite rodar tudo em uma unica maquina (localhost) usando portas distintas -
 * a mesma tecnica usada nas praticas do professor (cada servico na sua porta).</p>
 *
 * <p><b>Por que portas fixas?</b> Em um sistema distribuido real os enderecos
 * seriam descobertos via DNS/service discovery. Aqui, para o laboratorio, fixamos
 * portas para que cada processo encontre os demais de forma deterministica e a
 * demonstracao seja reproduzivel.</p>
 */
public final class Config {

    private Config() {
        // Classe utilitaria: nao deve ser instanciada.
    }

    /* ------------------------------------------------------------------ *
     *  Host unico do laboratorio (todos os processos rodam localmente).   *
     * ------------------------------------------------------------------ */
    public static final String HOST = "127.0.0.1";

    /* ------------------------------------------------------------------ *
     *  Servico Unificado de Localizacao e Autenticacao.                    *
     *  - TCP: bootstrap (valida credencial, emite token, roteia).          *
     *  - UDP: servidor de tempo (algoritmo de Cristian / NTP simplificado).*
     * ------------------------------------------------------------------ */
    public static final int AUTH_TCP_PORT = 40000;
    public static final int AUTH_TIME_UDP_PORT = 40001;

    /* ------------------------------------------------------------------ *
     *  Camada de Borda.                                                    *
     *  - UDP: porta onde cada borda recebe as leituras dos seus sensores.  *
     * ------------------------------------------------------------------ */
    public static final int EDGE_NORTE_UDP_PORT = 41010;
    public static final int EDGE_SUL_UDP_PORT = 41011;

    /* ------------------------------------------------------------------ *
     *  Camada de Computacao (Compute): 3 replicas.                         *
     *  - TCP: porta de dados/controle de cada replica (bordas enviam lotes *
     *    ao lider; replicas trocam heartbeat e mensagens de eleicao).      *
     *  - RMI: registry onde cada replica exporta o ComputeService.         *
     * ------------------------------------------------------------------ */
    public static final int[] COMPUTE_TCP_PORTS = {42001, 42002, 42003};
    public static final int[] COMPUTE_RMI_PORTS = {43001, 43002, 43003};

    /* ------------------------------------------------------------------ *
     *  Camada de Armazenamento (Storage): 3 nos independentes.             *
     *  - RMI: registry onde cada no exporta o StorageService.              *
     * ------------------------------------------------------------------ */
    public static final int[] STORAGE_RMI_PORTS = {45001, 45002, 45003};

    /* ------------------------------------------------------------------ *
     *  Nomes / identificadores logicos.                                    *
     * ------------------------------------------------------------------ */
    public static final String AUTH_NAME = "Servico-Unificado";
    public static final String EDGE_NORTE = "Borda-Norte";
    public static final String EDGE_SUL = "Borda-Sul";
    public static final String[] COMPUTE_NAMES = {"Server-1", "Server-2", "Server-3"};
    public static final String[] STORAGE_NAMES = {"Storage-Node-1", "Storage-Node-2", "Storage-Node-3"};

    /* ------------------------------------------------------------------ *
     *  Quorum (replicacao sem lider - W + R > N).                          *
     *  Com N = 3 nos de armazenamento, uma escrita precisa de confirmacao  *
     *  de W = 2 nos para ser aceita (maioria), e a leitura consulta R = 2. *
     * ------------------------------------------------------------------ */
    public static final int STORAGE_N = 3;
    public static final int STORAGE_W = 2;   // quorum de escrita
    public static final int STORAGE_R = 2;   // quorum de leitura

    /* ------------------------------------------------------------------ *
     *  Tempos da simulacao.                                                *
     * ------------------------------------------------------------------ */
    public static final long SENSOR_INTERVALO_MS = 2000;  // sensores enviam a cada 2s
    public static final long JANELA_AGREGACAO_MS = 10000; // borda agrega janelas de 10s
    public static final long HEARTBEAT_MS = 1500;          // lider envia heartbeat
    public static final long ELECTION_TIMEOUT_MS = 3000;   // timeout de eleicao

    /**
     * Fator de aceleracao da simulacao. O padrao e 1 (tempos reais do
     * enunciado). Para uma demonstracao/validacao mais rapida, use
     * {@code -Doff2.fator=5} (ou maior), que divide os intervalos de tempo.
     */
    public static final long FATOR_TEMPO = Math.max(1L, Long.getLong("off2.fator", 1L));

    public static long intervaloSensor() {
        return SENSOR_INTERVALO_MS / FATOR_TEMPO;
    }

    public static long janelaAgregacao() {
        return JANELA_AGREGACAO_MS / FATOR_TEMPO;
    }

    public static long heartbeatMs() {
        return HEARTBEAT_MS / FATOR_TEMPO;
    }

    public static long electionTimeoutMs() {
        return ELECTION_TIMEOUT_MS / FATOR_TEMPO;
    }

    /* ------------------------------------------------------------------ *
     *  Limiares meteorologicos (do enunciado).                             *
     * ------------------------------------------------------------------ */
    public static final double CHUVA_TEMPESTADE = 50.0;   // > 50 mm/h  => tempestade
    public static final double VENTO_VENDAVAL = 75.0;     // > 75 km/h  => vendaval
    public static final double PRESSAO_QUEDA_SEVERA = 995.0; // < 995 hPa => queda severa

    /* ------------------------------------------------------------------ *
     *  Identificadores dos sensores (5 Norte + 5 Sul).                     *
     * ------------------------------------------------------------------ */

    /** @return os 10 identificadores de sensores (ordem estavel). */
    public static java.util.List<String> idsSensores() {
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            ids.add(String.format("Sensor_Norte_%02d", i));
            ids.add(String.format("Sensor_Sul_%02d", i));
        }
        return ids;
    }
}

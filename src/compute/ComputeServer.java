package compute;

import common.AnuncioLider;
import common.Config;
import common.LamportClock;
import common.LeituraMeteorologica;
import common.Log;
import common.LoteMeteorologico;
import common.RespostaBootstrap;

import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * ComputeServer - replica da camada de Computacao (Compute) do Datacenter.
 *
 * <p>Ha 3 replicas ({@code Server-1}, {@code Server-2}, {@code Server-3}) que:</p>
 * <ol>
 *   <li>Recebem lotes das Bordas via TCP (apenas o <b>lider</b> processa; os
 *       seguidores redirecionam).</li>
 *   <li>Elegem um lider via <b>heartbeat + eleicao estilo Raft</b> (termo e
 *       quorum de votos) - CT-05. O lider inicial e o {@code Server-1}.</li>
 *   <li>Persistem os lotes nos nos de Storage <b>via RPC/RMI</b>, validando o
 *       <b>quorum de escrita</b> (W = 2 de 3 nos) - CT-03.</li>
 *   <li>Executam as <b>5 analises globais</b> ({@link AnalisesGlobais}).</li>
 *   <li>Exportam o {@link ComputeService} via RMI para o Dashboard.</li>
 * </ol>
 *
 * <p><b>Estados ({@link #estado}):</b> {@link #SEGUIDOR}, {@link #CANDIDATO},
 * {@link #LIDER}. A troca de estado segue o Raft simplificado do material:
 * seguidor sem heartbeat dentro do {@code electionTimeout} vira candidato,
 * incrementa o {@link #termo}, vota em si e pede votos; com a maioria torna-se
 * lider e passa a enviar heartbeats.</p>
 *
 * <p><b>Atributos principais:</b> {@link #index} e {@link #nome} (identidade);
 * {@link #estado}, {@link #termo}, {@link #votedFor}, {@link #liderIndex}
 * (estado de consenso); {@link #lotes}, {@link #anomaliasPorSensor},
 * {@link #sensoresVistos} (dados para as analises); {@link #eventos}
 * (historico de tolerancia a falhas).</p>
 */
public class ComputeServer implements Runnable, ComputeService {

    public static final int SEGUIDOR = 0;
    public static final int CANDIDATO = 1;
    public static final int LIDER = 2;

    private static final int MAIORIA = 2; // quorum de eleicao: 2 de 3 replicas

    private final int index;
    private final String nome;
    private final int tcpPort;
    private final int rmiPort;
    private final long electionTimeoutMs;
    private final LamportClock lamport = new LamportClock();

    // Estado de consenso.
    private volatile int estado;
    private volatile int termo = 0;
    private volatile int votedFor = -1;
    private volatile int liderIndex = 0; // lider inicial: Server-1
    private volatile long ultimoHeartbeat = System.currentTimeMillis();

    // Dados (somente o lider os mantem atualizados).
    private final List<LoteMeteorologico> lotes = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> anomaliasPorSensor = new ConcurrentHashMap<>();
    private final Set<String> sensoresVistos = ConcurrentHashMap.newKeySet();
    private final List<String> eventos = new CopyOnWriteArrayList<>();

    // Ciclo de vida.
    private volatile boolean rodando = true;
    private volatile boolean derrubado = false;
    private ServerSocket serverSocket;
    private ComputeService skeleton;

    /**
     * @param index   indice da replica (0,1,2 -> Server-1,2,3)
     */
    public ComputeServer(int index) {
        this.index = index;
        this.nome = Config.COMPUTE_NAMES[index];
        this.tcpPort = Config.COMPUTE_TCP_PORTS[index];
        this.rmiPort = Config.COMPUTE_RMI_PORTS[index];
        // Server-2 tem timeout menor que Server-3: assim, ao cair o Server-1,
        // o Server-2 inicia a eleicao primeiro e vence (Raft escolheu Server-2).
        this.electionTimeoutMs = (index == 2)
                ? Config.electionTimeoutMs() * 2
                : Config.electionTimeoutMs();
        this.estado = (index == 0) ? LIDER : SEGUIDOR;
    }

    /* --------------------- controle de cenario --------------------- */

    public String getNomeReplica() {
        return nome;
    }

    public int getIndex() {
        return index;
    }

    public boolean isLiderAtual() {
        return estado == LIDER && !derrubado;
    }

    /** Simula a queda abrupta do processo (CT-05). */
    public void derrubar() {
        derrubado = true;
        rodando = false;
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (Exception ignored) {
            // socket ja fechado
        }
        try {
            if (skeleton != null) {
                UnicastRemoteObject.unexportObject(this, true);
            }
        } catch (Exception ignored) {
            // ja desexportado
        }
        Log.evento(nome, "PROCESSO DERRUBADO (crash simulado)");
    }

    /**
     * Ponto de entrada para executar uma replica do Compute como processo
     * independente: {@code java -cp out compute.ComputeServer <indice 0..2>}.
     */
    public static void main(String[] args) {
        int index = args.length > 0 ? Integer.parseInt(args[0]) : 0;
        new ComputeServer(index).run();
    }

    /* ----------------------- laco principal ----------------------- */

    @Override
    public void run() {
        try {
            System.setProperty("java.rmi.server.hostname", Config.HOST);

            // Exporta o ComputeService (RMI) para o Dashboard.
            skeleton = (ComputeService) UnicastRemoteObject.exportObject(this, 0);
            LocateRegistry.createRegistry(rmiPort);
            Registry registro = LocateRegistry.getRegistry(rmiPort);
            registro.bind("Compute", skeleton);
            Log.info(nome, "replica de computacao pronta (TCP " + tcpPort
                    + ", RMI registry " + rmiPort + ", estado=" + nomeEstado(estado) + ")");

            if (estado == LIDER) {
                anunciarLideranca();
            }

            Thread tcp = new Thread(this::aceitarConexoes, nome + "-tcp");
            tcp.start();

            Thread papel = new Thread(this::loopPapel, nome + "-papel");
            papel.start();

            while (rodando) {
                Thread.sleep(200);
            }
            Log.info(nome, "replica encerrada.");

        } catch (Exception e) {
            Log.erro(nome, "falha fatal: " + e.getMessage());
        }
    }

    /** Laco que, conforme o papel, envia heartbeats (lider) ou monitora eleicao. */
    private void loopPapel() {
        while (rodando && !derrubado) {
            if (estado == LIDER) {
                enviarHeartbeats();
                try {
                    Thread.sleep(Config.heartbeatMs());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            } else {
                if (System.currentTimeMillis() - ultimoHeartbeat > electionTimeoutMs) {
                    iniciarEleicao();
                }
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    /* ------------------ TCP: dados das bordas + controle ------------------ */

    private void aceitarConexoes() {
        try {
            serverSocket = new ServerSocket(tcpPort);
            while (rodando && !derrubado) {
                Socket socket = serverSocket.accept();
                new Thread(() -> atender(socket), nome + "-conn").start();
            }
        } catch (Exception e) {
            if (rodando && !derrubado) {
                Log.erro(nome, "servidor TCP encerrado: " + e.getMessage());
            }
        }
    }

    private void atender(Socket socket) {
        try (ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream());
             ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream())) {

            Object obj = entrada.readObject();

            if (obj instanceof MensagemControle msg) {
                MensagemControle resp = tratarControle(msg);
                if (resp != null) {
                    saida.writeObject(resp);
                    saida.flush();
                }
                return;
            }

            if (obj instanceof LoteMeteorologico lote) {
                RespostaBootstrap resp = tratarLote(lote);
                saida.writeObject(resp);
                saida.flush();
                return;
            }

            saida.writeObject(RespostaBootstrap.falha("mensagem desconhecida"));
            saida.flush();

        } catch (Exception e) {
            Log.erro(nome, "falha ao atender conexao: " + e.getMessage());
        }
    }

    /** Trata mensagens de controle (heartbeat e pedido de voto). */
    private synchronized MensagemControle tratarControle(MensagemControle msg) {
        if (derrubado) {
            return null;
        }
        switch (msg.getTipo()) {
            case MensagemControle.HEARTBEAT -> {
                if (msg.getTermo() >= termo) {
                    termo = msg.getTermo();
                    liderIndex = msg.getLider();
                    estado = SEGUIDOR;
                    votedFor = -1;
                    ultimoHeartbeat = System.currentTimeMillis();
                    lamport.receber(msg.getTsLogico());
                }
                return new MensagemControle(MensagemControle.OK, termo, index, liderIndex,
                        lamport.tick());
            }
            case MensagemControle.VOTE_REQUEST -> {
                int termoSolicitado = msg.getTermo();
                if (termoSolicitado > termo) {
                    termo = termoSolicitado;
                    votedFor = msg.getDe();
                    estado = SEGUIDOR;
                    ultimoHeartbeat = System.currentTimeMillis();
                    lamport.receber(msg.getTsLogico());
                    Log.info(nome, "votou em " + Config.COMPUTE_NAMES[msg.getDe()]
                            + " (termo " + termo + ")");
                    return new MensagemControle(MensagemControle.VOTE_GRANT, termo, index,
                            liderIndex, lamport.tick());
                }
                if (termoSolicitado == termo && (votedFor == -1 || votedFor == msg.getDe())) {
                    votedFor = msg.getDe();
                    ultimoHeartbeat = System.currentTimeMillis();
                    Log.info(nome, "votou em " + Config.COMPUTE_NAMES[msg.getDe()]
                            + " (termo " + termo + ")");
                    return new MensagemControle(MensagemControle.VOTE_GRANT, termo, index,
                            liderIndex, lamport.tick());
                }
                return new MensagemControle(MensagemControle.VOTE_REJECT, termo, index,
                        liderIndex, lamport.tick());
            }
            default -> {
                return new MensagemControle(MensagemControle.OK, termo, index, liderIndex,
                        lamport.tick());
            }
        }
    }

    /** Trata um lote vindo de uma borda (lider processa; seguidor redireciona). */
    private RespostaBootstrap tratarLote(LoteMeteorologico lote) {
        if (derrubado) {
            return RespostaBootstrap.falha("replica derrubada");
        }
        if (estado != LIDER) {
            return RespostaBootstrap.falha("nao sou lider; lider atual: "
                    + Config.COMPUTE_NAMES[liderIndex]);
        }

        // Ordena os lotes por timestamp de origem (CT-04): a hora de origem
        // sincronizada vale mais que a hora de chegada.
        lotes.add(lote);
        lotes.sort(Comparator.comparingLong(LoteMeteorologico::getTimestampOrigem));

        registrarDados(lote);

        boolean quorum = persistirComQuorum(lote);
        executarAnalises();

        String msg = quorum
                ? "lote processado e persistido (quorum W=" + Config.STORAGE_W + " ok)"
                : "lote processado, mas quorum de escrita NAO atingido";
        Log.info(nome, msg + " -> " + lote);
        return new RespostaBootstrap(true, null, msg, Config.HOST, tcpPort, nome);
    }

    /** Atualiza anomalias e sensores vistos a partir do lote. */
    private void registrarDados(LoteMeteorologico lote) {
        for (LeituraMeteorologica l : lote.getLeituras()) {
            sensoresVistos.add(l.getSensorId());
        }
        for (LeituraMeteorologica l : lote.getLeiturasDescartadas()) {
            sensoresVistos.add(l.getSensorId());
            anomaliasPorSensor.merge(l.getSensorId(), 1, Integer::sum);
        }
    }

    /** Persiste o lote nos 3 Storage Nodes via RMI e valida o quorum (CT-03). */
    private boolean persistirComQuorum(LoteMeteorologico lote) {
        int acks = 0;
        for (int i = 0; i < Config.STORAGE_N; i++) {
            try {
                Registry reg = LocateRegistry.getRegistry(Config.HOST,
                        Config.STORAGE_RMI_PORTS[i]);
                storage.StorageService storage =
                        (storage.StorageService) reg.lookup("Storage");
                if (storage.persistBatch(lote)) {
                    acks++;
                }
                Log.info(nome, "RPC PersistBatch -> " + Config.STORAGE_NAMES[i] + " (ACK)");
            } catch (Exception e) {
                Log.erro(nome, "RPC PersistBatch -> " + Config.STORAGE_NAMES[i]
                        + " FALHOU: " + e.getMessage());
            }
        }
        boolean ok = acks >= Config.STORAGE_W;
        if (ok) {
            Log.evento(nome, "quorum de escrita atingido: " + acks + "/" + Config.STORAGE_N
                    + " nos confirmaram (W=" + Config.STORAGE_W + ")");
        }
        return ok;
    }

    /** Executa as 5 analises globais e replica os resultados via RMI. */
    private void executarAnalises() {
        String nowcasting = AnalisesGlobais.nowcasting(lotes);
        String alagamento = AnalisesGlobais.riscoAlagamento(lotes);
        String frente = AnalisesGlobais.frenteClimatica(lotes);
        String extremos = AnalisesGlobais.historicoExtremos(lotes);
        String saude = AnalisesGlobais.auditoriaSaude(anomaliasPorSensor, sensoresVistos);

        replicarRegistro("nowcasting", nowcasting);
        replicarRegistro("alagamento", alagamento);
        replicarRegistro("frente", frente);
        replicarRegistro("extremos", extremos);
        replicarRegistro("saude", saude);
    }

    /** Replica um registro nomeado nos 3 Storage Nodes (ReplicateRecord). */
    private void replicarRegistro(String tipo, String conteudo) {
        for (int i = 0; i < Config.STORAGE_N; i++) {
            try {
                Registry reg = LocateRegistry.getRegistry(Config.HOST,
                        Config.STORAGE_RMI_PORTS[i]);
                storage.StorageService storage =
                        (storage.StorageService) reg.lookup("Storage");
                storage.replicateRecord(tipo, conteudo);
            } catch (Exception e) {
                Log.erro(nome, "ReplicateRecord[" + tipo + "] -> "
                        + Config.STORAGE_NAMES[i] + " FALHOU: " + e.getMessage());
            }
        }
    }

    /* ------------------- eleicao (Raft simplificado) ------------------- */

    private void iniciarEleicao() {
        synchronized (this) {
            termo++;
            estado = CANDIDATO;
            votedFor = index;
        }
        lamport.tick();
        Log.evento(nome, "iniciando ELEICAO (termo " + termo + "), votando em si mesmo");

        int votos = 1; // voto proprio
        for (int i = 0; i < Config.COMPUTE_NAMES.length; i++) {
            if (i == index) {
                continue;
            }
            if (pedirVoto(i)) {
                votos++;
            }
        }

        synchronized (this) {
            if (votos >= MAIORIA && estado == CANDIDATO) {
                estado = LIDER;
                liderIndex = index;
                eventos.add(nome + " eleito lider no termo " + termo);
                Log.evento(nome, "ELEITO LIDER (termo " + termo + ", " + votos + " votos)");
                reconstruirEstado();
                anunciarLideranca();
            } else {
                estado = SEGUIDOR;
                Log.info(nome, "eleicao perdida; voltando a seguidor (termo " + termo + ")");
            }
        }
    }

    /**
     * Reconstroi o estado (lotes, anomalias e sensores vistos) a partir dos
     * Storage Nodes via RMI. Chamado quando a replica se torna lider, para que
     * o failover (CT-05) nao perca o historico ja persistido - assim o Dashboard
     * mantem a continuidade dos graficos.
     */
    private void reconstruirEstado() {
        Set<String> chaves = new HashSet<>();
        List<LoteMeteorologico> recuperados = new ArrayList<>();

        for (int i = 0; i < Config.STORAGE_N; i++) {
            try {
                Registry reg = LocateRegistry.getRegistry(Config.HOST,
                        Config.STORAGE_RMI_PORTS[i]);
                storage.StorageService storage =
                        (storage.StorageService) reg.lookup("Storage");
                for (LoteMeteorologico l : storage.listarLotes()) {
                    String chave = l.getBorda() + "|" + l.getTimestampOrigem();
                    if (chaves.add(chave)) {
                        recuperados.add(l);
                    }
                }
            } catch (Exception e) {
                Log.erro(nome, "reconstrucao a partir de " + Config.STORAGE_NAMES[i]
                        + " falhou: " + e.getMessage());
            }
        }

        recuperados.sort(Comparator.comparingLong(LoteMeteorologico::getTimestampOrigem));
        lotes.clear();
        lotes.addAll(recuperados);
        anomaliasPorSensor.clear();
        sensoresVistos.clear();
        for (LoteMeteorologico l : recuperados) {
            registrarDados(l);
        }
        Log.evento(nome, "estado reconstruido do Storage: " + recuperados.size()
                + " lotes (ordem cronologica por timestamp de origem)");
    }

    /** Pede voto a uma replica e devolve true se o voto foi concedido. */
    private boolean pedirVoto(int alvo) {
        try (Socket socket = new Socket(Config.HOST, Config.COMPUTE_TCP_PORTS[alvo]);
             ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

            socket.setSoTimeout(2000);
            MensagemControle pedido = new MensagemControle(MensagemControle.VOTE_REQUEST,
                    termo, index, liderIndex, lamport.tick());
            saida.writeObject(pedido);
            saida.flush();

            MensagemControle resp = (MensagemControle) entrada.readObject();
            return resp.getTipo() == MensagemControle.VOTE_GRANT;

        } catch (Exception e) {
            Log.info(nome, "sem resposta de voto de " + Config.COMPUTE_NAMES[alvo]
                    + ": " + e.getMessage());
            return false;
        }
    }

    private void enviarHeartbeats() {
        for (int i = 0; i < Config.COMPUTE_NAMES.length; i++) {
            if (i == index) {
                continue;
            }
            try (Socket socket = new Socket(Config.HOST, Config.COMPUTE_TCP_PORTS[i]);
                 ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
                 ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

                socket.setSoTimeout(2000);
                MensagemControle hb = new MensagemControle(MensagemControle.HEARTBEAT,
                        termo, index, index, lamport.tick());
                saida.writeObject(hb);
                saida.flush();
                entrada.readObject(); // consome o ACK

            } catch (Exception e) {
                // Replica provavelmente derrubada; o seguidor cuidara da eleicao.
            }
        }
    }

    /** Anuncia a lideranca ao Servico Unificado (para roteamento do Dashboard). */
    private void anunciarLideranca() {
        try (Socket socket = new Socket(Config.HOST, Config.AUTH_TCP_PORT);
             ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

            AnuncioLider anuncio = new AnuncioLider(nome, tcpPort, rmiPort, termo);
            saida.writeObject(anuncio);
            saida.flush();
            entrada.readObject();
            Log.evento(nome, "lideranca anunciada ao Servico Unificado: " + anuncio);

        } catch (Exception e) {
            Log.erro(nome, "falha ao anunciar lideranca: " + e.getMessage());
        }
    }

    private String nomeEstado(int e) {
        return switch (e) {
            case LIDER -> "LIDER";
            case CANDIDATO -> "CANDIDATO";
            default -> "SEGUIDOR";
        };
    }

    /* ------------------- ComputeService (RMI) ------------------- */

    @Override
    public boolean isLider() throws RemoteException {
        if (derrubado) {
            throw new RemoteException("replica " + nome + " derrubada");
        }
        return estado == LIDER;
    }

    @Override
    public String getStatusZonas() throws RemoteException {
        if (derrubado) {
            throw new RemoteException("replica derrubada");
        }
        int norte = 0, sul = 0;
        for (LoteMeteorologico l : lotes) {
            if (l.getBorda().contains("Norte")) {
                norte++;
            } else if (l.getBorda().contains("Sul")) {
                sul++;
            }
        }
        return String.format("Zonas: Norte=%d lotes, Sul=%d lotes (lider: %s)",
                norte, sul, nome);
    }

    @Override
    public String consultaRiscoAlagamento() throws RemoteException {
        if (derrubado) {
            throw new RemoteException("replica derrubada");
        }
        return AnalisesGlobais.riscoAlagamento(lotes);
    }

    @Override
    public String consultaAuditoriaSaude() throws RemoteException {
        if (derrubado) {
            throw new RemoteException("replica derrubada");
        }
        return AnalisesGlobais.auditoriaSaude(anomaliasPorSensor, sensoresVistos);
    }

    @Override
    public String getAnalises() throws RemoteException {
        if (derrubado) {
            throw new RemoteException("replica derrubada");
        }
        return String.join("\n",
                "1) " + AnalisesGlobais.nowcasting(lotes),
                "2) " + AnalisesGlobais.riscoAlagamento(lotes),
                "3) " + AnalisesGlobais.frenteClimatica(lotes),
                "4) " + AnalisesGlobais.historicoExtremos(lotes),
                "5) " + AnalisesGlobais.auditoriaSaude(anomaliasPorSensor, sensoresVistos));
    }

    @Override
    public List<String> getEventos() throws RemoteException {
        if (derrubado) {
            throw new RemoteException("replica derrubada");
        }
        return new ArrayList<>(eventos);
    }

    @Override
    public String getNome() throws RemoteException {
        return nome;
    }
}

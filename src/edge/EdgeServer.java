package edge;

import common.Config;
import common.LeituraMeteorologica;
import common.Log;
import common.LoteMeteorologico;
import common.Ntp;
import common.PedidoLider;
import common.RelogioSincronizado;
import common.RespostaBootstrap;
import sensor.Sensor;

import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * EdgeServer - servidor de Borda (Borda-Norte ou Borda-Sul).
 *
 * <p>Cada borda atende os 5 sensores da sua zona e executa as seguintes
 * responsabilidades do enunciado:</p>
 * <ol>
 *   <li><b>Recepcao UDP</b> - escuta os datagramas dos sensores da zona.</li>
 *   <li><b>Votacao por maioria</b> - a cada janela de 10s, agrupa as leituras
 *       por sensor (mediana por variavel) e aplica {@link VotadorMaioria},
 *       descartando leituras bizantinas isoladas (CT-02).</li>
 *   <li><b>Alertas locais imediatos</b> - se o valor consolidado ultrapassar os
 *       limiares (tempestade/vendaval/queda de pressao), emite alerta local.</li>
 *   <li><b>Store-and-Forward</b> - se o link TCP com o Datacenter estiver fora,
 *       os lotes ficam retidos numa fila (BD local) e sao enviados ao
 *       restabelecer a conexao (CT-04).</li>
 *   <li><b>Sincronizacao de relogio</b> - consulta o servidor de tempo
 *       (Cristian/NTP) e corrige a deriva local (CT-04).</li>
 * </ol>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #nome} e {@link #zona} - identificacao da borda.</li>
 *   <li>{@link #udpPort} - porta UDP de recepcao dos sensores.</li>
 *   <li>{@link #relogio} - relogio fisico com correcao de offset.</li>
 *   <li>{@link #filaPendente} - fila thread-safe (store-and-forward).</li>
 *   <li>{@link #linkOnline} - estado do link com o Datacenter.</li>
 *   <li>{@link #contadorAnomalias} - total de leituras bizantinas descartadas
 *       (para a auditoria de saude dos sensores).</li>
 * </ul>
 */
public class EdgeServer implements Runnable {

    private final String nome;
    private final String zona;
    private final int udpPort;
    private final RelogioSincronizado relogio = new RelogioSincronizado();

    private final LinkedBlockingQueue<LoteMeteorologico> filaPendente =
            new LinkedBlockingQueue<>();
    private final AtomicInteger contadorAnomalias = new AtomicInteger();

    private volatile boolean linkOnline = true;
    private volatile boolean rodando = true;
    private volatile int liderTcpPort = Config.COMPUTE_TCP_PORTS[0];

    // Leituras acumuladas da janela corrente (guarda unica via synchronized).
    private final List<LeituraMeteorologica> janela = new ArrayList<>();

    /**
     * @param nome    nome da borda ("Borda-Norte"/"Borda-Sul")
     * @param zona    zona atendida ("Norte"/"Sul")
     * @param udpPort porta UDP de recepcao dos sensores
     */
    public EdgeServer(String nome, String zona, int udpPort) {
        this.nome = nome;
        this.zona = zona;
        this.udpPort = udpPort;
    }

    /* --------------------- controle de cenario --------------------- */

    public RelogioSincronizado getRelogio() {
        return relogio;
    }

    public String getNome() {
        return nome;
    }

    public int getContadorAnomalias() {
        return contadorAnomalias.get();
    }

    public int getTamanhoFila() {
        return filaPendente.size();
    }

    /** Interrompe/restabelece o link com o Datacenter (CT-04). */
    public void setLinkOnline(boolean online) {
        boolean antes = this.linkOnline;
        this.linkOnline = online;
        if (online && !antes) {
            Log.evento(nome, "link com o Datacenter RESTABELECIDO - esvaziando fila pendente");
            esvaziarFila();
        } else if (!online && antes) {
            Log.evento(nome, "link com o Datacenter INTERROMPIDO - ativando store-and-forward");
        }
    }

    /** Encerra a borda. */
    public void parar() {
        rodando = false;
    }

    /**
     * Ponto de entrada para executar uma borda como processo independente:
     * {@code java -cp out edge.EdgeServer <Norte|Sul>}.
     */
    public static void main(String[] args) {
        String zona = args.length > 0 ? args[0] : "Norte";
        boolean norte = zona.equalsIgnoreCase("Norte");
        String nome = norte ? Config.EDGE_NORTE : Config.EDGE_SUL;
        int porta = norte ? Config.EDGE_NORTE_UDP_PORT : Config.EDGE_SUL_UDP_PORT;
        new EdgeServer(nome, norte ? "Norte" : "Sul", porta).run();
    }

    @Override
    public void run() {
        sincronizarRelogio();

        Thread receptor = new Thread(this::receberUdp, nome + "-udp");
        receptor.start();

        Thread agregador = new Thread(this::agregarJanelas, nome + "-agregador");
        agregador.start();

        // Mantem o laco vivo ate parar().
        while (rodando) {
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        Log.info(nome, "encerrada.");
    }

    /** Sincroniza o relogio fisico com o servidor de tempo (Cristian/NTP). */
    public void sincronizarRelogio() {
        try {
            long offsetAntes = relogio.getOffsetMs();
            long offset = Ntp.calcularOffset(Config.HOST, Config.AUTH_TIME_UDP_PORT);
            relogio.aplicarOffset(offset);
            Log.evento(nome, String.format(
                    "sincronizacao de relogio: offset anterior=%d ms, novo offset=%d ms",
                    offsetAntes, offset));
        } catch (Exception e) {
            Log.erro(nome, "falha na sincronizacao de relogio: " + e.getMessage());
        }
    }

    /** Laco de recepcao UDP dos sensores. */
    private void receberUdp() {
        try (DatagramSocket socket = new DatagramSocket(udpPort)) {
            Log.info(nome, "escutando sensores na porta UDP " + udpPort);
            byte[] buffer = new byte[4096];
            while (rodando) {
                DatagramPacket pacote = new DatagramPacket(buffer, buffer.length);
                socket.receive(pacote);
                try {
                    LeituraMeteorologica leitura = Sensor.desserializar(pacote.getData());
                    synchronized (janela) {
                        janela.add(leitura);
                    }
                } catch (Exception e) {
                    Log.erro(nome, "pacote invalido descartado: " + e.getMessage());
                }
            }
        } catch (Exception e) {
            if (rodando) {
                Log.erro(nome, "recepcao UDP encerrada: " + e.getMessage());
            }
        }
    }

    /** Agrega as janelas de 10s e encaminha os lotes. */
    private void agregarJanelas() {
        while (rodando) {
            try {
                Thread.sleep(Config.janelaAgregacao());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            List<LeituraMeteorologica> leiturasJanela;
            synchronized (janela) {
                leiturasJanela = new ArrayList<>(janela);
                janela.clear();
            }

            if (leiturasJanela.isEmpty()) {
                continue;
            }

            LoteMeteorologico lote = processarJanela(leiturasJanela);
            encaminhar(lote);
        }
    }

    /**
     * Aplica a votacao por maioria sobre a janela e monta o lote consolidado.
     *
     * @param leiturasJanela leituras acumuladas na janela
     * @return lote pronto para envio ao Datacenter
     */
    private LoteMeteorologico processarJanela(List<LeituraMeteorologica> leiturasJanela) {
        long inicio = Long.MAX_VALUE;
        long fim = Long.MIN_VALUE;
        for (LeituraMeteorologica l : leiturasJanela) {
            inicio = Math.min(inicio, l.getTimestampOrigem());
            fim = Math.max(fim, l.getTimestampOrigem());
        }

        // Agrupa por sensor: um representante (mediana) por sensor por janela.
        List<LeituraMeteorologica> representantes = agruparPorSensor(leiturasJanela);

        VotadorMaioria.Resultado votacao = VotadorMaioria.votar(representantes);

        List<LeituraMeteorologica> bizantinas = new ArrayList<>();
        for (LeituraMeteorologica l : votacao.getDescartadas()) {
            if (VotadorMaioria.ehFisicamenteAbsurdo(l)) {
                contadorAnomalias.incrementAndGet();
                bizantinas.add(l);
                Log.evento(nome, "leitura bizantina descartada (outlier fisico): "
                        + l.getSensorId() + " -> " + l);
            } else {
                Log.info(nome, "leitura minoria descartada pela votacao (nao bizantina): "
                        + l.getSensorId());
            }
        }

        String alerta = avaliarAlerta(votacao);
        if (!alerta.isEmpty()) {
            Log.evento(nome, "ALERTA LOCAL: " + alerta);
        }

        Log.info(nome, String.format(
                "janela consolidada: %d leituras, %d aceitas, %d descartadas "
                        + "(chuva=%.1f vento=%.1f pressao=%.1f)",
                leiturasJanela.size(), votacao.getAceitas().size(),
                votacao.getDescartadas().size(), votacao.getChuva(),
                votacao.getVento(), votacao.getPressao()));

        return new LoteMeteorologico(nome, inicio, fim, votacao.getAceitas(),
                bizantinas, alerta, inicio);
    }

    /** Avalia os limiares e devolve o texto do alerta (ou vazio). */
    private String avaliarAlerta(VotadorMaioria.Resultado v) {
        if (v.getChuva() > Config.CHUVA_TEMPESTADE) {
            return String.format("TEMPESTADE: chuva %.1f mm/h (> %.0f)", v.getChuva(),
                    Config.CHUVA_TEMPESTADE);
        }
        if (v.getVento() > Config.VENTO_VENDAVAL) {
            return String.format("VENDAVAL: vento %.1f km/h (> %.0f)", v.getVento(),
                    Config.VENTO_VENDAVAL);
        }
        if (v.getPressao() < Config.PRESSAO_QUEDA_SEVERA) {
            return String.format("QUEDA SEVERA DE PRESSAO: %.1f hPa (< %.0f)",
                    v.getPressao(), Config.PRESSAO_QUEDA_SEVERA);
        }
        return "";
    }

    /**
     * Agrupa as leituras da janela por sensor e devolve um representante por
     * sensor (mediana de cada variavel), para que a votacao seja exatamente
     * "5 sensores, 5 votos".
     */
    private List<LeituraMeteorologica> agruparPorSensor(List<LeituraMeteorologica> leituras) {
        Map<String, List<LeituraMeteorologica>> porSensor = new HashMap<>();
        for (LeituraMeteorologica l : leituras) {
            porSensor.computeIfAbsent(l.getSensorId(), k -> new ArrayList<>()).add(l);
        }

        List<LeituraMeteorologica> representantes = new ArrayList<>();
        for (List<LeituraMeteorologica> grupo : porSensor.values()) {
            LeituraMeteorologica primeiro = grupo.get(0);
            long tsMin = grupo.stream().mapToLong(LeituraMeteorologica::getTimestampOrigem).min().orElse(0L);

            LeituraMeteorologica rep = new LeituraMeteorologica(
                    primeiro.getSensorId(), primeiro.getZona(), tsMin,
                    mediana(grupo, 'c'), mediana(grupo, 'v'), mediana(grupo, 'p'),
                    mediana(grupo, 't'), mediana(grupo, 'u'), mediana(grupo, 'r'),
                    mediana(grupo, 'n'));
            representantes.add(rep);
        }
        return representantes;
    }

    private static double mediana(List<LeituraMeteorologica> grupo, char campo) {
        List<Double> valores = new ArrayList<>();
        for (LeituraMeteorologica l : grupo) {
            valores.add(switch (campo) {
                case 'c' -> l.getPrecipitacao();
                case 'v' -> l.getVento();
                case 'p' -> l.getPressao();
                case 't' -> l.getTemperatura();
                case 'u' -> l.getUmidade();
                case 'r' -> l.getRaios();
                case 'n' -> l.getNivelRio();
                default -> 0.0;
            });
        }
        valores.sort(Double::compareTo);
        int n = valores.size();
        if (n % 2 == 1) {
            return valores.get(n / 2);
        }
        return (valores.get(n / 2 - 1) + valores.get(n / 2)) / 2.0;
    }

    /**
     * Encaminha um lote ao lider do Datacenter (ou retem na fila se offline).
     */
    private void encaminhar(LoteMeteorologico lote) {
        if (!linkOnline) {
            filaPendente.add(lote);
            Log.info(nome, "link fora - lote retido no BD local (fila="
                    + filaPendente.size() + ")");
            return;
        }
        if (!enviarLote(lote)) {
            filaPendente.add(lote);
            Log.info(nome, "falha ao enviar - lote retido na fila (fila="
                    + filaPendente.size() + ")");
        }
    }

    /** Tenta enviar um lote ao lider via TCP, redescobrindo o lider se preciso. */
    private boolean enviarLote(LoteMeteorologico lote) {
        for (int tentativa = 0; tentativa < 3; tentativa++) {
            try (Socket socket = new Socket(Config.HOST, liderTcpPort);
                 ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
                 ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

                saida.writeObject(lote);
                saida.flush();

                RespostaBootstrap resp = (RespostaBootstrap) entrada.readObject();
                if (resp.isSucesso()) {
                    Log.info(nome, "lote entregue ao lider: " + lote);
                    return true;
                }
                Log.erro(nome, "lider recusou o lote: " + resp.getMensagem());
                return false;

            } catch (Exception e) {
                Log.erro(nome, "falha ao enviar ao lider (porta " + liderTcpPort
                        + "): " + e.getMessage());
            }
            redescobrirLider();
        }
        return false;
    }

    /** Consulta o Servico Unificado para descobrir o lider atual. */
    private void redescobrirLider() {
        try (Socket socket = new Socket(Config.HOST, Config.AUTH_TCP_PORT);
             ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

            saida.writeObject(new PedidoLider());
            saida.flush();
            RespostaBootstrap resp = (RespostaBootstrap) entrada.readObject();
            int novaPorta = resp.getPortaDestino();
            if (novaPorta != liderTcpPort) {
                Log.evento(nome, "redirecionando envio para novo lider: "
                        + resp.getNomeDestino() + " (TCP " + novaPorta + ")");
                liderTcpPort = novaPorta;
            }
        } catch (Exception e) {
            Log.erro(nome, "nao foi possivel redescobrir o lider: " + e.getMessage());
        }
    }

    /** Envia todos os lotes retidos na fila (store-and-forward). */
    private void esvaziarFila() {
        LoteMeteorologico lote;
        while ((lote = filaPendente.poll()) != null) {
            if (!enviarLote(lote)) {
                filaPendente.add(lote);
                Log.info(nome, "envio da fila ainda indisponivel; lote devolvido a fila.");
                return;
            }
        }
        Log.evento(nome, "fila pendente esvaziada com sucesso.");
    }
}

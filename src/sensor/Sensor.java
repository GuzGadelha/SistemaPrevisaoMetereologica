package sensor;

import common.Config;
import common.LeituraMeteorologica;
import common.Log;
import common.Ntp;
import common.RelogioSincronizado;
import common.RequisicaoBootstrap;
import common.RespostaBootstrap;

import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.util.Random;

/**
 * Sensor - microcontrolador da camada de coleta.
 *
 * <p>Cada instancia representa um dos 10 dispositivos (5 na Zona Norte e 5 na
 * Zona Sul). O ciclo de vida e o descrito no enunciado:</p>
 * <ol>
 *   <li><b>Bootstrap/autenticacao</b> - envia {@link RequisicaoBootstrap} ao
 *       Servico Unificado; se a credencial for valida recebe um token e o
 *       endereco da borda da sua zona; caso contrario e rejeitado (CT-01).</li>
 *   <li><b>Sincronizacao de relogio</b> - consulta o servidor de tempo (NTP/
 *       Cristian simplificado) e aplica o offset no {@link RelogioSincronizado}.</li>
 *   <li><b>Coleta e envio</b> - a cada 2 segundos gera uma
 *       {@link LeituraMeteorologica} com {@code timestampOrigem} no relogio
 *       sincronizado e a envia por UDP a borda.</li>
 * </ol>
 *
 * <p>Para os casos de teste, o sensor pode ser colocado em dois modos
 * especiais: <b>bizantino</b> (envia valores absurdos, ex.: 600 mm/h - CT-02) e
 * <b>tempestade</b> (envia valores plausiveis de tempestade, chuva &gt; 60 mm/h -
 * CT-03). Tambem pode ser "desconectado" para simular queda de um sensor.</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #id}, {@link #zona}, {@link #senha} - identidade e credencial.</li>
 *   <li>{@link #relogio} - relogio fisico com correcao de offset.</li>
 *   <li>{@link #modoBizantino}, {@link #modoTempestade}, {@link #desconectado} -
 *       flags de cenario (controladas pelo Simulador).</li>
 *   <li>{@link #portaBorda} - porta UDP da borda de destino (do bootstrap).</li>
 * </ul>
 */
public class Sensor implements Runnable {

    private final String id;
    private final String zona;
    private final String senha;
    private final RelogioSincronizado relogio = new RelogioSincronizado();
    private final Random random;

    private volatile boolean modoBizantino = false;
    private volatile boolean modoTempestade = false;
    private volatile boolean desconectado = false;
    private volatile boolean rodando = true;

    private int portaBorda = -1;
    private String token;

    /**
     * @param id    identificador (ex.: "Sensor_Norte_01")
     * @param zona  "Norte" ou "Sul"
     * @param senha credencial de autenticacao
     */
    public Sensor(String id, String zona, String senha) {
        this.id = id;
        this.zona = zona;
        this.senha = senha;
        this.random = new Random(id.hashCode());
    }

    /* --------------------- controle de cenario --------------------- */

    /** Ativa/desativa o envio de valores bizantinos (CT-02). */
    public void setModoBizantino(boolean v) {
        this.modoBizantino = v;
    }

    /** Ativa/desativa o envio de valores de tempestade (CT-03). */
    public void setModoTempestade(boolean v) {
        this.modoTempestade = v;
    }

    /** Simula a queda/desconexao do sensor. */
    public void setDesconectado(boolean v) {
        this.desconectado = v;
    }

    /** Encerra o laco de coleta. */
    public void parar() {
        rodando = false;
    }

    /**
     * Ponto de entrada para executar um sensor como processo independente:
     * {@code java -cp out sensor.Sensor <id> <Norte|Sul> <senha>}.
     */
    public static void main(String[] args) {
        String id = args.length > 0 ? args[0] : "Sensor_Norte_01";
        String zona = args.length > 1 ? args[1] : "Norte";
        String senha = args.length > 2 ? args[2] : "senha123";
        new Sensor(id, zona, senha).run();
    }

    /** @return o relogio sincronizado do sensor (para inspecao nos testes). */
    public RelogioSincronizado getRelogio() {
        return relogio;
    }

    public String getId() {
        return id;
    }

    public String getToken() {
        return token;
    }

    @Override
    public void run() {
        if (!bootstrap()) {
            return; // credencial rejeitada: sensor nao coleta (CT-01).
        }
        sincronizarRelogio();
        coletar();
    }

    /**
     * Fase 1: autenticacao e roteamento via Servico Unificado.
     *
     * @return {@code true} se autenticado e roteado; {@code false} se rejeitado.
     */
    private boolean bootstrap() {
        try (Socket socket = new Socket(Config.HOST, Config.AUTH_TCP_PORT);
             ObjectOutputStream saida = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream entrada = new ObjectInputStream(socket.getInputStream())) {

            saida.writeObject(new RequisicaoBootstrap(id, senha, RequisicaoBootstrap.TIPO_SENSOR));
            saida.flush();

            RespostaBootstrap resposta = (RespostaBootstrap) entrada.readObject();
            if (!resposta.isSucesso()) {
                Log.evento(id, "rejeitado pelo Servico Unificado: " + resposta.getMensagem());
                return false;
            }

            token = resposta.getToken().getValor();
            portaBorda = resposta.getPortaDestino();
            Log.info(id, "autenticado (token " + token + ") e roteado para "
                    + resposta.getNomeDestino() + " na porta UDP " + portaBorda);
            return true;

        } catch (Exception e) {
            Log.erro(id, "falha no bootstrap: " + e.getMessage());
            return false;
        }
    }

    /** Fase 2: sincroniza o relogio fisico com o servidor de tempo. */
    private void sincronizarRelogio() {
        try {
            long offset = Ntp.calcularOffset(Config.HOST, Config.AUTH_TIME_UDP_PORT);
            relogio.aplicarOffset(offset);
            Log.info(id, "relogio sincronizado (offset " + offset + " ms)");
        } catch (Exception e) {
            Log.erro(id, "falha na sincronizacao de relogio: " + e.getMessage());
        }
    }

    /** Fase 3: laco de coleta e envio UDP a cada intervalo. */
    private void coletar() {
        try (DatagramSocket socket = new DatagramSocket()) {
            InetAddress destino = InetAddress.getByName(Config.HOST);
            Log.info(id, "iniciando coleta (envio UDP a cada "
                    + (Config.intervaloSensor() / 1000) + "s)");

            while (rodando) {
                if (!desconectado) {
                    LeituraMeteorologica leitura = gerarLeitura();
                    byte[] dados = serializar(leitura);
                    DatagramPacket pacote = new DatagramPacket(dados, dados.length,
                            destino, portaBorda);
                    socket.send(pacote);
                }
                Thread.sleep(Config.intervaloSensor());
            }
            Log.info(id, "coleta encerrada.");
        } catch (Exception e) {
            if (rodando) {
                Log.erro(id, "falha na coleta: " + e.getMessage());
            }
        }
    }

    /** Gera uma leitura conforme o modo atual do sensor. */
    private LeituraMeteorologica gerarLeitura() {
        double chuva, vento, pressao, temp, umid, raios, rio;

        if (modoBizantino) {
            // Valores absurdos (falha bizantina): CT-02.
            chuva = 600.0;
            vento = 850.0;
            pressao = 200.0;
            temp = 90.0;
            umid = 500.0;
            raios = 300.0;
            rio = 9000.0;
        } else if (modoTempestade) {
            // Tempestade plausivel (chuva > 60 mm/h): CT-03.
            chuva = 65 + random.nextDouble() * 20;
            vento = 80 + random.nextDouble() * 20;
            pressao = 985 + random.nextDouble() * 8;
            temp = 20 + random.nextDouble() * 5;
            umid = 95 + random.nextDouble() * 5;
            raios = 40 + random.nextDouble() * 30;
            rio = 300 + random.nextDouble() * 100;
        } else {
            // Clima normal (enunciado: chuva ~2, vento ~15, pressao 1010-1020).
            chuva = 1.5 + random.nextDouble() * 3;
            vento = 10 + random.nextDouble() * 20;
            pressao = 1010 + random.nextDouble() * 10;
            temp = 26 + random.nextDouble() * 8;
            umid = 55 + random.nextDouble() * 30;
            raios = random.nextDouble() * 2;
            rio = 80 + random.nextDouble() * 40;
        }

        return new LeituraMeteorologica(id, zona, relogio.agora(),
                chuva, vento, pressao, temp, umid, raios, rio);
    }

    /**
     * Serializa a leitura em bytes (marshalling simples, como nas praticas UDP).
     * Usamos a serializacao nativa Java para preservar o objeto e seu
     * {@code timestampOrigem} sem precisar codificar campos manualmente.
     */
    private static byte[] serializar(LeituraMeteorologica leitura) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        try (java.io.ObjectOutputStream oos = new java.io.ObjectOutputStream(bos)) {
            oos.writeObject(leitura);
        }
        return bos.toByteArray();
    }

    /**
     * Desserializa bytes recebidos em uma {@link LeituraMeteorologica}.
     */
    public static LeituraMeteorologica desserializar(byte[] dados) throws Exception {
        try (java.io.ObjectInputStream ois =
                     new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(dados))) {
            return (LeituraMeteorologica) ois.readObject();
        }
    }
}

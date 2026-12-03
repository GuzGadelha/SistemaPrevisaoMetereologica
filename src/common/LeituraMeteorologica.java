package common;

import java.io.Serial;
import java.io.Serializable;

/**
 * LeituraMeteorologica - uma medicao coletada por um unico sensor.
 *
 * <p>Representa o pacote que cada microcontrolador envia por UDP a cada
 * intervalo (2 segundos). E {@link Serializable} porque tambem trafega dentro
 * dos lotes enviados das Bordas para o Datacenter via TCP (serializacao Java,
 * o mesmo mecanismo de marshalling visto na disciplina de RPC/RMI).</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #sensorId} - identificador do sensor (ex.: "Sensor_Norte_03").</li>
 *   <li>{@link #zona} - "Norte" ou "Sul" (setor operacional da cidade).</li>
 *   <li>{@link #timestampOrigem} - instante (epoch ms) em que a leitura foi
 *       gerada, ja no relogio sincronizado do sensor. E este valor - e nao a
 *       hora de chegada - que o Datacenter usa para ordenar os registros
 *       (requisito do CT-04).</li>
 *   <li>Variaveis meteorologicas: {@link #precipitacao}, {@link #vento},
 *       {@link #pressao}, {@link #temperatura}, {@link #umidade},
 *       {@link #raios} e {@link #nivelRio}.</li>
 * </ul>
 */
public class LeituraMeteorologica implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String sensorId;
    private final String zona;
    private final long timestampOrigem;

    private double precipitacao; // mm/h
    private double vento;        // km/h
    private double pressao;      // hPa
    private double temperatura;  // C
    private double umidade;      // %
    private double raios;        // raios/min
    private double nivelRio;     // cm

    /**
     * Constroi uma leitura com todas as variaveis meteorologicas.
     *
     * @param sensorId        identificador do sensor
     * @param zona            "Norte" ou "Sul"
     * @param timestampOrigem instante de geracao da leitura (epoch ms)
     * @param precipitacao    precipitacao em mm/h
     * @param vento           rajada de vento em km/h
     * @param pressao         pressao atmosferica em hPa
     * @param temperatura     temperatura em C
     * @param umidade         umidade relativa em %
     * @param raios           descargas eletricas em raios/min
     * @param nivelRio        nivel de drenagem/rio em cm
     */
    public LeituraMeteorologica(String sensorId, String zona, long timestampOrigem,
                                double precipitacao, double vento, double pressao,
                                double temperatura, double umidade, double raios,
                                double nivelRio) {
        this.sensorId = sensorId;
        this.zona = zona;
        this.timestampOrigem = timestampOrigem;
        this.precipitacao = precipitacao;
        this.vento = vento;
        this.pressao = pressao;
        this.temperatura = temperatura;
        this.umidade = umidade;
        this.raios = raios;
        this.nivelRio = nivelRio;
    }

    /* ------------------------- getters ------------------------- */

    public String getSensorId() {
        return sensorId;
    }

    public String getZona() {
        return zona;
    }

    public long getTimestampOrigem() {
        return timestampOrigem;
    }

    public double getPrecipitacao() {
        return precipitacao;
    }

    public double getVento() {
        return vento;
    }

    public double getPressao() {
        return pressao;
    }

    public double getTemperatura() {
        return temperatura;
    }

    public double getUmidade() {
        return umidade;
    }

    public double getRaios() {
        return raios;
    }

    public double getNivelRio() {
        return nivelRio;
    }

    /**
     * Retorna uma representacao compacta e legivel da leitura, usada nos logs.
     *
     * @return string no formato {@code Sensor_x | chuva=.. vento=.. pressao=..}
     */
    @Override
    public String toString() {
        return String.format("%s | chuva=%.1fmm/h vento=%.1fkm/h pressao=%.1fhPa "
                        + "temp=%.1fC umid=%.0f%% raios=%.1f/min rio=%.1fcm",
                sensorId, precipitacao, vento, pressao,
                temperatura, umidade, raios, nivelRio);
    }
}

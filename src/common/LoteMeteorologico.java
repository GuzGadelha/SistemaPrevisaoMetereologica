package common;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * LoteMeteorologico - lote consolidado enviado da Borda para o Datacenter.
 *
 * <p>Depois que a Borda aplica a votacao por maioria e agrega a janela de
 * 10 segundos, ela monta um {@code LoteMeteorologico} com as leituras
 * "vencedoras" (ou descartadas, marcadas como anomalas) e o envia ao lider do
 * Compute via TCP. E {@link Serializable} porque viaja pelo socket TCP e,
 * depois, pelos metodos RPC do Storage.</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #borda} - nome da borda de origem ("Borda-Norte"/"Borda-Sul").</li>
 *   <li>{@link #inicioJanela} e {@link #fimJanela} - limites temporais da janela
 *       agregada (epoch ms).</li>
 *   <li>{@link #leituras} - leituras aceitas pela votacao por maioria.</li>
 *   <li>{@link #leiturasDescartadas} - leituras bizantinas descartadas.</li>
 *   <li>{@link #alertaLocal} - texto do alerta imediato emitido pela borda
 *       (vazio se nao houve alerta).</li>
 *   <li>{@link #timestampOrigem} - menor timestamp de origem entre as leituras,
 *       usado pelo Datacenter para ordenar os registros cronologicamente
 *       (CT-04).</li>
 * </ul>
 */
public class LoteMeteorologico implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String borda;
    private final long inicioJanela;
    private final long fimJanela;
    private final List<LeituraMeteorologica> leituras;
    private final List<LeituraMeteorologica> leiturasDescartadas;
    private final String alertaLocal;
    private final long timestampOrigem;

    /**
     * Constroi um lote consolidado.
     *
     * @param borda               nome da borda de origem
     * @param inicioJanela        inicio da janela (epoch ms)
     * @param fimJanela           fim da janela (epoch ms)
     * @param leituras            leituras aceitas (maioria)
     * @param leiturasDescartadas leituras bizantinas descartadas
     * @param alertaLocal         alerta imediato da borda (ou "")
     * @param timestampOrigem     menor timestamp de origem das leituras
     */
    public LoteMeteorologico(String borda, long inicioJanela, long fimJanela,
                             List<LeituraMeteorologica> leituras,
                             List<LeituraMeteorologica> leiturasDescartadas,
                             String alertaLocal, long timestampOrigem) {
        this.borda = borda;
        this.inicioJanela = inicioJanela;
        this.fimJanela = fimJanela;
        this.leituras = new ArrayList<>(leituras);
        this.leiturasDescartadas = new ArrayList<>(leiturasDescartadas);
        this.alertaLocal = alertaLocal;
        this.timestampOrigem = timestampOrigem;
    }

    /* ------------------------- getters ------------------------- */

    public String getBorda() {
        return borda;
    }

    public long getInicioJanela() {
        return inicioJanela;
    }

    public long getFimJanela() {
        return fimJanela;
    }

    public List<LeituraMeteorologica> getLeituras() {
        return leituras;
    }

    public List<LeituraMeteorologica> getLeiturasDescartadas() {
        return leiturasDescartadas;
    }

    public String getAlertaLocal() {
        return alertaLocal;
    }

    public long getTimestampOrigem() {
        return timestampOrigem;
    }

    @Override
    public String toString() {
        return String.format("Lote[%s] janela=%d..%d leituras=%d descartadas=%d alerta='%s'",
                borda, inicioJanela, fimJanela, leituras.size(),
                leiturasDescartadas.size(), alertaLocal);
    }
}

package compute;

import common.Config;
import common.LeituraMeteorologica;
import common.LoteMeteorologico;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AnalisesGlobais - as 5 analises executadas pela camada de Computacao.
 *
 * <p>O enunciado exige cinco analises globais no Datacenter:</p>
 * <ol>
 *   <li>Nowcasting de tempestade;</li>
 *   <li>Risco de alagamento;</li>
 *   <li>Deslocamento de frente climatica Norte <-> Sul;</li>
 *   <li>Historico de extremos;</li>
 *   <li>Auditoria de saude dos sensores.</li>
 * </ol>
 *
 * <p>Cada metodo e puro (recebe os dados e devolve um texto), o que facilita
 * explicar, testar e reutilizar. As duas consultas pedidas no roteiro de
 * avaliacao (Risco de Alagamento e Auditoria de Saude) sao justamente
 * {@link #riscoAlagamento} e {@link #auditoriaSaude}.</p>
 */
public final class AnalisesGlobais {

    private AnalisesGlobais() {
        // Classe utilitaria.
    }

    /**
     * 1) Nowcasting de tempestade - verifica se ha indicios imediatos de
     * tempestade nas ultimas janelas (chuva ou vento acima dos limiares).
     */
    public static String nowcasting(List<LoteMeteorologico> lotes) {
        boolean tempestade = false;
        double maiorChuva = 0;
        double maiorVento = 0;
        for (LoteMeteorologico l : lotes) {
            for (LeituraMeteorologica r : l.getLeituras()) {
                maiorChuva = Math.max(maiorChuva, r.getPrecipitacao());
                maiorVento = Math.max(maiorVento, r.getVento());
            }
            if (!l.getAlertaLocal().isEmpty()) {
                tempestade = true;
            }
        }
        if (tempestade || maiorChuva > Config.CHUVA_TEMPESTADE || maiorVento > Config.VENTO_VENDAVAL) {
            return String.format("TEMPESTADE IMINENTE (chuva max=%.1f mm/h, vento max=%.1f km/h)",
                    maiorChuva, maiorVento);
        }
        return String.format("Sem tempestade (chuva max=%.1f mm/h, vento max=%.1f km/h)",
                maiorChuva, maiorVento);
    }

    /**
     * 2) Risco de alagamento - combina precipitacao e nivel de rio/drenagem.
     */
    public static String riscoAlagamento(List<LoteMeteorologico> lotes) {
        double chuvaMax = 0;
        double rioMax = 0;
        for (LoteMeteorologico l : lotes) {
            for (LeituraMeteorologica r : l.getLeituras()) {
                chuvaMax = Math.max(chuvaMax, r.getPrecipitacao());
                rioMax = Math.max(rioMax, r.getNivelRio());
            }
        }
        String risco;
        if (chuvaMax > Config.CHUVA_TEMPESTADE || rioMax > 400) {
            risco = "ALTO";
        } else if (chuvaMax > 30 || rioMax > 200) {
            risco = "MODERADO";
        } else {
            risco = "BAIXO";
        }
        return String.format("Risco de alagamento: %s (chuva max=%.1f mm/h, rio max=%.1f cm)",
                risco, chuvaMax, rioMax);
    }

    /**
     * 3) Deslocamento de frente climatica - compara pressao/temperatura entre as
     * bordas Norte e Sul para indicar para onde a frente se desloca.
     */
    public static String frenteClimatica(List<LoteMeteorologico> lotes) {
        double pressaoNorte = Double.NaN, pressaoSul = Double.NaN;
        double tempNorte = Double.NaN, tempSul = Double.NaN;

        for (LoteMeteorologico l : lotes) {
            double mediaPressao = mediaPressao(l);
            double mediaTemp = mediaTemp(l);
            if (l.getBorda().contains("Norte")) {
                pressaoNorte = mediaPressao;
                tempNorte = mediaTemp;
            } else if (l.getBorda().contains("Sul")) {
                pressaoSul = mediaPressao;
                tempSul = mediaTemp;
            }
        }

        if (Double.isNaN(pressaoNorte) || Double.isNaN(pressaoSul)) {
            return "Frente climatica: dados insuficientes (aguardando Norte e Sul).";
        }

        double gradPressao = pressaoNorte - pressaoSul;
        double gradTemp = tempNorte - tempSul;
        String sentido = gradPressao > 0 ? "Norte -> Sul" : "Sul -> Norte";
        return String.format("Frente climatica: gradiente pressao=%+.1f hPa, temp=%+.1fC "
                        + "(deslocamento %s)", gradPressao, gradTemp, sentido);
    }

    /**
     * 4) Historico de extremos - registra os valores maximos ja observados.
     */
    public static String historicoExtremos(List<LoteMeteorologico> lotes) {
        double chuvaMax = 0, ventoMax = 0, raiosMax = 0, rioMax = 0;
        double pressaoMin = Double.MAX_VALUE;
        for (LoteMeteorologico l : lotes) {
            for (LeituraMeteorologica r : l.getLeituras()) {
                chuvaMax = Math.max(chuvaMax, r.getPrecipitacao());
                ventoMax = Math.max(ventoMax, r.getVento());
                raiosMax = Math.max(raiosMax, r.getRaios());
                rioMax = Math.max(rioMax, r.getNivelRio());
                pressaoMin = Math.min(pressaoMin, r.getPressao());
            }
        }
        if (lotes.isEmpty()) {
            return "Historico de extremos: nenhum registro ainda.";
        }
        return String.format("Extremos: chuva max=%.1f mm/h, vento max=%.1f km/h, "
                        + "raios max=%.1f/min, rio max=%.1f cm, pressao min=%.1f hPa",
                chuvaMax, ventoMax, raiosMax, rioMax, pressaoMin);
    }

    /**
     * 5) Auditoria de saude dos sensores - mostra quantas leituras bizantinas
     * cada sensor produziu e quais sensores estao ativos/silenciosos.
     */
    public static String auditoriaSaude(Map<String, Integer> anomaliasPorSensor,
                                        Set<String> sensoresVistos) {
        StringBuilder sb = new StringBuilder("Auditoria de saude dos sensores:\n");
        Set<String> todos = new HashSet<>(Config.idsSensores());
        todos.addAll(anomaliasPorSensor.keySet());
        todos.addAll(sensoresVistos);

        List<String> ids = new ArrayList<>(todos);
        ids.sort(String::compareTo);

        int saudaveis = 0;
        int anomalos = 0;
        int semDados = 0;
        for (String id : ids) {
            int anomalias = anomaliasPorSensor.getOrDefault(id, 0);
            String estado;
            if (anomalias > 0) {
                estado = "ANOMALO (" + anomalias + " leituras bizantinas)";
                anomalos++;
            } else if (sensoresVistos.contains(id)) {
                estado = "saudavel";
                saudaveis++;
            } else {
                estado = "SEM DADOS (nao autenticado/desconectado)";
                semDados++;
            }
            sb.append("  - ").append(id).append(": ").append(estado).append("\n");
        }
        sb.append(String.format("Resumo: %d saudaveis, %d anomalos, %d sem dados.",
                saudaveis, anomalos, semDados));
        return sb.toString();
    }

    /* ----------------------- auxiliares ----------------------- */

    private static double mediaPressao(LoteMeteorologico l) {
        if (l.getLeituras().isEmpty()) {
            return Double.NaN;
        }
        double soma = 0;
        for (LeituraMeteorologica r : l.getLeituras()) {
            soma += r.getPressao();
        }
        return soma / l.getLeituras().size();
    }

    private static double mediaTemp(LoteMeteorologico l) {
        if (l.getLeituras().isEmpty()) {
            return Double.NaN;
        }
        double soma = 0;
        for (LeituraMeteorologica r : l.getLeituras()) {
            soma += r.getTemperatura();
        }
        return soma / l.getLeituras().size();
    }
}

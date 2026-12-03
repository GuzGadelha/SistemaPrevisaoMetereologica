package edge;

import common.LeituraMeteorologica;

import java.util.ArrayList;
import java.util.List;

/**
 * VotadorMaioria - votacao por maioria entre os sensores da janela.
 *
 * <p>Implementa a defesa contra leituras bizantinas pedida no CT-02. A ideia e a
 * mesma da votacao descentralizada vista na disciplina: a "verdade" e aquilo em
 * que a <b>maioria</b> dos sensores concorda. Como os 5 sensores medem a mesma
 * regiao, valores que divergem muito da mediana sao descartados como
 * anomalos.</p>
 *
 * <p><b>Regra (por variavel):</b> calcula-se a mediana da variavel entre as
 * leituras da janela; uma leitura e marcada como anomala se divergir da mediana
 * alem de um limiar (absoluto + relativo) em alguma variavel-chave. As leituras
 * restantes formam a maioria e o valor consolidado e a media delas.</p>
 *
 * <p><b>Exemplo CT-02:</b> 4 sensores com chuva ~2 mm/h e 1 sensor bizantino com
 * 600 mm/h -> mediana ~2 -> o valor 600 e outlier -> o sensor e descartado e a
 * borda <b>nao</b> dispara alerta falso de tempestade.</p>
 */
public final class VotadorMaioria {

    private VotadorMaioria() {
        // Classe utilitaria.
    }

    /**
     * Resultado da votacao por maioria em uma janela.
     */
    public static final class Resultado {
        private final List<LeituraMeteorologica> aceitas;
        private final List<LeituraMeteorologica> descartadas;
        private final double chuva, vento, pressao, temp, umid, raios, rio;

        Resultado(List<LeituraMeteorologica> aceitas,
                  List<LeituraMeteorologica> descartadas,
                  double chuva, double vento, double pressao, double temp,
                  double umid, double raios, double rio) {
            this.aceitas = aceitas;
            this.descartadas = descartadas;
            this.chuva = chuva;
            this.vento = vento;
            this.pressao = pressao;
            this.temp = temp;
            this.umid = umid;
            this.raios = raios;
            this.rio = rio;
        }

        public List<LeituraMeteorologica> getAceitas() {
            return aceitas;
        }

        public List<LeituraMeteorologica> getDescartadas() {
            return descartadas;
        }

        public double getChuva() {
            return chuva;
        }

        public double getVento() {
            return vento;
        }

        public double getPressao() {
            return pressao;
        }

        public double getTemp() {
            return temp;
        }

        public double getUmid() {
            return umid;
        }

        public double getRaios() {
            return raios;
        }

        public double getRio() {
            return rio;
        }
    }

    /**
     * Aplica a votacao por maioria as leituras de uma janela.
     *
     * @param leituras leituras coletadas na janela (nao vazia)
     * @return resultado com leituras aceitas/descartadas e valores consolidados
     */
    public static Resultado votar(List<LeituraMeteorologica> leituras) {
        int n = leituras.size();

        double medChuva = mediana(leituras, "chuva");
        double medVento = mediana(leituras, "vento");
        double medPressao = mediana(leituras, "pressao");
        double medTemp = mediana(leituras, "temp");
        double medUmid = mediana(leituras, "umid");
        double medRaios = mediana(leituras, "raios");
        double medRio = mediana(leituras, "rio");

        List<LeituraMeteorologica> aceitas = new ArrayList<>();
        List<LeituraMeteorologica> descartadas = new ArrayList<>();

        for (LeituraMeteorologica l : leituras) {
            boolean anomalo =
                    outlier(l.getPrecipitacao(), medChuva, 3.0, 0.5)
                    || outlier(l.getVento(), medVento, 5.0, 0.5)
                    || outlier(l.getPressao(), medPressao, 3.0, 0.05)
                    || outlier(l.getTemperatura(), medTemp, 3.0, 0.5)
                    || outlier(l.getUmidade(), medUmid, 10.0, 0.5)
                    || outlier(l.getRaios(), medRaios, 1.0, 1.0)
                    || outlier(l.getNivelRio(), medRio, 20.0, 0.5);

            if (anomalo) {
                descartadas.add(l);
            } else {
                aceitas.add(l);
            }
        }

        // Valor consolidado = media das leituras aceitas (se houver).
        double chuva = media(aceitas, "chuva");
        double vento = media(aceitas, "vento");
        double pressao = media(aceitas, "pressao");
        double temp = media(aceitas, "temp");
        double umid = media(aceitas, "umid");
        double raios = media(aceitas, "raios");
        double rio = media(aceitas, "rio");

        return new Resultado(aceitas, descartadas, chuva, vento, pressao, temp,
                umid, raios, rio);
    }

    /** Verifica se um valor diverge da mediana alem dos limiares. */
    private static boolean outlier(double valor, double mediana, double limiarAbs, double fracao) {
        double diff = Math.abs(valor - mediana);
        double limiar = Math.max(limiarAbs, Math.abs(mediana) * fracao);
        return diff > limiar;
    }

    /**
     * Verifica se uma leitura e <b>fisicamente absurda</b> (falha bizantina),
     * ou seja, se alguma variavel esta fora de um intervalo fisicamente
     * plausivel. Isso separa um valor bizantino (ex.: 600 mm/h) de uma leitura
     * normal que apenas perdeu a votacao por maioria (minoria), como no CT-03.
     */
    public static boolean ehFisicamenteAbsurdo(LeituraMeteorologica l) {
        return l.getPrecipitacao() < 0 || l.getPrecipitacao() > 200
                || l.getVento() < 0 || l.getVento() > 300
                || l.getPressao() < 500 || l.getPressao() > 1100
                || l.getTemperatura() < -80 || l.getTemperatura() > 70
                || l.getUmidade() < 0 || l.getUmidade() > 100
                || l.getRaios() < 0 || l.getRaios() > 200
                || l.getNivelRio() < 0 || l.getNivelRio() > 5000;
    }

    /** Calcula a mediana de uma variavel entre as leituras. */
    private static double mediana(List<LeituraMeteorologica> leituras, String campo) {
        List<Double> valores = new ArrayList<>();
        for (LeituraMeteorologica l : leituras) {
            valores.add(valor(l, campo));
        }
        valores.sort(Double::compareTo);
        int n = valores.size();
        if (n % 2 == 1) {
            return valores.get(n / 2);
        }
        return (valores.get(n / 2 - 1) + valores.get(n / 2)) / 2.0;
    }

    /** Calcula a media de uma variavel entre as leituras aceitas. */
    private static double media(List<LeituraMeteorologica> leituras, String campo) {
        if (leituras.isEmpty()) {
            return 0.0;
        }
        double soma = 0.0;
        for (LeituraMeteorologica l : leituras) {
            soma += valor(l, campo);
        }
        return soma / leituras.size();
    }

    private static double valor(LeituraMeteorologica l, String campo) {
        return switch (campo) {
            case "chuva" -> l.getPrecipitacao();
            case "vento" -> l.getVento();
            case "pressao" -> l.getPressao();
            case "temp" -> l.getTemperatura();
            case "umid" -> l.getUmidade();
            case "raios" -> l.getRaios();
            case "rio" -> l.getNivelRio();
            default -> 0.0;
        };
    }
}

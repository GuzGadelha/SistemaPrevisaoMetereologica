package common;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Log - utilitario de registro (logging) com carimbo de tempo.
 *
 * <p>Cada linha de log recebe a hora local (HH:mm:ss.SSS) e o nome do componente
 * que a emitiu. Isso e essencial num sistema distribuido: como nao existe um
 * relogio global, os logs ordenados por tempo ajudam a "contar a historia" do
 * que aconteceu em cada no e a evidenciar os casos de teste (CT-01 a CT-05).</p>
 *
 * <p><b>Atributo:</b> {@link #FORMATADOR} e um {@link DateTimeFormatter} estatico
 * e imutavel, compartilhado com seguranca por todas as threads (o Java
 * {@code DateTimeFormatter} e thread-safe, tema visto nas praticas de colecoes
 * thread-safe).</p>
 */
public final class Log {

    private static final DateTimeFormatter FORMATADOR =
            DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private Log() {
        // Classe utilitaria: nao deve ser instanciada.
    }

    /**
     * Registra uma mensagem com o componente de origem.
     *
     * @param componente nome do processo que esta logando (ex.: "Borda-Norte")
     * @param mensagem   texto a ser registrado
     */
    public static void info(String componente, String mensagem) {
        System.out.printf("[%s] [%s] %s%n",
                LocalTime.now().format(FORMATADOR), componente, mensagem);
    }

    /**
     * Registra um erro/aviso com o componente de origem (saida de erro padrao).
     *
     * @param componente nome do processo que esta logando
     * @param mensagem   texto do erro/aviso
     */
    public static void erro(String componente, String mensagem) {
        System.err.printf("[%s] [%s] ERRO: %s%n",
                LocalTime.now().format(FORMATADOR), componente, mensagem);
    }

    /**
     * Registra um evento de tolerancia a falhas (destaque para a apresentacao).
     * Usa um prefixo visual {@code **EVENTO**} para facilitar a localizacao
     * dessas ocorrencias nos logs dos casos de teste.
     *
     * @param componente nome do processo
     * @param mensagem   descricao do evento
     */
    public static void evento(String componente, String mensagem) {
        System.out.printf("[%s] [%s] **EVENTO** %s%n",
                LocalTime.now().format(FORMATADOR), componente, mensagem);
    }

    /**
     * Imprime linhas em branco no console (saida padrao). Usado para separar
     * visualmente os blocos do log, por exemplo entre os casos de teste.
     *
     * @param quantidade numero de linhas em branco a imprimir
     */
    public static void linhasEmBranco(int quantidade) {
        for (int i = 0; i < quantidade; i++) {
            System.out.println();
        }
    }
}

package common;

/**
 * LamportClock - relogio logico de Lamport.
 *
 * <p>Permite ordenar eventos de forma total/parcial sem depender da hora real.
 * Regras (vistas na disciplina):</p>
 * <ol>
 *   <li>Evento interno ou envio de mensagem: {@code contador++} e a mensagem
 *       carrega {@code ts = contador}.</li>
 *   <li>Recebimento de mensagem com timestamp {@code tm}:
 *       {@code contador = max(contador, tm) + 1}.</li>
 * </ol>
 *
 * <p>Usado na camada de Compute para carimbar mensagens de eleicao/heartbeat e
 * obter uma ordem total (em caso de empate, desempata pelo id do no).</p>
 *
 * <p><b>Atributo:</b> {@link #contador} - valor corrente do relogio logico.</p>
 */
public class LamportClock {

    private int contador;

    /**
     * Registra um evento interno ou um envio de mensagem.
     *
     * @return o novo timestamp logico
     */
    public synchronized int tick() {
        contador++;
        return contador;
    }

    /**
     * Registra o recebimento de uma mensagem com timestamp logico {@code tm}.
     *
     * @param tm timestamp logico recebido
     * @return o novo timestamp logico local
     */
    public synchronized int receber(int tm) {
        contador = Math.max(contador, tm) + 1;
        return contador;
    }

    /**
     * @return valor atual do relogio logico.
     */
    public synchronized int get() {
        return contador;
    }
}

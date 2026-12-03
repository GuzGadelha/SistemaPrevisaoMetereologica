package common;

/**
 * RelogioSincronizado - relogio local com correcao de deriva (offset).
 *
 * <p>Cada no (sensor e borda) possui um relogio fisico que pode derivar do
 * tempo real. Esta classe guarda um {@link #offsetMs} que e somado ao relogio
 * do sistema para obter a "hora corrigida". A correcao segue o algoritmo de
 * Cristian/NTP visto na disciplina: o cliente mede o atraso de rede, estima o
 * deslocamento theta e ajusta o relogio local (nao se deve "voltar no tempo" de
 * forma brusca; aqui aplicamos o offset acumulado).</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #offsetMs} - deslocamento (em ms) entre o relogio local e a
 *       referencia. {@code agora() = System.currentTimeMillis() + offsetMs}.</li>
 * </ul>
 *
 * <p><b>Uso no CT-04:</b> a Borda-Norte recebe uma deriva de +10s
 * ({@link #injetarDeriva}) e, depois de consultar o servidor de tempo, aplica o
 * offset calculado ({@link #aplicarOffset}), corrigindo sua hora.</p>
 */
public class RelogioSincronizado {

    private long offsetMs;

    /**
     * Retorna a hora corrente corrigida (epoch ms).
     *
     * @return {@code System.currentTimeMillis() + offsetMs}
     */
    public synchronized long agora() {
        return System.currentTimeMillis() + offsetMs;
    }

    /**
     * Injeta uma deriva artificial no relogio local (usada para simular o
     * cenario do CT-04). Deriva positiva adianta o relogio; negativa atrasa.
     *
     * @param derivaMs valor a somar ao offset atual
     */
    public synchronized void injetarDeriva(long derivaMs) {
        long antes = offsetMs;
        offsetMs += derivaMs;
        Log.evento("Relogio", String.format("deriva injetada: %+d ms (offset total: %d ms)",
                derivaMs, offsetMs - antes == derivaMs ? offsetMs : offsetMs));
    }

    /**
     * Aplica um novo offset calculado (resultado da sincronizacao NTP).
     *
     * @param novoOffsetMs deslocamento estimado em relacao a referencia
     */
    public synchronized void aplicarOffset(long novoOffsetMs) {
        offsetMs = novoOffsetMs;
    }

    /**
     * Retorna o offset atual (para exibicao nos logs do CT-04).
     *
     * @return offset em ms
     */
    public synchronized long getOffsetMs() {
        return offsetMs;
    }
}

package compute;

import java.io.Serial;
import java.io.Serializable;

/**
 * MensagemControle - mensagem trocada entre as replicas do Compute (heartbeat e
 * eleicao de lider).
 *
 * <p>Trafega pelo socket TCP de cada replica (o mesmo usado para receber lotes
 * das bordas; o tipo da mensagem e distinguido por {@code instanceof}).
 * Carrega o <b>termo</b> Raft e o id do remetente, alem de um carimbo de
 * {@link common.LamportClock} para ordenacao total dos eventos de eleicao.</p>
 *
 * <p><b>Tipos ({@link #tipo}):</b></p>
 * <ul>
 *   <li>{@link #HEARTBEAT} - lider anuncia que esta vivo (carrega {@link #lider}).</li>
 *   <li>{@link #VOTE_REQUEST} - candidato pede voto (carrega seu id em {@link #de}).</li>
 *   <li>{@link #VOTE_GRANT} / {@link #VOTE_REJECT} - resposta do votante.</li>
 *   <li>{@link #OK} - confirmacao generica.</li>
 * </ul>
 *
 * <p><b>Atributos:</b> {@link #tipo}, {@link #termo}, {@link #de} (remetente),
 * {@link #lider} (lider conhecido), {@link #tsLogico} (timestamp de Lamport).</p>
 */
public class MensagemControle implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final int HEARTBEAT = 1;
    public static final int VOTE_REQUEST = 2;
    public static final int VOTE_GRANT = 3;
    public static final int VOTE_REJECT = 4;
    public static final int OK = 5;

    private final int tipo;
    private final int termo;
    private final int de;
    private final int lider;
    private final int tsLogico;

    public MensagemControle(int tipo, int termo, int de, int lider, int tsLogico) {
        this.tipo = tipo;
        this.termo = termo;
        this.de = de;
        this.lider = lider;
        this.tsLogico = tsLogico;
    }

    public int getTipo() {
        return tipo;
    }

    public int getTermo() {
        return termo;
    }

    public int getDe() {
        return de;
    }

    public int getLider() {
        return lider;
    }

    public int getTsLogico() {
        return tsLogico;
    }

    @Override
    public String toString() {
        return "MensagemControle{tipo=" + tipo + ", termo=" + termo
                + ", de=" + de + ", lider=" + lider + ", ts=" + tsLogico + "}";
    }
}

package common;

import java.io.Serial;
import java.io.Serializable;

/**
 * AnuncioLider - mensagem que uma replica do Compute envia ao Servico Unificado
 * quando se torna (ou deixa de ser) o lider.
 *
 * <p>Permite que o Servico Unificado mantenha o endereco do lider atual, para
 * rotear o Dashboard e as Bordas para a replica correta apos uma eleicao
 * (CT-05). E {@link Serializable} e trafega pelo socket TCP do servico de
 * autenticacao.</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #nome} - nome da replica (ex.: "Server-2").</li>
 *   <li>{@link #tcpPort} - porta TCP de dados da replica.</li>
 *   <li>{@link #rmiPort} - porta do registry RMI da replica.</li>
 *   <li>{@link #termo} - numero do termo Raft em que foi eleita.</li>
 * </ul>
 */
public class AnuncioLider implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String nome;
    private final int tcpPort;
    private final int rmiPort;
    private final int termo;

    public AnuncioLider(String nome, int tcpPort, int rmiPort, int termo) {
        this.nome = nome;
        this.tcpPort = tcpPort;
        this.rmiPort = rmiPort;
        this.termo = termo;
    }

    public String getNome() {
        return nome;
    }

    public int getTcpPort() {
        return tcpPort;
    }

    public int getRmiPort() {
        return rmiPort;
    }

    public int getTermo() {
        return termo;
    }

    @Override
    public String toString() {
        return nome + " (tcp=" + tcpPort + ", rmi=" + rmiPort + ", termo=" + termo + ")";
    }
}

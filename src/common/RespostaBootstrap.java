package common;

import java.io.Serial;
import java.io.Serializable;

/**
 * RespostaBootstrap - resposta do Servico Unificado a uma
 * {@link RequisicaoBootstrap}.
 *
 * <p>Carrega o resultado da autenticacao e o roteamento. Quando a credencial e
 * valida, {@link #sucesso} e {@code true}, um {@link TokenSessao} e emitido e o
 * endereco/porta de destino e preenchido (borda da zona, para sensores; lider do
 * Datacenter, para o dashboard). Quando invalida, {@link #sucesso} e
 * {@code false} e {@link #mensagem} explica o erro (CT-01).</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #sucesso} - {@code true} se autenticado e roteado.</li>
 *   <li>{@link #token} - token de sessao (nulo em caso de falha).</li>
 *   <li>{@link #mensagem} - descricao do resultado/erro.</li>
 *   <li>{@link #enderecoDestino} - IP do destino (borda ou lider).</li>
 *   <li>{@link #portaDestino} - porta do destino.</li>
 *   <li>{@link #nomeDestino} - nome logico do destino (ex.: "Borda-Norte").</li>
 * </ul>
 */
public class RespostaBootstrap implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final boolean sucesso;
    private final TokenSessao token;
    private final String mensagem;
    private final String enderecoDestino;
    private final int portaDestino;
    private final String nomeDestino;

    /**
     * Constroi uma resposta completa (sucesso ou falha).
     */
    public RespostaBootstrap(boolean sucesso, TokenSessao token, String mensagem,
                             String enderecoDestino, int portaDestino,
                             String nomeDestino) {
        this.sucesso = sucesso;
        this.token = token;
        this.mensagem = mensagem;
        this.enderecoDestino = enderecoDestino;
        this.portaDestino = portaDestino;
        this.nomeDestino = nomeDestino;
    }

    /** Fabrica de resposta de falha (rejeicao de autenticacao). */
    public static RespostaBootstrap falha(String mensagem) {
        return new RespostaBootstrap(false, null, mensagem, null, -1, null);
    }

    /* ------------------------- getters ------------------------- */

    public boolean isSucesso() {
        return sucesso;
    }

    public TokenSessao getToken() {
        return token;
    }

    public String getMensagem() {
        return mensagem;
    }

    public String getEnderecoDestino() {
        return enderecoDestino;
    }

    public int getPortaDestino() {
        return portaDestino;
    }

    public String getNomeDestino() {
        return nomeDestino;
    }

    @Override
    public String toString() {
        return sucesso
                ? "OK -> " + nomeDestino + " (" + enderecoDestino + ":" + portaDestino + ")"
                : "REJEITADO: " + mensagem;
    }
}

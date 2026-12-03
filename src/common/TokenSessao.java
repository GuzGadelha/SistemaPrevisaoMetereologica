package common;

import java.io.Serial;
import java.io.Serializable;

/**
 * TokenSessao - token de sessao emitido pelo Servico Unificado.
 *
 * <p>Apos validar as credenciais, o {@code UnifiedAuthServer} emite um token
 * simples (identificador aleatorio + carimbo de tempo). O token serve como
 * prova de autenticacao para as etapas seguintes, permitindo demonstrar o fluxo
 * "autenticar uma vez e operar depois" pedido no CT-01.</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #valor} - string aleatoria que identifica a sessao.</li>
 *   <li>{@link #emissor} - nome do componente que emitiu o token.</li>
 *   <li>{@link #emitidoEm} - instante de emissao (epoch ms).</li>
 * </ul>
 */
public class TokenSessao implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String valor;
    private final String emissor;
    private final long emitidoEm;

    public TokenSessao(String valor, String emissor, long emitidoEm) {
        this.valor = valor;
        this.emissor = emissor;
        this.emitidoEm = emitidoEm;
    }

    public String getValor() {
        return valor;
    }

    public String getEmissor() {
        return emissor;
    }

    public long getEmitidoEm() {
        return emitidoEm;
    }

    @Override
    public String toString() {
        return valor;
    }
}

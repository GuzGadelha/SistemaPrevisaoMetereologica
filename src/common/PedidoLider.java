package common;

import java.io.Serial;
import java.io.Serializable;

/**
 * PedidoLider - requisicao que Bordas/Dashboard enviam ao Servico Unificado
 * para descobrir qual replica do Compute e o lider atual.
 *
 * <p>E um objeto-marcador (sem campos): o Servico Unificado responde com o
 * {@link AnuncioLider} vigente. Usado para o redirecionamento apos uma eleicao
 * (CT-05), quando o endereco do lider muda.</p>
 */
public class PedidoLider implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}

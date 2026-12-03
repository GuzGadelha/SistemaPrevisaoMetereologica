package common;

import java.io.Serial;
import java.io.Serializable;

/**
 * RequisicaoBootstrap - pedido inicial enviado ao Servico Unificado.
 *
 * <p>E o corpo da "unica requisicao inicial" descrita no enunciado: o
 * componente (sensor ou dashboard) envia suas credenciais e o tipo de servico
 * que deseja. Em resposta, recebe um {@link RespostaBootstrap} com o token e o
 * endereco para onde deve seguir (borda ou lider do Datacenter).</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #id} - identificador/usuario (ex.: "Sensor_Norte_01" ou
 *       "operador_defesa_civil").</li>
 *   <li>{@link #senha} - credencial secreta.</li>
 *   <li>{@link #tipo} - "SENSOR" ou "DASHBOARD" (define o roteamento).</li>
 * </ul>
 */
public class RequisicaoBootstrap implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Tipo usado por sensores (sao roteados para a borda da sua zona). */
    public static final String TIPO_SENSOR = "SENSOR";

    /** Tipo usado pelo operador da Defesa Civil (roteado para o lider). */
    public static final String TIPO_DASHBOARD = "DASHBOARD";

    private final String id;
    private final String senha;
    private final String tipo;

    public RequisicaoBootstrap(String id, String senha, String tipo) {
        this.id = id;
        this.senha = senha;
        this.tipo = tipo;
    }

    public String getId() {
        return id;
    }

    public String getSenha() {
        return senha;
    }

    public String getTipo() {
        return tipo;
    }
}

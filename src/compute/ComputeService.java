package compute;

import common.Config;
import common.LoteMeteorologico;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * ComputeService - interface RMI da camada de Computacao (Compute) consumida
 * pelo Dashboard da Defesa Civil.
 *
 * <p>O Dashboard obtem o stub deste servico via lookup no registry RMI da replica
 * lider e chama os metodos de consulta analitica. Como cada replica exporta o
 * servico, o Dashboard pode descobrir o lider chamando {@link #isLider()} e,
 * em caso de falha (lider derrubado no CT-05), reconectar em outra replica.</p>
 *
 * <p><b>Metodos:</b></p>
 * <ul>
 *   <li>{@link #isLider()} - informa se esta replica e o lider.</li>
 *   <li>{@link #getStatusZonas()} - status resumido das zonas Norte/Sul.</li>
 *   <li>{@link #consultaRiscoAlagamento()} - analise de risco de alagamento.</li>
 *   <li>{@link #consultaAuditoriaSaude()} - auditoria de saude dos 10 sensores.</li>
 *   <li>{@link #getAnalises()} - as 5 analises globais como texto.</li>
 *   <li>{@link #getEventos()} - historico de eventos de tolerancia a falhas.</li>
 * </ul>
 */
public interface ComputeService extends Remote {

    boolean isLider() throws RemoteException;

    String getStatusZonas() throws RemoteException;

    String consultaRiscoAlagamento() throws RemoteException;

    String consultaAuditoriaSaude() throws RemoteException;

    String getAnalises() throws RemoteException;

    List<String> getEventos() throws RemoteException;

    /** @return nome da replica (ex.: "Server-1"). */
    String getNome() throws RemoteException;
}

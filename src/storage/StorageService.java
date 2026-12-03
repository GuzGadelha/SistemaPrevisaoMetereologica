package storage;

import common.LoteMeteorologico;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * StorageService - interface RMI da camada de Armazenamento Remoto.
 *
 * <p>Define o contrato (a "IDL" do RPC, no espirito do material de RPC/RMI da
 * disciplina) entre a camada de Computacao (Compute) e os nos de Armazenamento
 * (Storage). Como manda o enunciado, Compute e Storage se comunicam
 * <b>obrigatoriamente via RPC</b>, permitindo escala independente, isolamento de
 * falhas e consistencia por quorum.</p>
 *
 * <p>Metodos (nomes do enunciado entre parenteses):</p>
 * <ul>
 *   <li>{@link #persistBatch(LoteMeteorologico)} - {@code PersistBatch()}: grava
 *       um lote consolidado enviado por uma borda.</li>
 *   <li>{@link #replicateRecord(String, String)} - {@code ReplicateRecord()}:
 *       replica um registro nomeado (ex.: resultado de uma analise global).</li>
 *   <li>{@link #queryHistory()} - {@code QueryHistory()}: devolve o historico de
 *       registros persistidos.</li>
 * </ul>
 *
 * <p>Todos os metodos declaram {@link RemoteException}, como exige o RMI.</p>
 */
public interface StorageService extends Remote {

    /**
     * Persiste um lote meteorologico consolidado.
     *
     * @param lote lote vindo da borda
     * @return {@code true} se gravado com sucesso
     * @throws RemoteException em falha de comunicacao
     */
    boolean persistBatch(LoteMeteorologico lote) throws RemoteException;

    /**
     * Replica um registro nomeado (analise global, alerta, etc.).
     *
     * @param tipo     categoria do registro (ex.: "nowcasting", "alagamento")
     * @param conteudo texto/valor do registro
     * @return {@code true} se gravado com sucesso
     * @throws RemoteException em falha de comunicacao
     */
    boolean replicateRecord(String tipo, String conteudo) throws RemoteException;

    /**
     * Devolve o historico completo de registros (lotes e analises) como strings.
     *
     * @return lista de registros em ordem de chegada
     * @throws RemoteException em falha de comunicacao
     */
    List<String> queryHistory() throws RemoteException;

    /**
     * Devolve a quantidade de lotes persistidos (para conferir a replicacao
     * identica entre os nos - CT-03).
     *
     * @return numero de lotes
     * @throws RemoteException em falha de comunicacao
     */
    int getQuantidadeLotes() throws RemoteException;

    /**
     * Devolve os registros nomeados (mapa tipo -> conteudo) persistidos.
     *
     * @return mapa de resultados atuais por tipo
     * @throws RemoteException em falha de comunicacao
     */
    java.util.Map<String, String> getRegistros() throws RemoteException;

    /**
     * Devolve os lotes persistidos (objetos completos). Usado pela replica do
     * Compute recem-eleita para reconstruir seu estado apos um failover
     * (CT-05), garantindo a continuidade dos graficos no Dashboard.
     *
     * @return lista dos lotes persistidos
     * @throws RemoteException em falha de comunicacao
     */
    List<LoteMeteorologico> listarLotes() throws RemoteException;
}

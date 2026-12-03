package storage;

import common.LoteMeteorologico;
import common.Log;

import java.rmi.RemoteException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * StorageServiceImpl - implementacao do {@link StorageService} em um no.
 *
 * <p>Mantem o "banco de dados" local do no de armazenamento em memoria, usando
 * colecoes thread-safe (tema das praticas offline 1):</p>
 * <ul>
 *   <li>{@link #lotes} - {@link CopyOnWriteArrayList} com os lotes persistidos
 *       (as escritas vem do lider via RPC; leituras sao frequentes e concorrem).</li>
 *   <li>{@link #registros} - {@link ConcurrentHashMap} dos registros nomeados
 *       (tipo -> conteudo).</li>
 *   <li>{@link #historico} - {@link CopyOnWriteArrayList} com todos os registros
 *       como texto, para {@link #queryHistory()}.</li>
 * </ul>
 *
 * <p>Cada no tem sua propria instancia (replicacao): o lider grava em todos e
 * valida o quorum de escrita (W = 2 de 3 nos).</p>
 */
public class StorageServiceImpl implements StorageService {

    private final String nome;

    private final List<LoteMeteorologico> lotes = new CopyOnWriteArrayList<>();
    private final Map<String, String> registros = new ConcurrentHashMap<>();
    private final List<String> historico = new CopyOnWriteArrayList<>();

    public StorageServiceImpl(String nome) {
        this.nome = nome;
    }

    @Override
    public boolean persistBatch(LoteMeteorologico lote) throws RemoteException {
        lotes.add(lote);
        String linha = "LOTE|" + lote.getBorda() + "|origem=" + lote.getTimestampOrigem()
                + "|leituras=" + lote.getLeituras().size()
                + "|descartadas=" + lote.getLeiturasDescartadas().size();
        historico.add(linha);
        Log.info(nome, "PersistBatch: " + lote + " (total=" + lotes.size() + ")");
        return true;
    }

    @Override
    public boolean replicateRecord(String tipo, String conteudo) throws RemoteException {
        registros.put(tipo, conteudo);
        historico.add("REC|" + tipo + "|" + conteudo);
        Log.info(nome, "ReplicateRecord[" + tipo + "]: " + conteudo);
        return true;
    }

    @Override
    public List<String> queryHistory() throws RemoteException {
        return List.copyOf(historico);
    }

    @Override
    public int getQuantidadeLotes() throws RemoteException {
        return lotes.size();
    }

    @Override
    public Map<String, String> getRegistros() throws RemoteException {
        return Map.copyOf(registros);
    }

    @Override
    public List<LoteMeteorologico> listarLotes() throws RemoteException {
        return new java.util.ArrayList<>(lotes);
    }
}

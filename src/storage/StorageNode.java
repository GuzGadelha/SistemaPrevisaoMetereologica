package storage;

import common.Config;
import common.Log;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;

/**
 * StorageNode - processo/no de Armazenamento Remoto.
 *
 * <p>Cada instancia e um "banco de dados distribuido e independente" rodando em
 * um processo/maquina separado (aqui, uma JVM/thread separada). Exporta o
 * {@link StorageService} via RMI em um registry proprio, para que a replica
 * lider do Compute o invoque remotamente (PersistBatch, ReplicateRecord,
 * QueryHistory) - o mesmo padrao RMI das praticas do professor.</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #nome} - identificador ("Storage-Node-1".."Storage-Node-3").</li>
 *   <li>{@link #rmiPort} - porta do registry RMI do no.</li>
 *   <li>{@link #impl} - implementacao local do servico.</li>
 * </ul>
 */
public class StorageNode implements Runnable {

    private final String nome;
    private final int rmiPort;
    private final StorageServiceImpl impl;

    /**
     * @param nome    identificador do no
     * @param rmiPort porta do registry RMI
     */
    public StorageNode(String nome, int rmiPort) {
        this.nome = nome;
        this.rmiPort = rmiPort;
        this.impl = new StorageServiceImpl(nome);
    }

    public String getNome() {
        return nome;
    }

    public int getRmiPort() {
        return rmiPort;
    }

    /**
     * Ponto de entrada para executar um no de Storage como processo
     * independente: {@code java -cp out storage.StorageNode <indice 0..2>}.
     */
    public static void main(String[] args) {
        int index = args.length > 0 ? Integer.parseInt(args[0]) : 0;
        String nome = Config.STORAGE_NAMES[index];
        int porta = Config.STORAGE_RMI_PORTS[index];
        new StorageNode(nome, porta).run();
    }

    @Override
    public void run() {
        try {
            System.setProperty("java.rmi.server.hostname", Config.HOST);

            StorageService skeleton = (StorageService)
                    UnicastRemoteObject.exportObject(impl, 0);

            LocateRegistry.createRegistry(rmiPort);
            Registry registro = LocateRegistry.getRegistry(rmiPort);
            registro.bind("Storage", skeleton);

            Log.info(nome, "no de armazenamento pronto (RMI registry na porta " + rmiPort + ")");

            // Mantem o processo vivo (o registro RMI fica ativo enquanto a JVM
            // viver; aqui a thread so impede o encerramento prematuro).
            while (true) {
                Thread.sleep(3600_000L);
            }

        } catch (Exception e) {
            Log.erro(nome, "falha ao iniciar: " + e.getMessage());
        }
    }
}

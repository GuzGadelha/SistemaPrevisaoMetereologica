package common;

import java.net.DatagramPacket;
import java.net.DatagramSocket;

/**
 * ServidorTempo - servidor de tempo (algoritmo de Cristian/NTP simplificado).
 *
 * <p>Responde consultas de tempo via UDP usando a troca de mensagens descrita
 * no material de sincronizacao (parte 1): o cliente envia {@code a} (instante em
 * que leu seu relogio); o servidor registra {@code x} ao receber e {@code y}
 * logo antes de responder; o cliente, ao receber, le {@code b}. Com esses quatro
 * valores o cliente calcula o deslocamento theta = ((x-a)+(y-b))/2.</p>
 *
 * <p>Este servidor roda como uma {@link Runnable} (thread propria) e usa a
 * referencia de tempo do processo que o hospeda (no caso, o Servico Unificado),
 * que representa o "relogio mestre" do sistema.</p>
 *
 * <p><b>Atributos:</b></p>
 * <ul>
 *   <li>{@link #porta} - porta UDP em que escuta.</li>
 *   <li>{@link #rodando} - flag que controla o laco de atendimento.</li>
 * </ul>
 */
public class ServidorTempo implements Runnable {

    private final int porta;
    private volatile boolean rodando = true;

    /**
     * @param porta porta UDP onde o servidor de tempo escutara.
     */
    public ServidorTempo(int porta) {
        this.porta = porta;
    }

    @Override
    public void run() {
        try (DatagramSocket socket = new DatagramSocket(porta)) {
            Log.info("ServidorTempo", "escutando consultas NTP/Cristian na porta " + porta);
            byte[] buffer = new byte[256];
            while (rodando) {
                DatagramPacket recebido = new DatagramPacket(buffer, buffer.length);
                socket.receive(recebido);

                // 1. Cliente enviou "a=<ms>".
                String pedido = new String(recebido.getData(), 0, recebido.getLength()).trim();
                long a = Long.parseLong(pedido.replace("a=", ""));
                long x = System.currentTimeMillis(); // instante de recebimento

                // Pequena pausa representa o tempo de processamento no servidor.
                Thread.sleep(2);
                long y = System.currentTimeMillis(); // instante antes de responder

                // 2. Resposta "a=<a>;x=<x>;y=<y>".
                String resposta = String.format("a=%d;x=%d;y=%d", a, x, y);
                byte[] dados = resposta.getBytes();
                DatagramPacket envio = new DatagramPacket(dados, dados.length,
                        recebido.getAddress(), recebido.getPort());
                socket.send(envio);
            }
        } catch (Exception e) {
            Log.erro("ServidorTempo", "encerrado: " + e.getMessage());
        }
    }

    /** Encerra o laco de atendimento. */
    public void parar() {
        rodando = false;
    }
}

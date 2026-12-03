package common;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

/**
 * Ntp - cliente do protocolo de tempo (Cristian/NTP simplificado).
 *
 * <p>Implementa o lado cliente da troca de 4 timestamps apresentada na
 * disciplina. Calcula o deslocamento theta do relogio local em relacao ao servidor
 * de tempo:</p>
 *
 * <pre>
 *   a  = instante (relogio local) do envio da consulta;
 *   x  = instante (relogio do servidor) de recebimento;
 *   y  = instante (relogio do servidor) antes de responder;
 *   b  = instante (relogio local) de recebimento da resposta;
 *   theta  = ((x - a) + (y - b)) / 2
 * </pre>
 *
 * <p>O valor theta e quanto o relogio local deve ser adiantado/atrasado para se
 * igualar ao do servidor. Um theta negativo significa que o relogio local esta
 * adiantado e deve ser atrasado (caso do CT-04, com deriva de +10s).</p>
 */
public final class Ntp {

    private Ntp() {
        // Classe utilitaria.
    }

    /**
     * Consulta o servidor de tempo e retorna o offset (theta) calculado.
     *
     * @param host  endereco do servidor de tempo
     * @param porta porta UDP do servidor de tempo
     * @return deslocamento theta em ms (positivo = relogio local atrasado)
     * @throws Exception se a troca de datagramas falhar
     */
    public static long calcularOffset(String host, int porta) throws Exception {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(3000);
            InetAddress endereco = InetAddress.getByName(host);

            long a = System.currentTimeMillis();
            byte[] pedido = ("a=" + a).getBytes();
            DatagramPacket envio = new DatagramPacket(pedido, pedido.length, endereco, porta);
            socket.send(envio);

            byte[] buffer = new byte[256];
            DatagramPacket recebido = new DatagramPacket(buffer, buffer.length);
            socket.receive(recebido);
            long b = System.currentTimeMillis();

            String resposta = new String(recebido.getData(), 0, recebido.getLength()).trim();
            // Formato "a=<a>;x=<x>;y=<y>".
            String[] partes = resposta.split(";");
            long aServ = Long.parseLong(partes[0].replace("a=", ""));
            long x = Long.parseLong(partes[1].replace("x=", ""));
            long y = Long.parseLong(partes[2].replace("y=", ""));

            long offset = ((x - aServ) + (y - b)) / 2;
            return offset;
        }
    }
}

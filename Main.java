/**
 * Main - ponto de entrada do projeto "Pratica Offline 2".
 *
 * <p>Executa a demonstracao completa (casos CT-01 a CT-05) ou inicia um
 * componente especifico como processo independente:</p>
 *
 * <pre>
 * java -cp out Main                       // roda o Simulador (CT-01..CT-05)
 * java -cp out Main simular               // idem
 * java -cp out Main auth                  // Servico Unificado + servidor de tempo
 * java -cp out Main storage 0             // Storage-Node-1 (indices 0..2)
 * java -cp out Main compute 0             // Server-1 (indices 0..2)
 * java -cp out Main edge Norte            // Borda-Norte (Norte|Sul)
 * java -cp out Main sensor Sensor_Norte_01 Norte senha123
 * java -cp out Main dashboard             // Dashboard da Defesa Civil
 * </pre>
 */
public class Main {

    public static void main(String[] args) {
        String op = args.length == 0 ? "simular" : args[0].toLowerCase();

        switch (op) {
            case "simular", "all" -> sim.Simulador.executar();
            case "auth" -> auth.UnifiedAuthServer.main(new String[0]);
            case "storage" -> storage.StorageNode.main(resto(args));
            case "compute" -> compute.ComputeServer.main(resto(args));
            case "edge" -> edge.EdgeServer.main(resto(args));
            case "sensor" -> sensor.Sensor.main(resto(args));
            case "dashboard" -> dashboard.Dashboard.main(new String[0]);
            default -> {
                System.err.println("Uso: java -cp out Main "
                        + "[simular|auth|storage|compute|edge|sensor|dashboard] [args]");
                System.exit(1);
            }
        }
    }

    /** Devolve os argumentos apos o primeiro (o comando). */
    private static String[] resto(String[] args) {
        return java.util.Arrays.copyOfRange(args, 1, args.length);
    }
}

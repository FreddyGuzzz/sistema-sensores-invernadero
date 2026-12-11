package mx.itson.invernaderos.broker;

import java.nio.file.Path;

/**
 * Punto de entrada del Nodo Broker de Eventos (MOM Publish/Subscribe).
 */
public class BrokerEventosMain {
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 6000;
        Path journal = Path.of("datos", "broker-events.jsonl");

        BrokerEventosServer server = new BrokerEventosServer(port, journal);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[BROKER] Deteniendo servidor de eventos...");
            server.close();
        }));
        server.start();

        // Mantener hilo principal activo
        Thread.currentThread().join();
    }
}

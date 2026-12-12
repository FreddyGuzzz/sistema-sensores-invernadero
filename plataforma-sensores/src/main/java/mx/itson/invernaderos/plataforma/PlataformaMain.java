package mx.itson.invernaderos.plataforma;

import mx.itson.invernaderos.common.domain.Invernadero;
import mx.itson.invernaderos.common.domain.ReglaAlarma;
import mx.itson.invernaderos.common.domain.Sensor;
import mx.itson.invernaderos.common.messaging.BrokerTcpClient;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.plataforma.alarmas.ConfiguracionAlarmasService;
import mx.itson.invernaderos.plataforma.alarmas.MotorReglasSuscriptor;
import mx.itson.invernaderos.plataforma.alarmas.RegistroAlarmasService;
import mx.itson.invernaderos.plataforma.ingesta.DecodificadorFactory;
import mx.itson.invernaderos.plataforma.ingesta.ServidorTcpIngesta;
import mx.itson.invernaderos.plataforma.integracion.ApiRestServer;
import mx.itson.invernaderos.plataforma.persistencia.*;
import mx.itson.invernaderos.plataforma.reportes.ServicioConsultas;
import mx.itson.invernaderos.plataforma.reportes.ServicioReportes;
import mx.itson.invernaderos.plataforma.sensores.RegistroSensoresService;

import java.nio.file.Path;

/**
 * Punto de entrada del Servidor de Aplicación SEGURO (Entrega Final - Unidad 3).
 */
public class PlataformaMain {
    public static void main(String[] args) throws Exception {
        int tcpPort = args.length > 0 ? Integer.parseInt(args[0]) : 5000;
        int httpsPort = args.length > 1 ? Integer.parseInt(args[1]) : 8443;
        String brokerHost = args.length > 2 ? args[2] : "localhost";
        int brokerPort = args.length > 3 ? Integer.parseInt(args[3]) : 6000;

        Path dbPath = Path.of("datos", "invernaderos.db");

        // 1. Módulo de Persistencia (Repository + SQLite JDBC con PreparedStatement)
        DatabaseManager dbManager = new DatabaseManager(dbPath);
        ISensorRepository sensorRepo = new SqliteSensorRepository(dbManager);
        IMedicionRepository medicionRepo = new SqliteMedicionRepository(dbManager);
        IAlarmaRepository alarmaRepo = new SqliteAlarmaRepository(dbManager);

        // 2. Gestión de Sensores y Alarmas
        RegistroSensoresService sensoresService = new RegistroSensoresService(sensorRepo);
        ConfiguracionAlarmasService configAlarmasService = new ConfiguracionAlarmasService(alarmaRepo);
        RegistroAlarmasService registroAlarmasService = new RegistroAlarmasService(alarmaRepo);
        cargarDatosIniciales(sensoresService, configAlarmasService);

        // 3. Cliente MOM Seguro con tokens diferenciados por módulo (Principio de Mínimo Privilegio)
        BrokerTcpClient brokerClient = new BrokerTcpClient(brokerHost, brokerPort, SecurityConfig.TOKEN_INGESTA);
        brokerClient.registrarTokenModulo("modulo-ingesta-tcp", SecurityConfig.TOKEN_INGESTA);
        brokerClient.registrarTokenModulo("modulo-persistencia", SecurityConfig.TOKEN_PERSISTENCIA);
        brokerClient.registrarTokenModulo("modulo-motor-reglas", SecurityConfig.TOKEN_MOTOR_REGLAS);

        // 4. Suscriptores MOM
        new PersistenciaMedicionesSuscriptor(medicionRepo).iniciar(brokerClient);
        new MotorReglasSuscriptor(alarmaRepo, sensorRepo, brokerClient).iniciar(brokerClient);

        // 5. Módulo de Ingesta (TCP/TLS 1.3 + Auth Gateway + HMAC-SHA256)
        ServidorTcpIngesta servidorTcp = new ServidorTcpIngesta(
                tcpPort, new DecodificadorFactory(), brokerClient,
                id -> sensorRepo.buscarPorId(id).map(Sensor::estaActivo).orElse(true));
        servidorTcp.start();

        // 6. Módulo de Reportes e Integración (HTTPS TLS 1.3 + JWT + X-API-Key + Rate Limit)
        ServicioConsultas servicioConsultas = new ServicioConsultas(medicionRepo, sensorRepo);
        ServicioReportes servicioReportes = new ServicioReportes(servicioConsultas, sensorRepo);
        ApiRestServer apiRest = new ApiRestServer(
                httpsPort, sensoresService, configAlarmasService, registroAlarmasService,
                servicioConsultas, servicioReportes
        );
        apiRest.start();

        System.out.println("====================================================================");
        System.out.println(" [PLATAFORMA SEGURA DE SENSORES] Todos los módulos iniciados");
        System.out.printf("  - Ingesta TCP/TLS 1.3 : puerto %d (Auth + HMAC-SHA256)%n", tcpPort);
        System.out.printf("  - API HTTPS & Web UI  : https://localhost:%d (JWT + X-API-Key)%n", httpsPort);
        System.out.printf("  - Broker MOM TLS 1.3  : %s:%d (Tokens + ACL + HMAC)%n", brokerHost, brokerPort);
        System.out.printf("  - Base de Datos SQLite: %s%n", dbPath.toAbsolutePath());
        System.out.println("====================================================================");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[PLATAFORMA] Cerrando módulos seguros...");
            servidorTcp.close();
            apiRest.close();
            brokerClient.close();
        }));

        Thread.currentThread().join();
    }

    public static void cargarDatosIniciales(RegistroSensoresService sensoresService,
                                            ConfiguracionAlarmasService configAlarmasService) {
        if (!sensoresService.listarSensores().isEmpty()) return;
        Invernadero inv1 = sensoresService.registrarInvernadero("Invernadero Norte - Rosas", "Sector A, Valle del Yaqui");
        Invernadero inv2 = sensoresService.registrarInvernadero("Invernadero Sur - Tomate Cherry", "Sector B, Valle del Yaqui");

        sensoresService.registrarSensor(new Sensor("AGRO-01", inv1.getId(), "AgroSense", "AS-Ind-500", "ACTIVO", "0x01 Big-Endian Float32 + HMAC"));
        sensoresService.registrarSensor(new Sensor("ESP32-02", inv1.getId(), "ESP32Custom", "ESP32-DHT22", "ACTIVO", "0x02 Little-Endian ScaledInt16 + HMAC"));
        sensoresService.registrarSensor(new Sensor("GT01", inv2.getId(), "GreenTechPro", "GT-Pro-F10", "ACTIVO", "0x03 Fahrenheit + XOR + HMAC"));

        configAlarmasService.crearRegla(new ReglaAlarma(
                null, "AGRO-01", "TEMPERATURA_MAX", 35.0, true,
                "supervisor.norte@invernaderos.mx", "mobile-token-supervisor-01"));
        configAlarmasService.crearRegla(new ReglaAlarma(
                null, "ESP32-02", "HUMEDAD_MAX", 80.0, true,
                "plagas.control@invernaderos.mx", "mobile-token-agronomo-02"));
        configAlarmasService.crearRegla(new ReglaAlarma(
                null, "GT01", "TEMPERATURA_MAX", 34.0, true,
                "supervisor.sur@invernaderos.mx", "mobile-token-supervisor-03"));

        System.out.println("[PLATAFORMA] Datos iniciales cargados: 2 invernaderos, 3 sensores multimarca, 3 reglas de alarma.");
    }
}

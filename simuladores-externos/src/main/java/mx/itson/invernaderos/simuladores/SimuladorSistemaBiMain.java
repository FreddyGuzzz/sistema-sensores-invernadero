package mx.itson.invernaderos.simuladores;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Simulador SEGURO del Sistema Externo de Estadística / BI.
 * Consume la API sobre HTTPS (TLS 1.3) validando certificado con truststore.p12 + X-API-Key.
 */
public class SimuladorSistemaBiMain {
    public static void main(String[] args) throws Exception {
        String baseUrl = args.length > 0 ? args[0] : "https://localhost:8443";
        int intervaloSeg = args.length > 1 ? Integer.parseInt(args[1]) : 8;

        Path truststore = SecurityConfig.resolveCertPath(SecurityConfig.TRUSTSTORE_PATH);
        HttpClient client = TlsContextFactory.createHttpsClient(truststore, SecurityConfig.requireStorePassword());

        System.out.println("====================================================================");
        System.out.println(" [SISTEMA EXTERNO BI / ESTADÍSTICA] Cliente HTTPS (TLS 1.3)");
        System.out.printf("  - Endpoint Integración: %s/api/v1/bi/export%n", baseUrl);
        System.out.printf("  - Periodo de consulta : cada %d segundos%n", intervaloSeg);
        System.out.println("====================================================================");

        // 1. Prueba de seguridad: intento SIN X-API-Key -> espera 401
        HttpRequest reqNoAuth = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/bi/export")).GET().build();
        HttpResponse<String> respNoAuth = client.send(reqNoAuth, HttpResponse.BodyHandlers.ofString());
        System.out.printf("[BI][SEGURIDAD] Petición HTTPS SIN API Key -> HTTP %d (%s)%n",
                respNoAuth.statusCode(), respNoAuth.body());

        // 2. Ciclo periódico autorizado con X-API-Key
        int iter = 1;
        while (true) {
            HttpRequest reqAuth = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v1/bi/export"))
                    .header("X-API-Key", SecurityConfig.BI_API_KEY)
                    .GET().build();

            HttpResponse<String> resp = client.send(reqAuth, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                analizarPayload(iter, resp.body());
            } else {
                System.err.printf("[BI][HTTP %d] %s%n", resp.statusCode(), resp.body());
            }
            iter++;
            Thread.sleep(intervaloSeg * 1000L);
        }
    }

    private static void analizarPayload(int iter, String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonArray mediciones = root.getAsJsonArray("mediciones");
        List<Double> temps = new ArrayList<>();
        List<Double> hums = new ArrayList<>();
        for (JsonElement el : mediciones) {
            JsonObject m = el.getAsJsonObject();
            temps.add(m.get("temperatura").getAsDouble());
            hums.add(m.get("humedad").getAsDouble());
        }

        System.out.printf("%n============= [BI / ESTADÍSTICA HTTPS - Extracción #%d] =============%n", iter);
        System.out.printf(" Registros recuperados vía HTTPS : %d%n", temps.size());
        if (!temps.isEmpty()) {
            double avgT = temps.stream().mapToDouble(d -> d).average().orElse(0);
            double stdT = Math.sqrt(temps.stream().mapToDouble(v -> Math.pow(v - avgT, 2)).average().orElse(0));
            double avgH = hums.stream().mapToDouble(d -> d).average().orElse(0);
            System.out.printf(" Temperatura (°C) -> Media: %.2f | Desv.Est: %.2f | Predicción lineal: %.2f°C%n",
                    avgT, stdT, predecirLineal(temps));
            System.out.printf(" Humedad (%%)      -> Media: %.2f%%%n", avgH);
            for (JsonElement pEl : root.getAsJsonArray("promediosPorInvernadero")) {
                JsonObject p = pEl.getAsJsonObject();
                System.out.printf("  * %-32s -> Temp: %5.2f°C | Hum: %5.2f%% (%d lecturas)%n",
                        p.get("nombre").getAsString(),
                        p.get("promedioTemperaturaC").getAsDouble(),
                        p.get("promedioHumedadPct").getAsDouble(),
                        p.get("totalMediciones").getAsInt());
            }
        }
        System.out.println("=====================================================================");
    }

    private static double predecirLineal(List<Double> y) {
        int n = y.size();
        if (n < 2) return y.get(n - 1);
        double sx = 0, sy = 0, sxy = 0, sx2 = 0;
        for (int i = 0; i < n; i++) {
            sx += i; sy += y.get(i); sxy += i * y.get(i); sx2 += (double) i * i;
        }
        double denom = n * sx2 - sx * sx;
        if (denom == 0) return y.get(n - 1);
        double m = (n * sxy - sx * sy) / denom;
        double b = (sy - m * sx) / n;
        return m * n + b;
    }
}

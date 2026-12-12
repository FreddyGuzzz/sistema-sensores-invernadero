package mx.itson.invernaderos.plataforma.persistencia;

import mx.itson.invernaderos.common.domain.*;
import mx.itson.invernaderos.plataforma.alarmas.ConfiguracionAlarmasService;
import mx.itson.invernaderos.plataforma.alarmas.MotorReglasSuscriptor;
import mx.itson.invernaderos.plataforma.alarmas.RegistroAlarmasService;
import mx.itson.invernaderos.plataforma.sensores.RegistroSensoresService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PersistenciaYAlarmasTest {

    @Test
    void crudSensoresMedicionesYMotorDeReglas(@TempDir Path tempDir) {
        DatabaseManager db = new DatabaseManager(tempDir.resolve("unidad.db"));
        ISensorRepository sensorRepo = new SqliteSensorRepository(db);
        IMedicionRepository medRepo = new SqliteMedicionRepository(db);
        IAlarmaRepository alarmRepo = new SqliteAlarmaRepository(db);

        RegistroSensoresService sensores = new RegistroSensoresService(sensorRepo);
        ConfiguracionAlarmasService configAlarmas = new ConfiguracionAlarmasService(alarmRepo);
        RegistroAlarmasService regAlarmas = new RegistroAlarmasService(alarmRepo);

        Invernadero inv = sensores.registrarInvernadero("Invernadero Prueba", "Zona Norte");
        sensores.registrarSensor(new Sensor("S-01", inv.getId(), "AgroSense", "M1", "ACTIVO", "0x01"));
        assertTrue(sensores.buscarSensor("S-01").isPresent());
        assertTrue(sensores.cambiarEstado("S-01", "INACTIVO"));
        assertFalse(sensores.buscarSensor("S-01").get().estaActivo());

        ReglaAlarma regla = configAlarmas.crearRegla(new ReglaAlarma(
                null, "S-01", "TEMPERATURA_MAX", 32.0, true, "test@inv.mx", "tok-1"));
        assertNotNull(regla.getId());

        medRepo.guardar(new Medicion("S-01", Instant.now().toString(), 36.0, 60.0, "AgroSense"));
        assertEquals(1, medRepo.listarRecientes(10).size());

        AtomicInteger eventosPublicados = new AtomicInteger(0);
        MotorReglasSuscriptor motor = new MotorReglasSuscriptor(
                alarmRepo, sensorRepo, (topico, origen, payload) -> eventosPublicados.incrementAndGet());
        motor.evaluarMedicion(new Medicion("S-01", Instant.now().toString(), 36.0, 60.0, "AgroSense"));

        assertEquals(1, eventosPublicados.get());
        var alarmas = regAlarmas.listarRecientes(10);
        assertEquals(1, alarmas.size());
        assertTrue(regAlarmas.cerrarAlarma(alarmas.get(0).getId()));
        assertEquals("CERRADA", regAlarmas.listarRecientes(10).get(0).getEstado());
        assertTrue(configAlarmas.eliminarRegla(regla.getId()));
    }
}

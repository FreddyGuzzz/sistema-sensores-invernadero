package mx.itson.invernaderos.plataforma.persistencia;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Capa de Acceso a Datos (bajo nivel): gestiona la conexión JDBC y esquema SQLite.
 */
public class DatabaseManager {
    private final String jdbcUrl;

    public DatabaseManager(Path dbFile) {
        try {
            if (dbFile.getParent() != null) {
                Files.createDirectories(dbFile.getParent());
            }
        } catch (Exception e) {
            throw new RuntimeException("No se pudo crear directorio para SQLite", e);
        }
        this.jdbcUrl = "jdbc:sqlite:" + dbFile.toAbsolutePath();
        inicializarEsquema();
    }

    public Connection getConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(jdbcUrl);
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA busy_timeout = 5000;");
            st.execute("PRAGMA journal_mode = WAL;");
        }
        return conn;
    }

    private void inicializarEsquema() {
        try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS invernaderos (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        nombre TEXT NOT NULL UNIQUE,
                        ubicacion TEXT
                    );
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS sensores (
                        identificador TEXT PRIMARY KEY,
                        invernadero_id INTEGER NOT NULL,
                        marca TEXT NOT NULL,
                        modelo TEXT NOT NULL,
                        estado TEXT NOT NULL,
                        informacion_interpretacion TEXT NOT NULL,
                        FOREIGN KEY (invernadero_id) REFERENCES invernaderos(id)
                    );
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS mediciones (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        sensor_id TEXT NOT NULL,
                        fecha_hora TEXT NOT NULL,
                        temperatura REAL NOT NULL,
                        humedad REAL NOT NULL,
                        fabricante_origen TEXT NOT NULL
                    );
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS reglas_alarma (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        sensor_id TEXT NOT NULL,
                        tipo TEXT NOT NULL,
                        valor_umbral REAL NOT NULL,
                        activa INTEGER NOT NULL DEFAULT 1,
                        correo_destino TEXT NOT NULL,
                        dispositivo_movil TEXT NOT NULL
                    );
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS alarmas (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        sensor_id TEXT NOT NULL,
                        regla_id INTEGER NOT NULL,
                        tipo_regla TEXT NOT NULL,
                        fecha_hora TEXT NOT NULL,
                        valor_provoco REAL NOT NULL,
                        valor_umbral REAL NOT NULL,
                        estado TEXT NOT NULL
                    );
                    """);
        } catch (SQLException e) {
            throw new RuntimeException("Error inicializando esquema SQLite", e);
        }
    }
}

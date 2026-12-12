package mx.itson.invernaderos.plataforma.persistencia;

import mx.itson.invernaderos.common.domain.Medicion;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class SqliteMedicionRepository implements IMedicionRepository {
    private final DatabaseManager db;

    public SqliteMedicionRepository(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public synchronized Medicion guardar(Medicion m) {
        String sql = "INSERT INTO mediciones(sensor_id, fecha_hora, temperatura, humedad, fabricante_origen) VALUES(?, ?, ?, ?, ?)";
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, m.getSensorId());
            ps.setString(2, m.getFechaHora());
            ps.setDouble(3, m.getTemperatura());
            ps.setDouble(4, m.getHumedad());
            ps.setString(5, m.getFabricanteOrigen());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    m.setId(rs.getLong(1));
                }
            }
            return m;
        } catch (SQLException e) {
            throw new RuntimeException("Error guardando medición", e);
        }
    }

    @Override
    public List<Medicion> listarRecientes(int limite) {
        List<Medicion> lista = new ArrayList<>();
        String sql = "SELECT * FROM mediciones ORDER BY id DESC LIMIT ?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limite);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(mapMedicion(rs));
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error listando mediciones recientes", e);
        }
    }

    @Override
    public List<Medicion> buscarPorSensorYRango(String sensorId, String desdeIso, String hastaIso) {
        List<Medicion> lista = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT * FROM mediciones WHERE sensor_id = ?");
        if (desdeIso != null && !desdeIso.isBlank()) sql.append(" AND fecha_hora >= ?");
        if (hastaIso != null && !hastaIso.isBlank()) sql.append(" AND fecha_hora <= ?");
        sql.append(" ORDER BY fecha_hora ASC");

        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql.toString())) {
            int idx = 1;
            ps.setString(idx++, sensorId);
            if (desdeIso != null && !desdeIso.isBlank()) ps.setString(idx++, desdeIso);
            if (hastaIso != null && !hastaIso.isBlank()) ps.setString(idx, hastaIso);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(mapMedicion(rs));
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error consultando mediciones por sensor", e);
        }
    }

    @Override
    public List<Medicion> buscarPorInvernaderoYRango(Long invernaderoId, String desdeIso, String hastaIso) {
        List<Medicion> lista = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT m.* FROM mediciones m
                INNER JOIN sensores s ON m.sensor_id = s.identificador
                WHERE s.invernadero_id = ?
                """);
        if (desdeIso != null && !desdeIso.isBlank()) sql.append(" AND m.fecha_hora >= ?");
        if (hastaIso != null && !hastaIso.isBlank()) sql.append(" AND m.fecha_hora <= ?");
        sql.append(" ORDER BY m.fecha_hora ASC");

        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql.toString())) {
            int idx = 1;
            ps.setLong(idx++, invernaderoId);
            if (desdeIso != null && !desdeIso.isBlank()) ps.setString(idx++, desdeIso);
            if (hastaIso != null && !hastaIso.isBlank()) ps.setString(idx, hastaIso);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(mapMedicion(rs));
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error consultando mediciones por invernadero", e);
        }
    }

    @Override
    public List<Medicion> buscarTodasEnRango(String desdeIso, String hastaIso) {
        List<Medicion> lista = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT * FROM mediciones WHERE 1=1");
        if (desdeIso != null && !desdeIso.isBlank()) sql.append(" AND fecha_hora >= ?");
        if (hastaIso != null && !hastaIso.isBlank()) sql.append(" AND fecha_hora <= ?");
        sql.append(" ORDER BY fecha_hora ASC");

        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql.toString())) {
            int idx = 1;
            if (desdeIso != null && !desdeIso.isBlank()) ps.setString(idx++, desdeIso);
            if (hastaIso != null && !hastaIso.isBlank()) ps.setString(idx, hastaIso);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(mapMedicion(rs));
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error consultando mediciones en rango", e);
        }
    }

    private Medicion mapMedicion(ResultSet rs) throws SQLException {
        Medicion m = new Medicion(
                rs.getString("sensor_id"),
                rs.getString("fecha_hora"),
                rs.getDouble("temperatura"),
                rs.getDouble("humedad"),
                rs.getString("fabricante_origen")
        );
        m.setId(rs.getLong("id"));
        return m;
    }
}

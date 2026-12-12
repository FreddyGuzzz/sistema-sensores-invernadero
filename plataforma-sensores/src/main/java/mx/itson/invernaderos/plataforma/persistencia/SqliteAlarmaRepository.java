package mx.itson.invernaderos.plataforma.persistencia;

import mx.itson.invernaderos.common.domain.Alarma;
import mx.itson.invernaderos.common.domain.ReglaAlarma;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class SqliteAlarmaRepository implements IAlarmaRepository {
    private final DatabaseManager db;

    public SqliteAlarmaRepository(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public ReglaAlarma guardarRegla(ReglaAlarma r) {
        String sql = """
                INSERT INTO reglas_alarma(sensor_id, tipo, valor_umbral, activa, correo_destino, dispositivo_movil)
                VALUES(?, ?, ?, ?, ?, ?)
                """;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, r.getSensorId());
            ps.setString(2, r.getTipo());
            ps.setDouble(3, r.getValorUmbral());
            ps.setInt(4, r.isActiva() ? 1 : 0);
            ps.setString(5, r.getCorreoDestino());
            ps.setString(6, r.getDispositivoMovil());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) r.setId(rs.getLong(1));
            }
            return r;
        } catch (SQLException e) {
            throw new RuntimeException("Error guardando regla de alarma", e);
        }
    }

    @Override
    public List<ReglaAlarma> listarReglas() {
        List<ReglaAlarma> lista = new ArrayList<>();
        try (Connection c = db.getConnection();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM reglas_alarma ORDER BY id")) {
            while (rs.next()) lista.add(mapRegla(rs));
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error listando reglas de alarma", e);
        }
    }

    @Override
    public List<ReglaAlarma> buscarReglasActivasPorSensor(String sensorId) {
        List<ReglaAlarma> lista = new ArrayList<>();
        String sql = "SELECT * FROM reglas_alarma WHERE sensor_id = ? AND activa = 1";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, sensorId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(mapRegla(rs));
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error buscando reglas activas", e);
        }
    }

    @Override
    public synchronized Alarma guardarAlarma(Alarma a) {
        String sql = """
                INSERT INTO alarmas(sensor_id, regla_id, tipo_regla, fecha_hora, valor_provoco, valor_umbral, estado)
                VALUES(?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, a.getSensorId());
            ps.setLong(2, a.getReglaId());
            ps.setString(3, a.getTipoRegla());
            ps.setString(4, a.getFechaHora());
            ps.setDouble(5, a.getValorQueProvocoAlarma());
            ps.setDouble(6, a.getValorUmbral());
            ps.setString(7, a.getEstado());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) a.setId(rs.getLong(1));
            }
            return a;
        } catch (SQLException e) {
            throw new RuntimeException("Error guardando alarma", e);
        }
    }

    @Override
    public List<Alarma> listarAlarmasRecientes(int limite) {
        List<Alarma> lista = new ArrayList<>();
        String sql = "SELECT * FROM alarmas ORDER BY id DESC LIMIT ?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limite);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Alarma a = new Alarma(
                            rs.getString("sensor_id"),
                            rs.getLong("regla_id"),
                            rs.getString("tipo_regla"),
                            rs.getString("fecha_hora"),
                            rs.getDouble("valor_provoco"),
                            rs.getDouble("valor_umbral"),
                            rs.getString("estado")
                    );
                    a.setId(rs.getLong("id"));
                    lista.add(a);
                }
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error listando alarmas", e);
        }
    }

    @Override
    public boolean eliminarRegla(Long reglaId) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM reglas_alarma WHERE id = ?")) {
            ps.setLong(1, reglaId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Error eliminando regla de alarma", e);
        }
    }

    @Override
    public boolean cerrarAlarma(Long alarmaId) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("UPDATE alarmas SET estado = 'CERRADA' WHERE id = ?")) {
            ps.setLong(1, alarmaId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Error cerrando alarma", e);
        }
    }

    private ReglaAlarma mapRegla(ResultSet rs) throws SQLException {
        return new ReglaAlarma(
                rs.getLong("id"),
                rs.getString("sensor_id"),
                rs.getString("tipo"),
                rs.getDouble("valor_umbral"),
                rs.getInt("activa") == 1,
                rs.getString("correo_destino"),
                rs.getString("dispositivo_movil")
        );
    }
}

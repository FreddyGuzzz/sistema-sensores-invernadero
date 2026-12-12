package mx.itson.invernaderos.plataforma.persistencia;

import mx.itson.invernaderos.common.domain.Invernadero;
import mx.itson.invernaderos.common.domain.Sensor;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class SqliteSensorRepository implements ISensorRepository {
    private final DatabaseManager db;

    public SqliteSensorRepository(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public Invernadero guardarInvernadero(Invernadero inv) {
        String sql = "INSERT OR IGNORE INTO invernaderos(nombre, ubicacion) VALUES(?, ?)";
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, inv.getNombre());
            ps.setString(2, inv.getUbicacion());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    inv.setId(rs.getLong(1));
                }
            }
            if (inv.getId() == null) {
                try (PreparedStatement sel = c.prepareStatement("SELECT id FROM invernaderos WHERE nombre = ?")) {
                    sel.setString(1, inv.getNombre());
                    try (ResultSet rs = sel.executeQuery()) {
                        if (rs.next()) inv.setId(rs.getLong("id"));
                    }
                }
            }
            return inv;
        } catch (SQLException e) {
            throw new RuntimeException("Error guardando invernadero", e);
        }
    }

    @Override
    public List<Invernadero> listarInvernaderos() {
        List<Invernadero> lista = new ArrayList<>();
        try (Connection c = db.getConnection();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, nombre, ubicacion FROM invernaderos ORDER BY id")) {
            while (rs.next()) {
                Invernadero inv = new Invernadero(rs.getLong("id"), rs.getString("nombre"), rs.getString("ubicacion"));
                inv.setSensores(listarPorInvernadero(inv.getId()));
                lista.add(inv);
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error listando invernaderos", e);
        }
    }

    @Override
    public Optional<Invernadero> buscarInvernaderoPorId(Long id) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT id, nombre, ubicacion FROM invernaderos WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new Invernadero(rs.getLong("id"), rs.getString("nombre"), rs.getString("ubicacion")));
                }
            }
            return Optional.empty();
        } catch (SQLException e) {
            throw new RuntimeException("Error buscando invernadero", e);
        }
    }

    @Override
    public void guardarSensor(Sensor sensor) {
        String sql = """
                INSERT OR REPLACE INTO sensores
                (identificador, invernadero_id, marca, modelo, estado, informacion_interpretacion)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, sensor.getIdentificador());
            ps.setLong(2, sensor.getInvernaderoId());
            ps.setString(3, sensor.getMarca());
            ps.setString(4, sensor.getModelo());
            ps.setString(5, sensor.getEstado() != null ? sensor.getEstado() : "ACTIVO");
            ps.setString(6, sensor.getInformacionInterpretacion());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error guardando sensor", e);
        }
    }

    @Override
    public Optional<Sensor> buscarPorId(String identificador) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM sensores WHERE identificador = ?")) {
            ps.setString(1, identificador);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapSensor(rs));
                }
            }
            return Optional.empty();
        } catch (SQLException e) {
            throw new RuntimeException("Error buscando sensor", e);
        }
    }

    @Override
    public List<Sensor> listarTodos() {
        List<Sensor> lista = new ArrayList<>();
        try (Connection c = db.getConnection();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM sensores ORDER BY identificador")) {
            while (rs.next()) {
                lista.add(mapSensor(rs));
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error listando sensores", e);
        }
    }

    @Override
    public List<Sensor> listarPorInvernadero(Long invernaderoId) {
        List<Sensor> lista = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM sensores WHERE invernadero_id = ? ORDER BY identificador")) {
            ps.setLong(1, invernaderoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(mapSensor(rs));
                }
            }
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error listando sensores por invernadero", e);
        }
    }

    @Override
    public boolean actualizarEstado(String identificador, String nuevoEstado) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("UPDATE sensores SET estado = ? WHERE identificador = ?")) {
            ps.setString(1, nuevoEstado);
            ps.setString(2, identificador);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Error actualizando estado de sensor", e);
        }
    }

    private Sensor mapSensor(ResultSet rs) throws SQLException {
        return new Sensor(
                rs.getString("identificador"),
                rs.getLong("invernadero_id"),
                rs.getString("marca"),
                rs.getString("modelo"),
                rs.getString("estado"),
                rs.getString("informacion_interpretacion")
        );
    }
}

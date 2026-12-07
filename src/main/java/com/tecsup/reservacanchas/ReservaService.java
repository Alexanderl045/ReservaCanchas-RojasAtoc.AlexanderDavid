package com.tecsup.reservacanchas;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.*;

// Reglas de negocio del caso (Practica 4)
public class ReservaService {

    static final List<String> MEDIOS = List.of("EFECTIVO", "YAPE", "PLIN", "TARJETA", "TRANSFERENCIA");

    static String req(Map<String, String> p, String k) {
        String v = p.get(k);
        if (v == null || v.isBlank()) throw new IllegalArgumentException("Falta el dato: " + k);
        return v.trim();
    }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    // POST /api/login
    public static String login(Map<String, String> p) throws SQLException {
        try (Connection cn = Conexion.getConexion();
             PreparedStatement ps = cn.prepareStatement(
                     "SELECT id_usuario, nombre FROM usuario WHERE usuario = ? AND clave = ?")) {
            ps.setString(1, req(p, "usuario"));
            ps.setString(2, req(p, "clave"));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalArgumentException("Usuario o clave incorrectos");
                return "{\"id\":" + rs.getInt(1) + ",\"nombre\":\"" + esc(rs.getString(2)) + "\"}";
            }
        }
    }

    // GET /api/deportes -> deportes con sus canchas disponibles
    public static String deportes(Map<String, String> p) throws SQLException {
        StringBuilder j = new StringBuilder("[");
        try (Connection cn = Conexion.getConexion();
             Statement st = cn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT id_deporte, nombre, tarifa_hora, min_participantes, max_participantes "
                     + "FROM deporte ORDER BY id_deporte")) {
            while (rs.next()) {
                if (j.length() > 1) j.append(",");
                j.append("{\"id\":").append(rs.getInt(1))
                 .append(",\"nombre\":\"").append(esc(rs.getString(2)))
                 .append("\",\"tarifa\":").append(rs.getBigDecimal(3))
                 .append(",\"min\":").append(rs.getInt(4))
                 .append(",\"max\":").append(rs.getInt(5))
                 .append(",\"canchas\":").append(canchas(cn, rs.getInt(1))).append("}");
            }
        }
        return j.append("]").toString();
    }

    static String canchas(Connection cn, int idDeporte) throws SQLException {
        StringBuilder j = new StringBuilder("[");
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT id_cancha, nombre FROM cancha WHERE id_deporte = ? AND disponible = TRUE ORDER BY id_cancha")) {
            ps.setInt(1, idDeporte);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (j.length() > 1) j.append(",");
                    j.append("{\"id\":").append(rs.getInt(1))
                     .append(",\"nombre\":\"").append(esc(rs.getString(2))).append("\"}");
                }
            }
        }
        return j.append("]").toString();
    }

    // POST /api/reservar
    public static String reservar(Map<String, String> p) throws SQLException {
        int idUsuario = Integer.parseInt(req(p, "idUsuario"));
        int idCancha = Integer.parseInt(req(p, "idCancha"));
        LocalDate fecha;
        LocalTime ini, fin;
        try {
            fecha = LocalDate.parse(req(p, "fecha"));
            ini = LocalTime.parse(req(p, "inicio"));
            fin = LocalTime.parse(req(p, "fin"));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Fecha u hora invalida");
        }
        if (fecha.isBefore(LocalDate.now())) throw new IllegalArgumentException("La fecha no puede ser pasada");
        if (!fin.isAfter(ini)) throw new IllegalArgumentException("La hora de fin debe ser mayor a la de inicio");

        // Nombres de los companeros (sin repetir); aun no se toca la base de datos
        List<String> nombres = new ArrayList<>();
        Set<String> claves = new HashSet<>();
        for (String t : p.getOrDefault("participantes", "").split(",")) {
            t = t.trim().replaceAll("\\s+", " ");
            if (t.isEmpty()) continue;
            if (!claves.add(clave(t))) throw new IllegalArgumentException("'" + t + "' esta repetido");
            nombres.add(t);
        }

        try (Connection cn = Conexion.getConexion()) {
            // 1. La cancha existe, esta disponible; se toman tarifa y limites del deporte
            BigDecimal tarifa;
            int min, max;
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT d.tarifa_hora, d.min_participantes, d.max_participantes "
                    + "FROM cancha c JOIN deporte d ON d.id_deporte = c.id_deporte "
                    + "WHERE c.id_cancha = ? AND c.disponible = TRUE")) {
                ps.setInt(1, idCancha);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("La cancha no esta disponible");
                    tarifa = rs.getBigDecimal(1);
                    min = rs.getInt(2);
                    max = rs.getInt(3);
                }
            }

            // 2. El horario no se cruza con otra reserva
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT COUNT(*) FROM reserva "
                    + "WHERE id_cancha = ? AND fecha = ? AND hora_inicio < ? AND hora_fin > ?")) {
                ps.setInt(1, idCancha);
                ps.setObject(2, fecha);
                ps.setObject(3, fin);
                ps.setObject(4, ini);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    if (rs.getInt(1) > 0) throw new IllegalArgumentException("Ese horario ya esta reservado");
                }
            }

            // 3. Cantidad de participantes (el organizador cuenta como uno)
            int n = 1 + nombres.size();
            if (n < min || n > max)
                throw new IllegalArgumentException("Se necesitan entre " + min + " y " + max
                        + " participantes (incluido el organizador)");

            // 4. Monto total y cuota
            BigDecimal monto = tarifa.multiply(BigDecimal.valueOf(Duration.between(ini, fin).toMinutes()))
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
            BigDecimal cuota = monto.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
            BigDecimal cuotaOrg = monto.subtract(cuota.multiply(BigDecimal.valueOf(n - 1)));

            // 5. Se guarda todo junto (companeros nuevos, reserva y cuotas) o no se guarda nada
            cn.setAutoCommit(false);
            try {
                List<Integer> ids = new ArrayList<>();
                Set<Integer> usados = new HashSet<>();
                ids.add(idUsuario);
                usados.add(idUsuario);
                for (String nombre : nombres) {
                    int id = obtenerOCrearUsuario(cn, nombre);
                    if (!usados.add(id)) throw new IllegalArgumentException("'" + nombre + "' esta repetido");
                    ids.add(id);
                }

                int idReserva;
                try (PreparedStatement ps = cn.prepareStatement(
                        "INSERT INTO reserva (id_organizador, id_cancha, fecha, hora_inicio, hora_fin, monto_total) "
                        + "VALUES (?, ?, ?, ?, ?, ?) RETURNING id_reserva")) {
                    ps.setInt(1, idUsuario);
                    ps.setInt(2, idCancha);
                    ps.setObject(3, fecha);
                    ps.setObject(4, ini);
                    ps.setObject(5, fin);
                    ps.setBigDecimal(6, monto);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        idReserva = rs.getInt(1);
                    }
                }
                for (int i = 0; i < n; i++) {
                    int idPart;
                    try (PreparedStatement ps = cn.prepareStatement(
                            "INSERT INTO participante (id_reserva, id_usuario) VALUES (?, ?) RETURNING id_participante")) {
                        ps.setInt(1, idReserva);
                        ps.setInt(2, ids.get(i));
                        try (ResultSet rs = ps.executeQuery()) {
                            rs.next();
                            idPart = rs.getInt(1);
                        }
                    }
                    try (PreparedStatement ps = cn.prepareStatement(
                            "INSERT INTO cuota (id_participante, monto) VALUES (?, ?)")) {
                        ps.setInt(1, idPart);
                        ps.setBigDecimal(2, i == 0 ? cuotaOrg : cuota);
                        ps.executeUpdate();
                    }
                }
                cn.commit();
                return "{\"idReserva\":" + idReserva + ",\"monto\":" + monto
                        + ",\"cuota\":" + cuota + ",\"participantes\":" + n + "}";
            } catch (SQLException | RuntimeException e) {
                cn.rollback();
                throw e;
            }
        }
    }

    // Convierte "Julian Perez" en "julian.perez" (sin tildes ni simbolos)
    static String clave(String texto) {
        String s = java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase().replaceAll("[^a-z0-9]+", ".");
        return s.replaceAll("^\\.+|\\.+$", "");
    }

    // "julian perez" -> "Julian Perez"
    static String aNombre(String texto) {
        StringBuilder sb = new StringBuilder();
        for (String w : texto.split(" ")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase());
        }
        return sb.toString();
    }

    // Si el companero ya existe lo usa; si no, lo registra (clave 1234 para que pueda pagar su cuota)
    static int obtenerOCrearUsuario(Connection cn, String texto) throws SQLException {
        String usuario = clave(texto);
        if (usuario.isEmpty()) throw new IllegalArgumentException("Nombre no valido: " + texto);
        Integer id = buscarUsuario(cn, usuario, texto);
        if (id != null) return id;
        try (PreparedStatement ps = cn.prepareStatement(
                "INSERT INTO usuario (nombre, usuario, clave) VALUES (?, ?, '1234') RETURNING id_usuario")) {
            ps.setString(1, aNombre(texto));
            ps.setString(2, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    static Integer buscarUsuario(Connection cn, String usuario, String nombre) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT id_usuario FROM usuario WHERE usuario = ? OR LOWER(nombre) = LOWER(?) LIMIT 1")) {
            ps.setString(1, usuario);
            ps.setString(2, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        }
    }

    // ---------- GET /api/mis-reservas ----------
    public static String misReservas(Map<String, String> p) throws SQLException {
        int idUsuario = Integer.parseInt(req(p, "idUsuario"));
        StringBuilder j = new StringBuilder("[");
        try (Connection cn = Conexion.getConexion();
             PreparedStatement ps = cn.prepareStatement(
                     "SELECT r.id_reserva, ca.nombre, r.fecha, r.hora_inicio, r.hora_fin, r.monto_total, r.estado, "
                     + "(SELECT COUNT(*) FROM cuota c JOIN participante pa ON pa.id_participante = c.id_participante "
                     + " WHERE pa.id_reserva = r.id_reserva AND c.estado = 'PAGADA'), "
                     + "(SELECT COUNT(*) FROM participante pa WHERE pa.id_reserva = r.id_reserva) "
                     + "FROM reserva r JOIN cancha ca ON ca.id_cancha = r.id_cancha "
                     + "WHERE r.id_organizador = ? ORDER BY r.fecha DESC, r.hora_inicio")) {
            ps.setInt(1, idUsuario);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (j.length() > 1) j.append(",");
                    j.append("{\"id\":").append(rs.getInt(1))
                     .append(",\"cancha\":\"").append(esc(rs.getString(2)))
                     .append("\",\"fecha\":\"").append(rs.getObject(3, LocalDate.class))
                     .append("\",\"inicio\":\"").append(rs.getObject(4, LocalTime.class))
                     .append("\",\"fin\":\"").append(rs.getObject(5, LocalTime.class))
                     .append("\",\"monto\":").append(rs.getBigDecimal(6))
                     .append(",\"estado\":\"").append(rs.getString(7))
                     .append("\",\"pagadas\":").append(rs.getInt(8))
                     .append(",\"total\":").append(rs.getInt(9)).append("}");
                }
            }
        }
        return j.append("]").toString();
    }

    // ---------- GET /api/cuotas (las que este usuario puede pagar) ----------
    public static String cuotas(Map<String, String> p) throws SQLException {
        int idUsuario = Integer.parseInt(req(p, "idUsuario"));
        StringBuilder j = new StringBuilder("[");
        try (Connection cn = Conexion.getConexion();
             PreparedStatement ps = cn.prepareStatement(
                     "SELECT c.id_cuota, u.nombre, r.id_reserva, ca.nombre, r.fecha, c.monto "
                     + "FROM cuota c "
                     + "JOIN participante pa ON pa.id_participante = c.id_participante "
                     + "JOIN usuario u ON u.id_usuario = pa.id_usuario "
                     + "JOIN reserva r ON r.id_reserva = pa.id_reserva "
                     + "JOIN cancha ca ON ca.id_cancha = r.id_cancha "
                     + "WHERE c.estado = 'PENDIENTE' AND (pa.id_usuario = ? OR r.id_organizador = ?) "
                     + "ORDER BY r.fecha, r.id_reserva, c.id_cuota")) {
            ps.setInt(1, idUsuario);
            ps.setInt(2, idUsuario);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (j.length() > 1) j.append(",");
                    j.append("{\"id\":").append(rs.getInt(1))
                     .append(",\"nombre\":\"").append(esc(rs.getString(2)))
                     .append("\",\"reserva\":").append(rs.getInt(3))
                     .append(",\"cancha\":\"").append(esc(rs.getString(4)))
                     .append("\",\"fecha\":\"").append(rs.getObject(5, LocalDate.class))
                     .append("\",\"monto\":").append(rs.getBigDecimal(6)).append("}");
                }
            }
        }
        return j.append("]").toString();
    }

    // ---------- POST /api/pagar ----------
    public static String pagar(Map<String, String> p) throws SQLException {
        int idUsuario = Integer.parseInt(req(p, "idUsuario"));
        int idCuota = Integer.parseInt(req(p, "idCuota"));
        String medio = req(p, "medio").toUpperCase();
        String operacion = req(p, "operacion");
        if (!MEDIOS.contains(medio)) throw new IllegalArgumentException("Medio de pago no valido");

        try (Connection cn = Conexion.getConexion()) {
            cn.setAutoCommit(false);
            try {
                int idReserva;
                // Paga el propio participante o el organizador de la reserva
                try (PreparedStatement ps = cn.prepareStatement(
                        "UPDATE cuota c SET estado = 'PAGADA', fecha_pago = CURRENT_DATE, "
                        + "medio_pago = ?, numero_operacion = ? "
                        + "FROM participante pa JOIN reserva r ON r.id_reserva = pa.id_reserva "
                        + "WHERE c.id_participante = pa.id_participante "
                        + "AND c.id_cuota = ? AND c.estado = 'PENDIENTE' "
                        + "AND (pa.id_usuario = ? OR r.id_organizador = ?) "
                        + "RETURNING pa.id_reserva")) {
                    ps.setString(1, medio);
                    ps.setString(2, operacion);
                    ps.setInt(3, idCuota);
                    ps.setInt(4, idUsuario);
                    ps.setInt(5, idUsuario);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Cuota no valida o ya pagada");
                        idReserva = rs.getInt(1);
                    }
                }
                boolean confirmada;
                try (PreparedStatement ps = cn.prepareStatement(
                        "SELECT COUNT(*) FROM cuota c "
                        + "JOIN participante pa ON pa.id_participante = c.id_participante "
                        + "WHERE pa.id_reserva = ? AND c.estado = 'PENDIENTE'")) {
                    ps.setInt(1, idReserva);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        confirmada = rs.getInt(1) == 0;
                    }
                }
                if (confirmada) {
                    try (PreparedStatement ps = cn.prepareStatement(
                            "UPDATE reserva SET estado = 'CONFIRMADA' WHERE id_reserva = ?")) {
                        ps.setInt(1, idReserva);
                        ps.executeUpdate();
                    }
                }
                cn.commit();
                return "{\"ok\":true,\"idReserva\":" + idReserva + ",\"confirmada\":" + confirmada + "}";
            } catch (SQLException | RuntimeException e) {
                cn.rollback();
                throw e;
            }
        }
    }

    // ---------- GET /api/estado (solo el organizador) ----------
    public static String estado(Map<String, String> p) throws SQLException {
        int idUsuario = Integer.parseInt(req(p, "idUsuario"));
        int idReserva = Integer.parseInt(req(p, "idReserva"));
        try (Connection cn = Conexion.getConexion()) {
            String cab;
            BigDecimal total;
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT ca.nombre, r.fecha, r.hora_inicio, r.hora_fin, r.monto_total, r.estado "
                    + "FROM reserva r JOIN cancha ca ON ca.id_cancha = r.id_cancha "
                    + "WHERE r.id_reserva = ? AND r.id_organizador = ?")) {
                ps.setInt(1, idReserva);
                ps.setInt(2, idUsuario);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("Reserva no encontrada");
                    total = rs.getBigDecimal(5);
                    cab = "{\"id\":" + idReserva
                            + ",\"cancha\":\"" + esc(rs.getString(1))
                            + "\",\"fecha\":\"" + rs.getObject(2, LocalDate.class)
                            + "\",\"inicio\":\"" + rs.getObject(3, LocalTime.class)
                            + "\",\"fin\":\"" + rs.getObject(4, LocalTime.class)
                            + "\",\"total\":" + total
                            + ",\"estado\":\"" + rs.getString(6) + "\"";
                }
            }
            BigDecimal recaudado = BigDecimal.ZERO;
            int pagaron = 0, faltan = 0;
            StringBuilder filas = new StringBuilder();
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT u.nombre, c.monto, c.estado, c.medio_pago, c.numero_operacion, c.fecha_pago "
                    + "FROM cuota c "
                    + "JOIN participante pa ON pa.id_participante = c.id_participante "
                    + "JOIN usuario u ON u.id_usuario = pa.id_usuario "
                    + "WHERE pa.id_reserva = ? ORDER BY c.id_cuota")) {
                ps.setInt(1, idReserva);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        boolean pagada = "PAGADA".equals(rs.getString(3));
                        if (pagada) { recaudado = recaudado.add(rs.getBigDecimal(2)); pagaron++; }
                        else faltan++;
                        if (filas.length() > 0) filas.append(",");
                        filas.append("{\"nombre\":\"").append(esc(rs.getString(1)))
                             .append("\",\"monto\":").append(rs.getBigDecimal(2))
                             .append(",\"estado\":\"").append(rs.getString(3))
                             .append("\",\"medio\":\"").append(esc(rs.getString(4)))
                             .append("\",\"operacion\":\"").append(esc(rs.getString(5)))
                             .append("\",\"fechaPago\":\"").append(esc(pagada ? rs.getObject(6, LocalDate.class).toString() : ""))
                             .append("\"}");
                    }
                }
            }
            return cab + ",\"pagaron\":" + pagaron + ",\"faltan\":" + faltan
                    + ",\"recaudado\":" + recaudado + ",\"falta\":" + total.subtract(recaudado)
                    + ",\"cuotas\":[" + filas + "]}";
        }
    }
}
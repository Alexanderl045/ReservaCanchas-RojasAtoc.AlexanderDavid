package com.tecsup.reservacanchas;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

public class ReservaCanchas {

    static Scanner sc = new Scanner(System.in);
    static int idOrganizador;

    public static void main(String[] args) {
        try (Connection cn = Conexion.getConexion()) {
            if (!login(cn)) {
                System.out.println("Usuario o clave incorrectos");
                return;
            }
            int op = -1;
            do {
                try {
                    System.out.println("\n===== MENU =====");
                    System.out.println("1. Crear reserva");
                    System.out.println("2. Pagar cuota");
                    System.out.println("3. Ver estado de pagos");
                    System.out.println("0. Salir");
                    System.out.print("Opcion: ");
                    op = Integer.parseInt(sc.nextLine());
                    switch (op) {
                        case 1 -> crearReserva(cn);
                        case 2 -> pagarCuota(cn);
                        case 3 -> verEstadoPagos(cn);
                        case 0 -> System.out.println("Hasta luego");
                        default -> System.out.println("Opcion no valida");
                    }
                } catch (Exception e) {
                    System.out.println("Error: " + e.getMessage());
                    op = -1;
                }
            } while (op != 0);
        } catch (Exception e) {
            System.out.println("Error de conexion: " + e.getMessage());
        }
    }

    // ---------- LOGIN ----------
    static boolean login(Connection cn) throws SQLException {
        System.out.print("Usuario: ");
        String usuario = sc.nextLine();
        System.out.print("Clave: ");
        String clave = sc.nextLine();

        String sql = "SELECT id_usuario, nombre FROM usuario WHERE usuario = ? AND clave = ?";
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            ps.setString(1, usuario);
            ps.setString(2, clave);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    idOrganizador = rs.getInt(1);
                    System.out.println("Bienvenido, " + rs.getString(2));
                    return true;
                }
            }
        }
        return false;
    }

    // ---------- CREAR RESERVA ----------
    static void crearReserva(Connection cn) throws SQLException {
        // 1. Elegir deporte
        System.out.println("\n--- Deportes ---");
        try (Statement st = cn.createStatement();
             ResultSet rs = st.executeQuery(
                 "SELECT id_deporte, nombre, tarifa_hora FROM deporte ORDER BY id_deporte")) {
            while (rs.next()) {
                System.out.println(rs.getInt(1) + ". " + rs.getString(2)
                        + " (S/ " + rs.getBigDecimal(3) + " por hora)");
            }
        }
        System.out.print("Elija deporte: ");
        int idDeporte = Integer.parseInt(sc.nextLine());

        BigDecimal tarifa;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT tarifa_hora FROM deporte WHERE id_deporte = ?")) {
            ps.setInt(1, idDeporte);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    System.out.println("Deporte no valido");
                    return;
                }
                tarifa = rs.getBigDecimal(1);
            }
        }

        // 2. Elegir cancha
        System.out.println("\n--- Canchas disponibles ---");
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT id_cancha, nombre FROM cancha "
                + "WHERE id_deporte = ? AND disponible = TRUE ORDER BY id_cancha")) {
            ps.setInt(1, idDeporte);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    System.out.println(rs.getInt(1) + ". " + rs.getString(2));
                }
            }
        }
        System.out.print("Elija cancha: ");
        int idCancha = Integer.parseInt(sc.nextLine());

        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT 1 FROM cancha WHERE id_cancha = ? AND id_deporte = ? AND disponible = TRUE")) {
            ps.setInt(1, idCancha);
            ps.setInt(2, idDeporte);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    System.out.println("Cancha no valida o no disponible");
                    return;
                }
            }
        }

        // 3. Fecha y horario
        System.out.print("Fecha (aaaa-mm-dd): ");
        LocalDate fecha = LocalDate.parse(sc.nextLine());
        System.out.print("Hora de inicio (hh:mm): ");
        LocalTime inicio = LocalTime.parse(sc.nextLine());
        System.out.print("Hora de fin (hh:mm): ");
        LocalTime fin = LocalTime.parse(sc.nextLine());

        if (!fin.isAfter(inicio)) {
            System.out.println("La hora de fin debe ser mayor a la de inicio");
            return;
        }

        // 4. Verificar que no se cruce con otra reserva
        String sqlCruce = "SELECT COUNT(*) FROM reserva "
                + "WHERE id_cancha = ? AND fecha = ? AND hora_inicio < ? AND hora_fin > ?";
        try (PreparedStatement ps = cn.prepareStatement(sqlCruce)) {
            ps.setInt(1, idCancha);
            ps.setObject(2, fecha);
            ps.setObject(3, fin);
            ps.setObject(4, inicio);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getInt(1) > 0) {
                    System.out.println("Ese horario se cruza con otra reserva");
                    return;
                }
            }
        }

        // 5. Calcular monto total = tarifa x horas
        long minutos = Duration.between(inicio, fin).toMinutes();
        BigDecimal montoTotal = tarifa.multiply(BigDecimal.valueOf(minutos))
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);

        // 6. Guardar la reserva
        String sqlInsert = "INSERT INTO reserva (id_organizador, id_cancha, fecha, hora_inicio, hora_fin, monto_total) "
                + "VALUES (?, ?, ?, ?, ?, ?) RETURNING id_reserva";
        try (PreparedStatement ps = cn.prepareStatement(sqlInsert)) {
            ps.setInt(1, idOrganizador);
            ps.setInt(2, idCancha);
            ps.setObject(3, fecha);
            ps.setObject(4, inicio);
            ps.setObject(5, fin);
            ps.setBigDecimal(6, montoTotal);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                int idReserva = rs.getInt(1);
                System.out.println("\nReserva Nro " + idReserva + " creada.");
                System.out.println("Monto total: S/ " + montoTotal);
                registrarParticipantes(cn, idReserva, idDeporte, montoTotal);
            }
        }
    }

    // ---------- PARTICIPANTES Y CUOTAS ----------
    static void registrarParticipantes(Connection cn, int idReserva, int idDeporte,
                                       BigDecimal montoTotal) throws SQLException {
        int min, max;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT min_participantes, max_participantes FROM deporte WHERE id_deporte = ?")) {
            ps.setInt(1, idDeporte);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                min = rs.getInt(1);
                max = rs.getInt(2);
            }
        }

        // El organizador cuenta como participante
        List<Integer> ids = new ArrayList<>();
        Set<Integer> usuarios = new HashSet<>();
        usuarios.add(idOrganizador);
        ids.add(agregarParticipante(cn, idReserva, idOrganizador));

        System.out.println("\n--- Participantes (minimo " + min + ", maximo " + max + ") ---");
        System.out.println("Ya esta el organizador. Participantes: 1");

        while (ids.size() < max) {
            System.out.print("Usuario del participante (ENTER para terminar): ");
            String u = sc.nextLine().trim();

            if (u.isEmpty()) {
                if (ids.size() >= min) break;
                System.out.println("Faltan participantes, el minimo es " + min);
                continue;
            }
            Integer idUsuario = buscarUsuario(cn, u);
            if (idUsuario == null) {
                System.out.println("Ese usuario no existe");
                continue;
            }
            if (!usuarios.add(idUsuario)) {
                System.out.println("Ese usuario ya esta en la reserva");
                continue;
            }
            ids.add(agregarParticipante(cn, idReserva, idUsuario));
            System.out.println("Participantes: " + ids.size());
        }

        // Cuota = monto total / numero de participantes
        int n = ids.size();
        BigDecimal cuota = montoTotal.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
        // Los centavos de diferencia los absorbe el organizador (posicion 0)
        BigDecimal cuotaOrg = montoTotal.subtract(cuota.multiply(BigDecimal.valueOf(n - 1)));

        try (PreparedStatement ps = cn.prepareStatement(
                "INSERT INTO cuota (id_participante, monto) VALUES (?, ?)")) {
            for (int i = 0; i < n; i++) {
                ps.setInt(1, ids.get(i));
                ps.setBigDecimal(2, i == 0 ? cuotaOrg : cuota);
                ps.executeUpdate();
            }
        }
        System.out.println("\nSe generaron " + n + " cuotas pendientes.");
        System.out.println("Cuota por persona: S/ " + cuota);
    }

    static Integer buscarUsuario(Connection cn, String usuario) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT id_usuario FROM usuario WHERE usuario = ?")) {
            ps.setString(1, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        }
    }

    static int agregarParticipante(Connection cn, int idReserva, int idUsuario) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "INSERT INTO participante (id_reserva, id_usuario) VALUES (?, ?) "
                + "RETURNING id_participante")) {
            ps.setInt(1, idReserva);
            ps.setInt(2, idUsuario);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    // ---------- PAGAR CUOTA ----------
    static void pagarCuota(Connection cn) throws SQLException {
        System.out.print("Nro de reserva: ");
        int idReserva = Integer.parseInt(sc.nextLine());

        // Cuotas pendientes de esa reserva (solo de reservas del organizador)
        String sqlPend = "SELECT c.id_cuota, u.nombre, c.monto "
                + "FROM cuota c "
                + "JOIN participante p ON p.id_participante = c.id_participante "
                + "JOIN usuario u ON u.id_usuario = p.id_usuario "
                + "JOIN reserva r ON r.id_reserva = p.id_reserva "
                + "WHERE r.id_reserva = ? AND r.id_organizador = ? AND c.estado = 'PENDIENTE' "
                + "ORDER BY c.id_cuota";
        boolean hay = false;
        try (PreparedStatement ps = cn.prepareStatement(sqlPend)) {
            ps.setInt(1, idReserva);
            ps.setInt(2, idOrganizador);
            try (ResultSet rs = ps.executeQuery()) {
                System.out.println("\n--- Cuotas pendientes ---");
                while (rs.next()) {
                    hay = true;
                    System.out.println("Cuota " + rs.getInt(1) + " - " + rs.getString(2)
                            + " - S/ " + rs.getBigDecimal(3));
                }
            }
        }
        if (!hay) {
            System.out.println("No hay cuotas pendientes para esa reserva");
            return;
        }

        System.out.print("Nro de cuota a pagar: ");
        int idCuota = Integer.parseInt(sc.nextLine());
        System.out.print("Medio de pago (EFECTIVO, YAPE, PLIN, TARJETA, TRANSFERENCIA): ");
        String medio = sc.nextLine().trim().toUpperCase();
        if (!List.of("EFECTIVO", "YAPE", "PLIN", "TARJETA", "TRANSFERENCIA").contains(medio)) {
            System.out.println("Medio de pago no valido");
            return;
        }
        System.out.print("Numero de operacion: ");
        String nroOp = sc.nextLine().trim();

        String sqlPago = "UPDATE cuota SET estado = 'PAGADA', fecha_pago = CURRENT_DATE, "
                + "medio_pago = ?, numero_operacion = ? "
                + "WHERE id_cuota = ? AND estado = 'PENDIENTE' AND id_participante IN "
                + "(SELECT id_participante FROM participante WHERE id_reserva = ?)";
        try (PreparedStatement ps = cn.prepareStatement(sqlPago)) {
            ps.setString(1, medio);
            ps.setString(2, nroOp);
            ps.setInt(3, idCuota);
            ps.setInt(4, idReserva);
            if (ps.executeUpdate() == 0) {
                System.out.println("Cuota no valida");
                return;
            }
        }
        System.out.println("Pago registrado.");

        // Si ya no quedan cuotas pendientes, la reserva pasa a CONFIRMADA
        String sqlQuedan = "SELECT COUNT(*) FROM cuota c "
                + "JOIN participante p ON p.id_participante = c.id_participante "
                + "WHERE p.id_reserva = ? AND c.estado = 'PENDIENTE'";
        try (PreparedStatement ps = cn.prepareStatement(sqlQuedan)) {
            ps.setInt(1, idReserva);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getInt(1) == 0) {
                    try (PreparedStatement up = cn.prepareStatement(
                            "UPDATE reserva SET estado = 'CONFIRMADA' WHERE id_reserva = ?")) {
                        up.setInt(1, idReserva);
                        up.executeUpdate();
                    }
                    System.out.println("Todas las cuotas estan pagadas: la reserva esta CONFIRMADA");
                }
            }
        }
    }

    // ---------- ESTADO DE PAGOS ----------
    static void verEstadoPagos(Connection cn) throws SQLException {
        System.out.print("Nro de reserva: ");
        int idReserva = Integer.parseInt(sc.nextLine());

        BigDecimal total;
        String estado;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT monto_total, estado FROM reserva WHERE id_reserva = ? AND id_organizador = ?")) {
            ps.setInt(1, idReserva);
            ps.setInt(2, idOrganizador);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    System.out.println("Reserva no encontrada");
                    return;
                }
                total = rs.getBigDecimal(1);
                estado = rs.getString(2);
            }
        }

        String sql = "SELECT u.nombre, c.monto, c.estado, c.medio_pago, c.numero_operacion, c.fecha_pago "
                + "FROM cuota c "
                + "JOIN participante p ON p.id_participante = c.id_participante "
                + "JOIN usuario u ON u.id_usuario = p.id_usuario "
                + "WHERE p.id_reserva = ? ORDER BY c.id_cuota";
        BigDecimal recaudado = BigDecimal.ZERO;
        int pagaron = 0, faltan = 0;
        System.out.println("\n--- Estado de pagos de la reserva " + idReserva + " ---");
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            ps.setInt(1, idReserva);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if ("PAGADA".equals(rs.getString(3))) {
                        recaudado = recaudado.add(rs.getBigDecimal(2));
                        pagaron++;
                        System.out.println("PAGO   " + rs.getString(1) + " - S/ " + rs.getBigDecimal(2)
                                + " - " + rs.getString(4) + " - Op. " + rs.getString(5)
                                + " - " + rs.getDate(6));
                    } else {
                        faltan++;
                        System.out.println("FALTA  " + rs.getString(1) + " - S/ " + rs.getBigDecimal(2));
                    }
                }
            }
        }
        System.out.println("\nPagaron: " + pagaron + " | Faltan: " + faltan);
        System.out.println("Recaudado: S/ " + recaudado);
        System.out.println("Falta recaudar: S/ " + total.subtract(recaudado));
        System.out.println("Estado de la reserva: " + estado);
    }
}
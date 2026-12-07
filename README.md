# Reserva de Canchas con pago de cuotas

Trabajo final del curso **Base de Datos** · Tecsup · Diseño y Desarrollo de Software
**Autor:** Alexander

Aplicación web hecha con **Java 21** y **PostgreSQL**. Un organizador reserva una cancha
(fútbol, básquet o frontón), agrega a sus compañeros, el costo se divide en cuotas iguales
y cada participante paga la suya. Cuando todas las cuotas están pagadas, la reserva queda confirmada.

## Funcionalidades

- Inicio de sesión del organizador.
- Reserva por deporte, cancha, fecha y horario, validando disponibilidad y que no se cruce con otra reserva.
- Los compañeros que aún no existen se registran automáticamente al confirmar la reserva (clave `1234`).
- Cálculo del monto total (tarifa por hora × horas) y de la cuota por participante.
- Registro de pagos con medio de pago, número de operación y fecha.
- Estado de pagos: quién pagó, cuánto se recaudó y cuánto falta.
- Confirmación automática de la reserva cuando se paga la última cuota.
- Listado de reservas del organizador.

## Reglas del negocio

| Deporte | Tarifa por hora | Participantes (mín. – máx.) |
|---------|-----------------|-----------------------------|
| Fútbol  | S/ 80.00        | 10 – 14                     |
| Básquet | S/ 50.00        | 6 – 10                      |
| Frontón | S/ 30.00        | 2 – 4                       |

- Las tarifas y los límites se guardan en la tabla `deporte`, no están fijos en el código.
- El organizador cuenta como participante.
- Cuota = monto total ÷ número de participantes. Si sobran centavos, los absorbe el organizador.
- Ejemplo: fútbol, 2 horas, 10 participantes → monto S/ 160.00, cuota S/ 16.00.
- Una cuota puede pagarla el propio participante o el organizador de la reserva.
- La reserva, los participantes nuevos y las cuotas se guardan en una sola transacción:
  si algo falla, no queda nada a medias.

## Tecnologías

| Capa | Tecnología |
|------|------------|
| Base de datos | PostgreSQL 18 |
| Acceso a datos | JDBC (driver `postgresql 42.7.4`) |
| Backend | Java 21, servidor HTTP incluido en el JDK (`com.sun.net.httpserver`) |
| Frontend | HTML, CSS y JavaScript sin librerías |
| Construcción | Maven |

## Arquitectura

```
Navegador (HTML + CSS + JS)
        │  fetch /api/...
        ▼
ServidorWeb  ──►  ReservaService  ──►  Conexion (JDBC)  ──►  PostgreSQL
 (rutas y JSON)    (reglas del caso)
```

## Modelo de datos

- `deporte` (id_deporte, nombre, tarifa_hora, min_participantes, max_participantes)
- `cancha` (id_cancha, nombre, id_deporte, disponible)
- `usuario` (id_usuario, nombre, usuario, clave)
- `reserva` (id_reserva, id_organizador, id_cancha, fecha, hora_inicio, hora_fin, monto_total, estado)
- `participante` (id_participante, id_reserva, id_usuario)
- `cuota` (id_cuota, id_participante, monto, estado, fecha_pago, medio_pago, numero_operacion)

Estados: la reserva es `PENDIENTE` o `CONFIRMADA`; la cuota es `PENDIENTE` o `PAGADA`.

## Cómo ejecutarlo

**Requisitos:** JDK 21 o superior, PostgreSQL 18 con pgAdmin 4 y NetBeans con Maven.

1. En pgAdmin crea la base de datos `alquiler_canchas`.
2. Abre una Query Tool sobre esa base y ejecuta `database/alquiler_canchas.sql`.
   Atención: el script empieza con `DROP TABLE`, así que borra y recrea las tablas.
3. Revisa el usuario y la clave de PostgreSQL en
   `src/main/java/com/tecsup/reservacanchas/Conexion.java` (por defecto `postgres` / `postgres`).
4. Abre el proyecto en NetBeans y ejecuta la clase `ServidorWeb`.
5. Entra a http://localhost:8081

Si el puerto 8081 está ocupado, cambia la constante `PUERTO` en `ServidorWeb.java`.

## Usuarios de prueba

Clave de todos: `1234`

- Organizador: `alexander`
- Compañeros: `carlos`, `luis`, `marco`, `pedro`, `diego`, `andres`, `jorge`, `raul`, `victor`, `kevin`, `mateo`

## Cómo probarlo

1. Entra con `alexander` / `1234`.
2. **Nueva reserva:** Fútbol, cancha 1, una fecha futura, de 18:00 a 20:00.
   Agrega a `carlos`, `luis`, `marco`, `pedro`, `diego`, `andres`, `jorge`, `raul` y `victor`.
   Debe salir **S/ 160.00** de monto y **S/ 16.00** de cuota.
3. **Pagar cuota:** registra el pago de las 10 cuotas (medio y número de operación).
4. **Estado de pagos:** al pagar la última, la reserva pasa a `CONFIRMADA`.

## API

| Método | Ruta | Descripción |
|--------|------|-------------|
| POST | `/api/login` | Inicia sesión |
| GET | `/api/deportes` | Deportes con tarifas, límites y canchas |
| POST | `/api/reservar` | Crea la reserva, los participantes y las cuotas |
| GET | `/api/mis-reservas` | Reservas del organizador |
| GET | `/api/cuotas` | Cuotas pendientes que el usuario puede pagar |
| POST | `/api/pagar` | Registra el pago de una cuota |
| GET | `/api/estado` | Estado de pagos de una reserva |

## Estructura del proyecto

```
ReservaCanchas/
├── database/
│   └── alquiler_canchas.sql
├── src/main/java/com/tecsup/reservacanchas/
│   ├── Conexion.java
│   ├── ReservaService.java
│   ├── ServidorWeb.java
│   └── ReservaCanchas.java      (versión por consola)
├── src/main/resources/web/
│   ├── index.html
│   ├── estilos.css
│   └── app.js
├── pom.xml
└── README.md
```

## Notas

- Proyecto académico: las claves se guardan en texto plano y los pagos son simulados.
- `ReservaCanchas.java` es la versión por consola de la misma lógica; la aplicación principal es la web.
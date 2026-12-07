DROP TABLE IF EXISTS cuota CASCADE;
DROP TABLE IF EXISTS participante CASCADE;
DROP TABLE IF EXISTS reserva CASCADE;
DROP TABLE IF EXISTS cancha CASCADE;
DROP TABLE IF EXISTS deporte CASCADE;
DROP TABLE IF EXISTS usuario CASCADE;

CREATE TABLE deporte (
    id_deporte        SERIAL PRIMARY KEY,
    nombre            VARCHAR(30)   NOT NULL UNIQUE,
    tarifa_hora       NUMERIC(8,2)  NOT NULL CHECK (tarifa_hora > 0),
    min_participantes INT           NOT NULL CHECK (min_participantes > 0),
    max_participantes INT           NOT NULL,
    CHECK (max_participantes >= min_participantes)
);

CREATE TABLE cancha (
    id_cancha   SERIAL PRIMARY KEY,
    nombre      VARCHAR(50) NOT NULL,
    id_deporte  INT         NOT NULL REFERENCES deporte(id_deporte),
    disponible  BOOLEAN     NOT NULL DEFAULT TRUE
);


CREATE TABLE usuario (
    id_usuario  SERIAL PRIMARY KEY,
    nombre      VARCHAR(80) NOT NULL,
    usuario     VARCHAR(30) NOT NULL UNIQUE,
    clave       VARCHAR(50) NOT NULL
);

CREATE TABLE reserva (
    id_reserva      SERIAL PRIMARY KEY,
    id_organizador  INT          NOT NULL REFERENCES usuario(id_usuario),
    id_cancha       INT          NOT NULL REFERENCES cancha(id_cancha),
    fecha           DATE         NOT NULL,
    hora_inicio     TIME         NOT NULL,
    hora_fin        TIME         NOT NULL,
    monto_total     NUMERIC(10,2) NOT NULL CHECK (monto_total >= 0),
    estado          VARCHAR(15)  NOT NULL DEFAULT 'PENDIENTE'
                    CHECK (estado IN ('PENDIENTE', 'CONFIRMADA')),
    CHECK (hora_fin > hora_inicio)
);

CREATE TABLE participante (
    id_participante SERIAL PRIMARY KEY,
    id_reserva      INT NOT NULL REFERENCES reserva(id_reserva) ON DELETE CASCADE,
    id_usuario      INT NOT NULL REFERENCES usuario(id_usuario),
    UNIQUE (id_reserva, id_usuario)
);

-- Cuota: una por participante; el pago (simulado) se registra aqui
CREATE TABLE cuota (
    id_cuota          SERIAL PRIMARY KEY,
    id_participante   INT           NOT NULL UNIQUE
                      REFERENCES participante(id_participante) ON DELETE CASCADE,
    monto             NUMERIC(10,2) NOT NULL CHECK (monto >= 0),
    estado            VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE'
                      CHECK (estado IN ('PENDIENTE', 'PAGADA')),
    fecha_pago        DATE,
    medio_pago        VARCHAR(20)
                      CHECK (medio_pago IN ('EFECTIVO', 'YAPE', 'PLIN', 'TARJETA', 'TRANSFERENCIA')),
    numero_operacion  VARCHAR(30)
);



INSERT INTO deporte (nombre, tarifa_hora, min_participantes, max_participantes) VALUES
    ('Futbol',  80.00, 10, 14),
    ('Basquet', 50.00,  6, 10),
    ('Fronton', 30.00,  2,  4);

INSERT INTO cancha (nombre, id_deporte) VALUES
    ('Cancha Futbol 1', 1),
    ('Cancha Futbol 2', 1),
    ('Cancha Basquet 1', 2),
    ('Cancha Fronton 1', 3);

INSERT INTO usuario (nombre, usuario, clave) VALUES
    ('Alexander',   'Alexander',   '1234'),
    ('Carlos Ramos',   'carlos',  '1234'),
    ('Luis Torres',    'luis',    '1234'),
    ('Marco Diaz',     'marco',   '1234'),
    ('Pedro Salas',    'pedro',   '1234'),
    ('Diego Rojas',    'diego',   '1234'),
    ('Andres Vega',    'andres',  '1234'),
    ('Jorge Leon',     'jorge',   '1234'),
    ('Raul Mena',      'raul',    '1234'),
    ('Victor Paredes', 'victor',  '1234'),
    ('Kevin Cruz',     'kevin',   '1234'),
    ('Mateo Silva',    'mateo',   '1234');


SELECT * FROM deporte;

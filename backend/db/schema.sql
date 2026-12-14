-- Esquema GasLogix (MySQL 8).
-- Fuente de verdad del modelo: Hibernate corre con ddl-auto=validate.
-- Basado en el export de drawSQL del 2026-10-20 + tablas de usuarios y usuario en el log.

CREATE DATABASE IF NOT EXISTS gaslogix CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE gaslogix;

-- ---------------------------------------------------------------
-- Seguridad
-- ---------------------------------------------------------------

CREATE TABLE usuario (
    id                      BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username                VARCHAR(100) NOT NULL,
    email                   VARCHAR(255) NOT NULL,
    password                VARCHAR(255) NOT NULL, -- hash BCrypt
    enabled                 TINYINT(1)   NOT NULL DEFAULT 1,
    account_non_expired     TINYINT(1)   NOT NULL DEFAULT 1,
    account_non_locked      TINYINT(1)   NOT NULL DEFAULT 1,
    credentials_non_expired TINYINT(1)   NOT NULL DEFAULT 1,
    CONSTRAINT usuario_username_unique UNIQUE (username),
    CONSTRAINT usuario_email_unique UNIQUE (email)
);

CREATE TABLE rol (
    id          BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    nombre      VARCHAR(50)  NOT NULL, -- ej.: ROLE_ADMIN
    descripcion VARCHAR(100) NOT NULL,
    CONSTRAINT rol_nombre_unique UNIQUE (nombre)
);

CREATE TABLE usuario_rol (
    id_usuario BIGINT NOT NULL,
    id_rol     BIGINT NOT NULL,
    PRIMARY KEY (id_usuario, id_rol),
    CONSTRAINT usuario_rol_id_usuario_foreign FOREIGN KEY (id_usuario) REFERENCES usuario (id),
    CONSTRAINT usuario_rol_id_rol_foreign FOREIGN KEY (id_rol) REFERENCES rol (id)
);

-- ---------------------------------------------------------------
-- Entidades sincronizadas desde SAP
-- ---------------------------------------------------------------

CREATE TABLE camion (
    id             BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    codigo_externo VARCHAR(50)  NULL,
    patente        VARCHAR(20)  NULL,
    descripcion    VARCHAR(255) NULL,
    CONSTRAINT camion_codigo_externo_unique UNIQUE (codigo_externo),
    CONSTRAINT camion_patente_unique UNIQUE (patente)
);

CREATE TABLE cisterna (
    id               BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id_camion        BIGINT        NOT NULL,
    codigo_externo   VARCHAR(50)   NULL,
    nombre           VARCHAR(50)   NOT NULL,
    capacidad_litros DECIMAL(10, 2) NOT NULL,
    CONSTRAINT cisterna_id_camion_foreign FOREIGN KEY (id_camion) REFERENCES camion (id)
);

CREATE TABLE chofer (
    id             BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    codigo_externo VARCHAR(50)  NULL,
    nombre         VARCHAR(100) NOT NULL,
    apellido       VARCHAR(100) NOT NULL,
    documento      VARCHAR(20)  NULL,
    CONSTRAINT chofer_codigo_externo_unique UNIQUE (codigo_externo),
    CONSTRAINT chofer_documento_unique UNIQUE (documento)
);

CREATE TABLE cliente (
    id             BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    codigo_externo VARCHAR(50)  NULL,
    razon_social   VARCHAR(255) NOT NULL,
    contacto       VARCHAR(255) NULL,
    CONSTRAINT cliente_codigo_externo_unique UNIQUE (codigo_externo)
);

CREATE TABLE producto (
    id             BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    codigo_externo VARCHAR(50)  NULL,
    nombre         VARCHAR(100) NOT NULL,
    descripcion    VARCHAR(255) NULL,
    CONSTRAINT producto_codigo_externo_unique UNIQUE (codigo_externo)
);

-- ---------------------------------------------------------------
-- Orden y su trazabilidad
-- ---------------------------------------------------------------

CREATE TABLE orden (
    id                    BIGINT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
    numero_orden          BIGINT         NOT NULL,
    codigo_externo        VARCHAR(50)    NULL,
    estado                TINYINT        NOT NULL DEFAULT 1,
    id_camion             BIGINT         NOT NULL,
    id_chofer             BIGINT         NOT NULL,
    id_cliente            BIGINT         NOT NULL,
    id_producto           BIGINT         NOT NULL,
    fecha_carga_prevista  DATETIME       NOT NULL,
    preset                DECIMAL(10, 2) NOT NULL,
    fecha_recepcion       DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    tara                  DECIMAL(10, 2) NULL,
    fecha_pesaje_inicial  DATETIME       NULL,
    password_activacion   INT            NULL,
    ultima_masa_acumulada DECIMAL(10, 2) NULL,
    ultima_densidad       DECIMAL(6, 4)  NULL,
    ultima_temperatura    DECIMAL(5, 2)  NULL,
    ultimo_caudal         DECIMAL(10, 2) NULL,
    fecha_ultimo_dato     DATETIME       NULL,
    fecha_ultimo_detalle  DATETIME       NULL,
    alarma_pendiente      TINYINT(1)     NOT NULL DEFAULT 0, -- 1 mientras la orden tiene una alarma de temperatura sin aceptar
    fecha_inicio_carga    DATETIME       NULL,
    fecha_fin_carga       DATETIME       NULL,
    pesaje_final          DECIMAL(10, 2) NULL,
    fecha_pesaje_final    DATETIME       NULL,
    CONSTRAINT orden_numero_orden_unique UNIQUE (numero_orden),
    CONSTRAINT orden_codigo_externo_unique UNIQUE (codigo_externo),
    CONSTRAINT orden_id_camion_foreign FOREIGN KEY (id_camion) REFERENCES camion (id),
    CONSTRAINT orden_id_chofer_foreign FOREIGN KEY (id_chofer) REFERENCES chofer (id),
    CONSTRAINT orden_id_cliente_foreign FOREIGN KEY (id_cliente) REFERENCES cliente (id),
    CONSTRAINT orden_id_producto_foreign FOREIGN KEY (id_producto) REFERENCES producto (id)
);

CREATE TABLE detalle_carga (
    id             BIGINT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id_orden       BIGINT         NOT NULL,
    masa_acumulada DECIMAL(10, 2) NOT NULL,
    densidad       DECIMAL(6, 4)  NOT NULL,
    temperatura    DECIMAL(5, 2)  NOT NULL,
    caudal         DECIMAL(10, 2) NOT NULL,
    fecha          DATETIME       NOT NULL,
    INDEX detalle_carga_id_orden_fecha_index (id_orden, fecha),
    CONSTRAINT detalle_carga_id_orden_foreign FOREIGN KEY (id_orden) REFERENCES orden (id)
);

-- Se crea una sola vez, al registrar el pesaje final (estado 4). Tara, pesaje final y producto cargado se leen de la orden
CREATE TABLE conciliacion (
    id                              BIGINT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id_orden                        BIGINT         NOT NULL,
    neto_por_balanza                DECIMAL(10, 2) NOT NULL,
    diferencia_balanza_caudalimetro DECIMAL(10, 2) NOT NULL,
    promedio_temperatura            DECIMAL(5, 2)  NULL,
    promedio_densidad               DECIMAL(6, 4)  NULL,
    promedio_caudal                 DECIMAL(10, 2) NULL,
    fecha                           DATETIME       NOT NULL,
    CONSTRAINT conciliacion_id_orden_unique UNIQUE (id_orden),
    CONSTRAINT conciliacion_id_orden_foreign FOREIGN KEY (id_orden) REFERENCES orden (id)
);

CREATE TABLE orden_estado_log (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id_orden        BIGINT       NOT NULL,
    estado_anterior TINYINT      NULL, -- NULL en la creación de la orden
    estado_nuevo    TINYINT      NOT NULL,
    fecha           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    id_usuario      BIGINT       NOT NULL, -- operador logueado que hizo la transición
    observaciones   VARCHAR(200) NULL,
    INDEX orden_estado_log_id_orden_index (id_orden),
    CONSTRAINT orden_estado_log_id_orden_foreign FOREIGN KEY (id_orden) REFERENCES orden (id),
    CONSTRAINT orden_estado_log_id_usuario_foreign FOREIGN KEY (id_usuario) REFERENCES usuario (id)
);

-- Alarma de temperatura: se crea con la lectura que superó el umbral y guarda los valores de ese momento.
-- Una orden tiene a lo sumo una PENDIENTE a la vez (orden.alarma_pendiente); al aceptarla se registra quién y cuándo
CREATE TABLE alarma (
    id                  BIGINT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id_orden            BIGINT         NOT NULL,
    temperatura         DECIMAL(5, 2)  NOT NULL,
    masa_acumulada      DECIMAL(10, 2) NOT NULL,
    densidad            DECIMAL(6, 4)  NOT NULL,
    caudal              DECIMAL(10, 2) NOT NULL,
    fecha               DATETIME       NOT NULL,
    estado              VARCHAR(10)    NOT NULL, -- PENDIENTE / ACEPTADA
    id_usuario_acepto   BIGINT         NULL,     -- NULL mientras está pendiente
    fecha_aceptacion    DATETIME       NULL,
    observacion         VARCHAR(200)   NULL,
    INDEX alarma_id_orden_index (id_orden),
    INDEX alarma_estado_fecha_index (estado, fecha),
    CONSTRAINT alarma_id_orden_foreign FOREIGN KEY (id_orden) REFERENCES orden (id),
    CONSTRAINT alarma_id_usuario_acepto_foreign FOREIGN KEY (id_usuario_acepto) REFERENCES usuario (id)
);

-- Configuración de la alarma de temperatura: una sola fila que edita el ADMIN desde el front.
-- La primera vez se crea con los valores de application.properties (alarma.temperatura.umbral y
-- alarma.mail.destinatarios); desde ahí manda esta tabla.
CREATE TABLE configuracion_alarma (
    id                       BIGINT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
    umbral_temperatura       DECIMAL(5, 2)  NOT NULL, -- °C: por encima de este valor se dispara la alarma
    destinatarios            VARCHAR(1000)  NOT NULL, -- mails separados por coma; vacío = no se manda mail
    id_usuario_modificacion  BIGINT         NULL,     -- último que la cambió (NULL si nunca se editó)
    fecha_modificacion       DATETIME       NULL,
    CONSTRAINT configuracion_alarma_id_usuario_modificacion_foreign FOREIGN KEY (id_usuario_modificacion) REFERENCES usuario (id)
);

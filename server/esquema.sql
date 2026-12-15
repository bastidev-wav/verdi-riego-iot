SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS usuarios (
  id          INT AUTO_INCREMENT PRIMARY KEY,
  correo      VARCHAR(190) NOT NULL UNIQUE,
  clave_hash  VARCHAR(255) NOT NULL,
  rol         VARCHAR(20)  NOT NULL DEFAULT 'admin',
  creado_en   INT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS sesiones (
  token      CHAR(48) PRIMARY KEY,
  usuario_id INT NOT NULL,
  expira_en  INT NOT NULL,
  FOREIGN KEY (usuario_id) REFERENCES usuarios(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS estado (
  device_id      VARCHAR(40) PRIMARY KEY,
  humedad_suelo  INT NOT NULL DEFAULT 0,
  temperatura    FLOAT NOT NULL DEFAULT 0,
  humedad_aire   FLOAT NOT NULL DEFAULT 0,
  bomba          TINYINT(1) NOT NULL DEFAULT 0,
  restante_s     INT NOT NULL DEFAULT 0,
  modo           VARCHAR(10) NOT NULL DEFAULT 'auto',
  umbral         INT NOT NULL DEFAULT 35,
  duracion       INT NOT NULL DEFAULT 8,
  alarma         TINYINT(1) NOT NULL DEFAULT 1,
  sensor_ok      TINYINT(1) NOT NULL DEFAULT 1,
  temp_ok        TINYINT(1) NOT NULL DEFAULT 1,
  modo_sensor    VARCHAR(12) NOT NULL DEFAULT 'digital',
  actualizado_en INT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS lecturas (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  device_id     VARCHAR(40) NOT NULL,
  humedad_suelo INT NOT NULL,
  temperatura   FLOAT NOT NULL,
  humedad_aire  FLOAT NOT NULL,
  medido_en     INT NOT NULL,
  INDEX idx_lecturas (device_id, medido_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS riegos (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  device_id    VARCHAR(40) NOT NULL,
  modo         VARCHAR(10) NOT NULL,
  duracion_s   INT NOT NULL,
  hum_antes    INT NOT NULL,
  hum_despues  INT NOT NULL,
  regado_en    INT NOT NULL,
  uid          VARCHAR(60) NOT NULL DEFAULT 'esp32',
  UNIQUE KEY uq_riego (device_id, regado_en),
  INDEX idx_riegos (device_id, regado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS comandos (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  device_id   VARCHAR(40) NOT NULL,
  tipo        VARCHAR(10) NOT NULL,
  estado      VARCHAR(12) NOT NULL DEFAULT 'pendiente',
  segundos    INT NULL,
  modo        VARCHAR(10) NULL,
  umbral      INT NULL,
  duracion    INT NULL,
  alarma      TINYINT(1) NULL,
  uid         VARCHAR(60) NOT NULL,
  resultado   VARCHAR(60) NULL,
  creado_en   INT NOT NULL,
  atendido_en INT NULL,
  INDEX idx_comandos (device_id, estado)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

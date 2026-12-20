-- SmartPark MySQL 8.0 Schema
-- The application also creates these tables automatically on startup via JDBC.

CREATE DATABASE IF NOT EXISTS smartpark
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE smartpark;

CREATE TABLE IF NOT EXISTS parking_settings (
    setting_key   VARCHAR(64)  NOT NULL,
    setting_value VARCHAR(255) NOT NULL,
    PRIMARY KEY (setting_key)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS hourly_rates (
    vehicle_type VARCHAR(16)    NOT NULL,
    hourly_rate  DECIMAL(10, 2) NOT NULL,
    PRIMARY KEY (vehicle_type)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS parking_slots (
    slot_id            VARCHAR(32) NOT NULL,
    category           VARCHAR(16) NOT NULL,
    floor_num          INT         NOT NULL DEFAULT 1,
    zone               VARCHAR(64) NOT NULL,
    status             VARCHAR(16) NOT NULL DEFAULT 'AVAILABLE',
    active_session_id  VARCHAR(32) NULL,
    parked_vehicle_reg VARCHAR(32) NULL,
    PRIMARY KEY (slot_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS vehicles (
    registration_number VARCHAR(32)  NOT NULL,
    owner_name          VARCHAR(128) NOT NULL,
    contact_number      VARCHAR(32)  NOT NULL,
    vehicle_type        VARCHAR(16)  NOT NULL,
    sample_data         BOOLEAN      NOT NULL DEFAULT FALSE,
    registered_at       VARCHAR(40)  NOT NULL,
    PRIMARY KEY (registration_number)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS parking_sessions (
    session_id               VARCHAR(32)    NOT NULL,
    registration_number      VARCHAR(32)    NOT NULL,
    owner_name               VARCHAR(128)   NOT NULL,
    contact_number           VARCHAR(32)    NOT NULL,
    vehicle_type             VARCHAR(16)    NOT NULL,
    slot_id                  VARCHAR(32)    NOT NULL,
    entry_time               VARCHAR(40)    NOT NULL,
    expected_expiry_time     VARCHAR(40)    NOT NULL,
    exit_time                VARCHAR(40)    NULL,
    planned_duration_minutes INT            NOT NULL,
    strategy_id              VARCHAR(32)    NOT NULL,
    base_hourly_rate         DECIMAL(10, 2) NOT NULL,
    status                   VARCHAR(16)    NOT NULL,
    final_fee                DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    expiry_notified          BOOLEAN        NOT NULL DEFAULT FALSE,
    sample_data              BOOLEAN        NOT NULL DEFAULT FALSE,
    PRIMARY KEY (session_id),
    INDEX idx_sessions_reg (registration_number),
    INDEX idx_sessions_status (status)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS payments (
    receipt_id          VARCHAR(32)    NOT NULL,
    session_id          VARCHAR(32)    NOT NULL,
    registration_number VARCHAR(32)    NOT NULL,
    owner_name          VARCHAR(128)   NOT NULL,
    vehicle_type        VARCHAR(16)    NOT NULL,
    slot_id             VARCHAR(32)    NOT NULL,
    strategy_name       VARCHAR(64)    NOT NULL,
    base_hourly_rate    DECIMAL(10, 2) NOT NULL,
    multiplier          DECIMAL(6, 2)  NOT NULL,
    duration_hours      DECIMAL(10, 2) NOT NULL,
    amount_paid         DECIMAL(10, 2) NOT NULL,
    entry_time          VARCHAR(40)    NOT NULL,
    exit_time           VARCHAR(40)    NOT NULL,
    payment_method      VARCHAR(32)    NOT NULL,
    sample_data         BOOLEAN        NOT NULL DEFAULT FALSE,
    PRIMARY KEY (receipt_id),
    INDEX idx_payments_session (session_id),
    CONSTRAINT fk_payments_session
        FOREIGN KEY (session_id) REFERENCES parking_sessions(session_id)
        ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS notifications (
    id         INT AUTO_INCREMENT NOT NULL,
    type       VARCHAR(32)        NOT NULL,
    message    TEXT               NOT NULL,
    level      VARCHAR(16)        NOT NULL DEFAULT 'info',
    created_at VARCHAR(40)        NOT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB;

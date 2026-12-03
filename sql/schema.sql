-- MOTORSENSE AI Database Schema
-- Run this in MySQL before starting RmiServer without --memory mode.

CREATE DATABASE IF NOT EXISTS motorsense;
USE motorsense;

CREATE TABLE IF NOT EXISTS readings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_id VARCHAR(64) NOT NULL,
    temperature_c DOUBLE NOT NULL,
    sound_rms DOUBLE NOT NULL,
    status VARCHAR(16) NOT NULL,
    confidence DOUBLE NOT NULL,
    recorded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_recorded_at (recorded_at),
    INDEX idx_device_status (device_id, status)
);

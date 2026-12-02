-- Food Donation Management System
-- MySQL 8.0.16+ is required for enforced CHECK constraints.

CREATE DATABASE IF NOT EXISTS food_donation
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE food_donation;

CREATE TABLE IF NOT EXISTS categories (
    category_id SMALLINT UNSIGNED NOT NULL AUTO_INCREMENT,
    category_name VARCHAR(20) NOT NULL,
    PRIMARY KEY (category_id),
    UNIQUE KEY uq_categories_category_name (category_name)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS users (
    user_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(60) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    address VARCHAR(255) NOT NULL,
    role ENUM('DONOR', 'RECEIVER', 'ADMIN') NOT NULL,
    is_blocked BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (user_id),
    UNIQUE KEY uq_users_email (email),
    KEY idx_users_role_blocked (role, is_blocked)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS food_donations (
    donation_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    donor_id BIGINT UNSIGNED NOT NULL,
    food_name VARCHAR(150) NOT NULL,
    food_category VARCHAR(20) NOT NULL,
    quantity DECIMAL(10, 2) NOT NULL,
    prepared_time DATETIME NOT NULL,
    expiry_time DATETIME NOT NULL,
    location VARCHAR(255) NOT NULL,
    status ENUM('AVAILABLE', 'REQUESTED', 'COMPLETED', 'EXPIRED')
        NOT NULL DEFAULT 'AVAILABLE',
    PRIMARY KEY (donation_id),
    KEY idx_donations_donor_status (donor_id, status),
    KEY idx_donations_status_expiry (status, expiry_time),
    CONSTRAINT chk_donations_quantity_positive CHECK (quantity > 0),
    CONSTRAINT chk_donations_expiry_after_preparation
        CHECK (expiry_time > prepared_time),
    CONSTRAINT fk_donations_donor
        FOREIGN KEY (donor_id) REFERENCES users (user_id)
        ON UPDATE CASCADE
        ON DELETE RESTRICT,
    CONSTRAINT fk_donations_category
        FOREIGN KEY (food_category) REFERENCES categories (category_name)
        ON UPDATE CASCADE
        ON DELETE RESTRICT
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS donation_requests (
    request_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    donation_id BIGINT UNSIGNED NOT NULL,
    receiver_id BIGINT UNSIGNED NOT NULL,
    request_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status ENUM('PENDING', 'ACCEPTED', 'REJECTED')
        NOT NULL DEFAULT 'PENDING',
    PRIMARY KEY (request_id),
    UNIQUE KEY uq_request_donation_receiver (donation_id, receiver_id),
    KEY idx_requests_receiver_status_date (receiver_id, status, request_date),
    KEY idx_requests_donation_status (donation_id, status),
    CONSTRAINT fk_requests_donation
        FOREIGN KEY (donation_id) REFERENCES food_donations (donation_id)
        ON UPDATE CASCADE
        ON DELETE RESTRICT,
    CONSTRAINT fk_requests_receiver
        FOREIGN KEY (receiver_id) REFERENCES users (user_id)
        ON UPDATE CASCADE
        ON DELETE RESTRICT
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS feedback (
    feedback_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    message TEXT NOT NULL,
    rating TINYINT UNSIGNED NOT NULL,
    PRIMARY KEY (feedback_id),
    KEY idx_feedback_user (user_id),
    CONSTRAINT chk_feedback_rating_range CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT fk_feedback_user
        FOREIGN KEY (user_id) REFERENCES users (user_id)
        ON UPDATE CASCADE
        ON DELETE RESTRICT
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_unicode_ci;

-- =====================================================================
--  ReservationDB : base de données de gestion des réservations de salles
--  Compatible MySQL 8+ / MariaDB 10.4+ (XAMPP, WAMP, MySQL Workbench)
-- =====================================================================

SET NAMES utf8mb4;

DROP DATABASE IF EXISTS ReservationDB;
CREATE DATABASE ReservationDB CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE ReservationDB;

-- ---------------------------------------------------------------------
-- 1. Tables (clés primaires + clés étrangères)
-- ---------------------------------------------------------------------
CREATE TABLE Utilisateur (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    nom         VARCHAR(100) NOT NULL,
    email       VARCHAR(150) NOT NULL UNIQUE,
    motDePasse  VARCHAR(255) NOT NULL,
    role        ENUM('ADMIN','UTILISATEUR') NOT NULL DEFAULT 'UTILISATEUR'
) ENGINE=InnoDB;

CREATE TABLE Salle (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    nom         VARCHAR(100) NOT NULL UNIQUE,
    type        VARCHAR(50)  NOT NULL,          -- Amphi, TD, TP, Réunion...
    capacite    INT          NOT NULL CHECK (capacite > 0),
    disponible  BOOLEAN      NOT NULL DEFAULT TRUE
) ENGINE=InnoDB;

CREATE TABLE Reservation (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    idUtilisateur INT          NOT NULL,
    idSalle       INT          NOT NULL,
    date          DATE         NOT NULL,
    heureDebut    TIME         NOT NULL,
    heureFin      TIME         NOT NULL,
    motif         VARCHAR(255),
    statut        ENUM('CONFIRMEE','ANNULEE') NOT NULL DEFAULT 'CONFIRMEE',
    CONSTRAINT fk_res_user  FOREIGN KEY (idUtilisateur) REFERENCES Utilisateur(id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_res_salle FOREIGN KEY (idSalle) REFERENCES Salle(id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT chk_heures CHECK (heureFin > heureDebut),
    INDEX idx_salle_date (idSalle, date)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 2. Garantie au niveau de la BASE : aucun chevauchement possible
--    (filet de sécurité en plus du verrou SELECT ... FOR UPDATE côté Java)
-- ---------------------------------------------------------------------
DELIMITER $$

CREATE TRIGGER trg_reservation_no_overlap_insert
BEFORE INSERT ON Reservation
FOR EACH ROW
BEGIN
    IF NEW.statut = 'CONFIRMEE' AND EXISTS (
        SELECT 1 FROM Reservation r
        WHERE r.idSalle = NEW.idSalle
          AND r.date    = NEW.date
          AND r.statut  = 'CONFIRMEE'
          AND r.heureDebut < NEW.heureFin
          AND r.heureFin   > NEW.heureDebut
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Salle indisponible : chevauchement de creneau';
    END IF;
END$$

CREATE TRIGGER trg_reservation_no_overlap_update
BEFORE UPDATE ON Reservation
FOR EACH ROW
BEGIN
    IF NEW.statut = 'CONFIRMEE' AND EXISTS (
        SELECT 1 FROM Reservation r
        WHERE r.idSalle = NEW.idSalle
          AND r.date    = NEW.date
          AND r.statut  = 'CONFIRMEE'
          AND r.id     <> NEW.id
          AND r.heureDebut < NEW.heureFin
          AND r.heureFin   > NEW.heureDebut
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Salle indisponible : chevauchement de creneau';
    END IF;
END$$

DELIMITER ;

-- ---------------------------------------------------------------------
-- 3. Données de test
--    Mots de passe stockés en SHA-256 (hex).
--    admin123 / user123
-- ---------------------------------------------------------------------
INSERT INTO Utilisateur (nom, email, motDePasse, role) VALUES
('Administrateur', 'admin@ensa.ma',  SHA2('admin123', 256), 'ADMIN'),
('Mustapha',       'mustapha@ensa.ma', SHA2('user123', 256), 'UTILISATEUR'),
('Othman',         'othman@ensa.ma',   SHA2('user123', 256), 'UTILISATEUR'),
('Yassir',         'yassir@ensa.ma',   SHA2('user123', 256), 'UTILISATEUR');

INSERT INTO Salle (nom, type, capacite, disponible) VALUES
('Amphi A',      'Amphithéâtre', 200, TRUE),
('Salle TD 1',   'TD',            40, TRUE),
('Salle TD 2',   'TD',            40, TRUE),
('Labo Info 1',  'TP',            30, TRUE),
('Salle Réunion','Réunion',       12, TRUE),
('Labo Réseaux', 'TP',            25, FALSE);

INSERT INTO Reservation (idUtilisateur, idSalle, date, heureDebut, heureFin, motif, statut) VALUES
(2, 1, CURDATE() + INTERVAL 1 DAY, '08:30:00', '10:30:00', 'Cours Java II',          'CONFIRMEE'),
(3, 4, CURDATE() + INTERVAL 1 DAY, '10:45:00', '12:45:00', 'TP JDBC',                'CONFIRMEE'),
(4, 5, CURDATE() + INTERVAL 2 DAY, '14:00:00', '15:00:00', 'Réunion projet DimEst.', 'CONFIRMEE'),
(2, 2, CURDATE() + INTERVAL 3 DAY, '09:00:00', '11:00:00', 'Révision JEE',           'ANNULEE');

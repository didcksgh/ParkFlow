CREATE TABLE parking_lot (
    lot_id INT NOT NULL,
    next_session_id BIGINT NOT NULL DEFAULT 1,

    PRIMARY KEY (lot_id),

    CONSTRAINT chk_lot_id_positive
        CHECK (lot_id > 0),

    CONSTRAINT chk_next_session_id
        CHECK (next_session_id > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE parking_floor (
    lot_id INT NOT NULL,
    floor_number INT NOT NULL,

    PRIMARY KEY (lot_id, floor_number),

    CONSTRAINT fk_floor_lot
        FOREIGN KEY (lot_id)
        REFERENCES parking_lot(lot_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_floor_number
        CHECK (floor_number > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE parking_space (
    lot_id INT NOT NULL,
    space_id INT NOT NULL,
    floor_number INT NOT NULL,
    space_number INT NOT NULL,

    PRIMARY KEY (lot_id, space_id),

    CONSTRAINT fk_space_floor
        FOREIGN KEY (lot_id, floor_number)
        REFERENCES parking_floor(lot_id, floor_number)
        ON DELETE RESTRICT,

    CONSTRAINT uq_space_location
        UNIQUE (lot_id, floor_number, space_number),

    CONSTRAINT chk_space_id_positive
        CHECK (space_id > 0),
    
    CONSTRAINT chk_space_number_positive
        CHECK (space_number > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE parking_session (
    lot_id INT NOT NULL,
    session_id BIGINT NOT NULL,
    space_id INT NOT NULL,
    plate_number VARCHAR(8) NOT NULL,
    entry_time TIMESTAMP(6) NOT NULL,
    exit_time TIMESTAMP(6) NULL,
    parking_fee_krw INT NULL,
    active_plate_number VARCHAR(8) GENERATED ALWAYS AS (
        CASE
            WHEN exit_time IS NULL THEN plate_number
            ELSE NULL
        END
    ) VIRTUAL,
    active_space_id INT GENERATED ALWAYS AS (
        CASE
            WHEN exit_time IS NULL THEN space_id
            ELSE NULL
        END
    ) VIRTUAL,

    PRIMARY KEY (lot_id, session_id),

    CONSTRAINT fk_session_space
        FOREIGN KEY (lot_id, space_id)
        REFERENCES parking_space (lot_id, space_id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_active_plate_number
        UNIQUE (lot_id, active_plate_number),

    CONSTRAINT uq_active_space_id
        UNIQUE (lot_id, active_space_id),

    CONSTRAINT chk_session_id_positive 
        CHECK (session_id > 0),

    CONSTRAINT chk_plate_number_length
        CHECK (CHAR_LENGTH(plate_number) BETWEEN 7 AND 8),

    CONSTRAINT chk_exit_time_valid
        CHECK (exit_time IS NULL OR (exit_time >= entry_time)),

    CONSTRAINT chk_parking_fee_valid
        CHECK (parking_fee_krw IS NULL OR (parking_fee_krw >= 0)),

    CONSTRAINT chk_session_consistency
        CHECK ((exit_time IS NULL AND parking_fee_krw IS NULL) OR (exit_time IS NOT NULL AND parking_fee_krw IS NOT NULL)),
    

    INDEX idx_session_lot_plate_entry
        (lot_id, plate_number, entry_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
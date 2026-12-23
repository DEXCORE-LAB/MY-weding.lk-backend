-- SMW-133: booking requests. Each booking keeps its own copy of the package, price, fee, vendor and date.
-- Must match modules/booking/entity/Booking.java (Hibernate validates it at startup).
CREATE TABLE booking (
    id                   BIGINT         NOT NULL AUTO_INCREMENT,
    couple_user_id       BIGINT         NOT NULL,
    -- SET NULL keeps the booking when its task goes (LP, 13 Dec)
    task_id              BIGINT         NULL,
    package_id           BIGINT         NOT NULL,
    vendor_id            BIGINT         NOT NULL,
    status               VARCHAR(20)    NOT NULL,
    package_name         VARCHAR(120)   NOT NULL,
    package_description  TEXT           NULL,
    price                DECIMAL(12, 2) NOT NULL,
    booking_fee_percent  TINYINT        NOT NULL,
    booking_fee          DECIMAL(12, 2) NOT NULL,
    vendor_business_name VARCHAR(120)   NOT NULL,
    category_code        VARCHAR(40)    NOT NULL,
    wedding_date         DATE           NOT NULL,
    cancelled_by         VARCHAR(10)    NULL,
    responded_at         DATETIME(6)    NULL,
    cancelled_at         DATETIME(6)    NULL,
    created_at           DATETIME(6)    NOT NULL,
    updated_at           DATETIME(6)    NOT NULL,
    -- 1 while the booking is active, NULL after; unique keys ignore NULLs, so old bookings never clash
    active_flag          TINYINT GENERATED ALWAYS AS (
        CASE WHEN status IN ('PENDING', 'ACCEPTED', 'CONFIRMED') THEN 1 ELSE NULL END) STORED,
    CONSTRAINT pk_booking PRIMARY KEY (id),
    CONSTRAINT fk_booking_couple FOREIGN KEY (couple_user_id) REFERENCES users (id),
    CONSTRAINT fk_booking_task FOREIGN KEY (task_id) REFERENCES task (id) ON DELETE SET NULL,
    CONSTRAINT fk_booking_package FOREIGN KEY (package_id) REFERENCES vendor_package (id),
    CONSTRAINT fk_booking_vendor FOREIGN KEY (vendor_id) REFERENCES vendor (id),
    -- The same package can't be on two active bookings of one couple
    CONSTRAINT uk_booking_active_package UNIQUE (couple_user_id, package_id, active_flag),
    -- One active booking per task (LP)
    CONSTRAINT uk_booking_active_task UNIQUE (task_id, active_flag),
    CONSTRAINT chk_booking_status CHECK (
        status IN ('PENDING', 'ACCEPTED', 'CONFIRMED', 'COMPLETED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT chk_booking_fee_percent CHECK (booking_fee_percent BETWEEN 10 AND 20),
    CONSTRAINT chk_booking_price CHECK (price > 0),
    CONSTRAINT chk_booking_fee CHECK (booking_fee >= 0),
    CONSTRAINT chk_booking_cancelled_by CHECK (
        -- IS NOT NULL is needed: a CHECK that works out to NULL counts as passed
        (status = 'CANCELLED' AND cancelled_by IS NOT NULL AND cancelled_by IN ('COUPLE', 'VENDOR'))
        OR (status <> 'CANCELLED' AND cancelled_by IS NULL)),
    INDEX idx_booking_vendor (vendor_id, status, created_at),
    INDEX idx_booking_couple (couple_user_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

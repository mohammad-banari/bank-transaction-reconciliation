CREATE TABLE IF NOT EXISTS payment (
    source_name VARCHAR(10) NOT NULL,
    transaction_id VARCHAR(40) NOT NULL,
    account_id VARCHAR(40) NOT NULL,
    booked_on DATE NOT NULL,
    amount DECIMAL(16, 2) NOT NULL,
    payment_status VARCHAR(12) NOT NULL,
    PRIMARY KEY (source_name, transaction_id),
    CHECK (amount > 0),
    CHECK (source_name IN ('LEDGER','SETTLEMENT')),
    CHECK (payment_status IN ('COMPLETED','PENDING','FAILED'))
);

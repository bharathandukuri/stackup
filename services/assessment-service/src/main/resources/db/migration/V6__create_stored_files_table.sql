CREATE TABLE stored_files (
    id UUID PRIMARY KEY,
    sha256_hash VARCHAR(64) NOT NULL UNIQUE,
    storage_key VARCHAR(255) NOT NULL UNIQUE,
    content_type VARCHAR(100) NOT NULL,
    byte_size BIGINT NOT NULL,
    original_filename VARCHAR(255) NULL,
    width INT NULL,
    height INT NULL,
    created_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_stored_files_sha256_length CHECK (CHAR_LENGTH(sha256_hash) = 64),
    CONSTRAINT chk_stored_files_byte_size_positive CHECK (byte_size > 0),
    CONSTRAINT chk_stored_files_dimensions_valid CHECK (
        (width IS NULL AND height IS NULL)
        OR (width > 0 AND height > 0)
    )
);

CREATE INDEX idx_stored_files_last_used_at
    ON stored_files (last_used_at, id);

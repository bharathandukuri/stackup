CREATE TABLE topics (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    slug VARCHAR(120) NOT NULL,
    description VARCHAR(500) NULL,
    parent_id UUID NULL REFERENCES topics(id) ON DELETE RESTRICT,
    depth SMALLINT NOT NULL DEFAULT 0,
    display_order INT NOT NULL DEFAULT 0,
    lock_version BIGINT NOT NULL DEFAULT 0,
    created_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_topics_depth CHECK (depth IN (0, 1)),
    CONSTRAINT chk_topics_parent_depth CHECK (
        (parent_id IS NULL AND depth = 0)
        OR (parent_id IS NOT NULL AND depth = 1 AND parent_id <> id)
    )
);

CREATE UNIQUE INDEX uq_topics_root_name_lower
    ON topics (LOWER(name))
    WHERE parent_id IS NULL;

CREATE UNIQUE INDEX uq_topics_root_slug_lower
    ON topics (LOWER(slug))
    WHERE parent_id IS NULL;

CREATE UNIQUE INDEX uq_topics_child_name_lower
    ON topics (parent_id, LOWER(name))
    WHERE parent_id IS NOT NULL;

CREATE UNIQUE INDEX uq_topics_child_slug_lower
    ON topics (parent_id, LOWER(slug))
    WHERE parent_id IS NOT NULL;

CREATE INDEX idx_topics_parent_order
    ON topics (parent_id, display_order, LOWER(name));

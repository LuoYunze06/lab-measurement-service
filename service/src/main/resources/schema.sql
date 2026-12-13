-- Schema for the lab measurement service. Applied on every start; every statement is idempotent, so
-- starting twice is not an event.
--
-- Three deliberate differences from the sketch in the team notes:
--   * sensor_id and measured_by are nullable. docs/api.md §4 makes both optional, and a NOT NULL column
--     would turn an optional field into a 500 the first time someone recorded a reading without a sensor.
--   * the reading is stored as reading_value and the operator as measured_by. "value" and "operator" are
--     both reserved words in H2 2.x and a table cannot be created with them unquoted. The JSON field names
--     in docs/api.md are unchanged; only the storage names differ, and the mapping happens in one place.
--   * there is an index on measurement_tag(tag). The query parameter ?tag= filters by it on every list
--     call, and without the index that filter is a full scan of the tag table.
--
-- Timestamps are TIMESTAMP WITHOUT TIME ZONE and hold UTC. The service stores instants, not local times;
-- the conversion happens in one place in the repository, not in each query.

CREATE TABLE IF NOT EXISTS experiment (
    id          UUID         PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    created_at  TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS measurement (
    id            UUID         PRIMARY KEY,
    experiment_id UUID         NOT NULL REFERENCES experiment (id),
    recorded_at   TIMESTAMP    NOT NULL,
    reading_value DOUBLE       NOT NULL,
    unit          VARCHAR(16)  NOT NULL,
    sensor_id     VARCHAR(64),
    measured_by   VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS measurement_tag (
    measurement_id UUID        NOT NULL REFERENCES measurement (id) ON DELETE CASCADE,
    tag            VARCHAR(32) NOT NULL,
    PRIMARY KEY (measurement_id, tag)
);

-- Serves GET /measurements with a time window and no experiment filter.
CREATE INDEX IF NOT EXISTS idx_measurement_time ON measurement (recorded_at);

-- Serves the common case: one experiment, ordered by time. The column order matters — experiment first,
-- because it is the equality predicate and the time range is the second half of the same lookup.
CREATE INDEX IF NOT EXISTS idx_measurement_exp ON measurement (experiment_id, recorded_at);

-- Serves ?tag=, which the contract allows on its own.
CREATE INDEX IF NOT EXISTS idx_tag ON measurement_tag (tag);

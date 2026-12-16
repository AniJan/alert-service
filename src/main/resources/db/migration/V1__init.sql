CREATE TABLE alert_instance (
    id                  UUID PRIMARY KEY,
    device_id           UUID             NOT NULL,
    rule_id             UUID             NOT NULL,   -- no FK: rule is owned by alert-rule-service
    metric_name         VARCHAR(64)      NOT NULL,
    operator            VARCHAR(16)      NOT NULL,
    threshold           DOUBLE PRECISION NOT NULL,
    trigger_value       DOUBLE PRECISION NOT NULL,
    severity            VARCHAR(16)      NOT NULL,
    status              VARCHAR(16)      NOT NULL,
    opened_at           TIMESTAMPTZ      NOT NULL,
    closed_at           TIMESTAMPTZ,
    close_reason        VARCHAR(32),
    opened_by_metric_id UUID             NOT NULL,
    closed_by_metric_id UUID,
    close_value         DOUBLE PRECISION,
    version             BIGINT           NOT NULL,
    CONSTRAINT alert_status_chk CHECK (status IN ('OPEN', 'CLOSED')),
    CONSTRAINT alert_closed_consistency_chk CHECK (
        (status = 'OPEN' AND closed_at IS NULL) OR (status = 'CLOSED' AND closed_at IS NOT NULL))
);

-- Invariant from the spec, enforced by the database: at most ONE open alert per rule.
CREATE UNIQUE INDEX alert_one_open_per_rule ON alert_instance (rule_id) WHERE status = 'OPEN';
CREATE INDEX alert_device_status_idx ON alert_instance (device_id, status);
CREATE INDEX alert_status_opened_idx ON alert_instance (status, opened_at DESC);

CREATE TABLE rule_projection (
    rule_id     UUID PRIMARY KEY,
    device_id   UUID             NOT NULL,
    metric_name VARCHAR(64)      NOT NULL,
    operator    VARCHAR(16)      NOT NULL,
    threshold   DOUBLE PRECISION NOT NULL,
    severity    VARCHAR(16)      NOT NULL,
    enabled     BOOLEAN          NOT NULL,
    deleted     BOOLEAN          NOT NULL,
    version     BIGINT           NOT NULL
);
CREATE INDEX rule_projection_lookup_idx ON rule_projection (device_id, metric_name)
    WHERE enabled AND NOT deleted;

-- Device read model (status + access) from device.events, used by common DeviceProjectionStore
CREATE TABLE device_projection (
    device_id       UUID PRIMARY KEY,
    status          VARCHAR(16) NOT NULL,
    customer_org_id UUID,                     -- owning customer organization
    version         BIGINT      NOT NULL
);
CREATE INDEX device_projection_org_idx ON device_projection (customer_org_id);

CREATE TABLE device_projection_technician (
    device_id     UUID NOT NULL REFERENCES device_projection (device_id) ON DELETE CASCADE,
    technician_id UUID NOT NULL,
    PRIMARY KEY (device_id, technician_id)
);
CREATE INDEX device_projection_technician_tech_idx ON device_projection_technician (technician_id);

CREATE TABLE rule_evaluation_state (
    rule_id          UUID PRIMARY KEY,
    last_measured_at TIMESTAMPTZ      NOT NULL,
    last_metric_id   UUID             NOT NULL,
    last_value       DOUBLE PRECISION NOT NULL
);

-- Transactional outbox (see platform-common OutboxWriter / OutboxRelay)
CREATE TABLE outbox_event (
    id           BIGSERIAL PRIMARY KEY,
    topic        VARCHAR(200) NOT NULL,
    message_key  VARCHAR(200) NOT NULL,
    payload      TEXT,
    trace_parent VARCHAR(64),                    -- W3C traceparent of the originating request
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ
);
CREATE INDEX outbox_unpublished_idx ON outbox_event (id) WHERE published_at IS NULL;

-- Crowdsource-owned relational state. Cross-capability identities and documents remain references.
-- Tenant IDs use the canonical Numou Foundation TenantId UUID representation.

CREATE TABLE crowd_campaign (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    owner_party_id VARCHAR(160) NOT NULL,
    title VARCHAR(240) NOT NULL,
    description TEXT NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(24) NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT pk_crowd_campaign PRIMARY KEY (tenant_id, id),
    CONSTRAINT ck_crowd_campaign_window CHECK (ends_at > starts_at),
    CONSTRAINT ck_crowd_campaign_status CHECK (status IN ('DRAFT','PUBLISHED','PAUSED','COMPLETED','CANCELLED')),
    CONSTRAINT ck_crowd_campaign_version CHECK (row_version >= 0)
);
CREATE INDEX ix_crowd_campaign_tenant_status ON crowd_campaign (tenant_id, status, starts_at);

CREATE TABLE crowd_task (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    campaign_id UUID NOT NULL,
    title VARCHAR(240) NOT NULL,
    description TEXT NOT NULL,
    capacity INTEGER NOT NULL,
    reward_policy_id VARCHAR(160) NOT NULL,
    opens_at TIMESTAMPTZ NOT NULL,
    closes_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(24) NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT pk_crowd_task PRIMARY KEY (tenant_id, id),
    CONSTRAINT fk_crowd_task_campaign FOREIGN KEY (tenant_id, campaign_id)
        REFERENCES crowd_campaign (tenant_id, id),
    CONSTRAINT ck_crowd_task_capacity CHECK (capacity > 0),
    CONSTRAINT ck_crowd_task_window CHECK (closes_at > opens_at),
    CONSTRAINT ck_crowd_task_status CHECK (status IN ('DRAFT','OPEN','PAUSED','CLOSED')),
    CONSTRAINT ck_crowd_task_version CHECK (row_version >= 0)
);
CREATE INDEX ix_crowd_task_tenant_campaign ON crowd_task (tenant_id, campaign_id, status);
CREATE INDEX ix_crowd_task_open_window ON crowd_task (tenant_id, status, opens_at, closes_at);

CREATE TABLE crowd_task_assignment (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    task_id UUID NOT NULL,
    participant_party_id VARCHAR(160) NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    claimed_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(24) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT pk_crowd_task_assignment PRIMARY KEY (tenant_id, id),
    CONSTRAINT fk_crowd_assignment_task FOREIGN KEY (tenant_id, task_id)
        REFERENCES crowd_task (tenant_id, id),
    CONSTRAINT ck_crowd_assignment_window CHECK (expires_at > claimed_at),
    CONSTRAINT ck_crowd_assignment_status CHECK (status IN ('CLAIMED','SUBMITTED','COMPLETED','RELEASED','EXPIRED')),
    CONSTRAINT ck_crowd_assignment_version CHECK (row_version >= 0)
);
-- A key is unique within a tenant regardless of task, preventing replay on another command.
CREATE UNIQUE INDEX ux_crowd_assignment_idempotency
    ON crowd_task_assignment (tenant_id, idempotency_key);
-- A participant can hold at most one active slot for a given task.
CREATE UNIQUE INDEX ux_crowd_assignment_active_participant
    ON crowd_task_assignment (tenant_id, task_id, participant_party_id)
    WHERE status IN ('CLAIMED','SUBMITTED');
CREATE INDEX ix_crowd_assignment_capacity
    ON crowd_task_assignment (tenant_id, task_id, status, expires_at);

CREATE TABLE crowd_submission (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    task_id UUID NOT NULL,
    participant_party_id VARCHAR(160) NOT NULL,
    evidence_document_ids JSONB NOT NULL DEFAULT '[]'::jsonb,
    response_text TEXT NOT NULL DEFAULT '',
    submitted_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(32) NOT NULL,
    review_note TEXT,
    reviewer_party_id VARCHAR(160),
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT pk_crowd_submission PRIMARY KEY (tenant_id, id),
    CONSTRAINT fk_crowd_submission_task FOREIGN KEY (tenant_id, task_id)
        REFERENCES crowd_task (tenant_id, id),
    CONSTRAINT ck_crowd_submission_status CHECK (status IN ('SUBMITTED','UNDER_REVIEW','APPROVED','REJECTED','REVISION_REQUESTED','WITHDRAWN')),
    CONSTRAINT ck_crowd_submission_evidence_array CHECK (jsonb_typeof(evidence_document_ids) = 'array'),
    CONSTRAINT ck_crowd_submission_has_content CHECK (
        jsonb_array_length(evidence_document_ids) > 0 OR length(trim(response_text)) > 0
    ),
    CONSTRAINT ck_crowd_submission_reviewer CHECK (
        status NOT IN ('APPROVED','REJECTED','REVISION_REQUESTED') OR reviewer_party_id IS NOT NULL
    ),
    CONSTRAINT ck_crowd_submission_version CHECK (row_version >= 0)
);
CREATE INDEX ix_crowd_submission_review_queue
    ON crowd_submission (tenant_id, status, submitted_at);
CREATE INDEX ix_crowd_submission_task_participant
    ON crowd_submission (tenant_id, task_id, participant_party_id, submitted_at DESC);

-- Transactional integration outbox. Payload is an immutable, versioned event envelope.
CREATE TABLE crowd_outbox_event (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    aggregate_type VARCHAR(80) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(160) NOT NULL,
    event_version INTEGER NOT NULL,
    idempotency_key VARCHAR(240) NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error TEXT,
    CONSTRAINT ck_crowd_outbox_version CHECK (event_version > 0),
    CONSTRAINT ck_crowd_outbox_attempts CHECK (attempt_count >= 0),
    CONSTRAINT ck_crowd_outbox_payload CHECK (jsonb_typeof(payload) = 'object')
);
CREATE UNIQUE INDEX ux_crowd_outbox_tenant_idempotency
    ON crowd_outbox_event (tenant_id, idempotency_key);
CREATE INDEX ix_crowd_outbox_dispatch
    ON crowd_outbox_event (available_at, occurred_at)
    WHERE published_at IS NULL;

-- No cross-schema foreign keys to Party, Document, Finance, or Gamelan.
-- Their stable IDs are references; lifecycle and availability belong to those capabilities.

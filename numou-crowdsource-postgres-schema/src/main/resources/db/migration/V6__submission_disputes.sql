-- Independent appeal records. Disputes never own payment or settlement state.
CREATE TABLE crowd_submission_dispute (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    submission_id UUID NOT NULL,
    submission_revision INTEGER NOT NULL,
    appellant_party_id VARCHAR(160) NOT NULL,
    original_reviewer_party_id VARCHAR(160) NOT NULL,
    reason TEXT NOT NULL,
    evidence_document_ids JSONB NOT NULL,
    opened_at TIMESTAMPTZ NOT NULL,
    resolution_deadline TIMESTAMPTZ NOT NULL,
    status VARCHAR(24) NOT NULL,
    adjudicator_party_id VARCHAR(160),
    outcome VARCHAR(24),
    resolution_note TEXT,
    resolved_at TIMESTAMPTZ,
    CONSTRAINT pk_crowd_submission_dispute PRIMARY KEY (tenant_id, id),
    CONSTRAINT fk_crowd_submission_dispute_submission
        FOREIGN KEY (tenant_id, submission_id)
        REFERENCES crowd_submission (tenant_id, id),
    CONSTRAINT ck_crowd_submission_dispute_revision CHECK (submission_revision >= 1),
    CONSTRAINT ck_crowd_submission_dispute_evidence
        CHECK (jsonb_typeof(evidence_document_ids) = 'array'),
    CONSTRAINT ck_crowd_submission_dispute_deadline CHECK (resolution_deadline > opened_at),
    CONSTRAINT ck_crowd_submission_dispute_required_text
        CHECK (length(btrim(appellant_party_id)) > 0 AND length(btrim(original_reviewer_party_id)) > 0
            AND length(btrim(reason)) > 0),
    CONSTRAINT ck_crowd_submission_dispute_status
        CHECK (status IN ('OPEN', 'RESOLVED', 'WITHDRAWN')),
    CONSTRAINT ck_crowd_submission_dispute_resolution
        CHECK (
            (status = 'RESOLVED' AND adjudicator_party_id IS NOT NULL
                AND outcome IN ('UPHELD', 'OVERTURNED', 'REMANDED')
                AND length(btrim(resolution_note)) > 0 AND resolved_at IS NOT NULL
                AND adjudicator_party_id <> appellant_party_id
                AND adjudicator_party_id <> original_reviewer_party_id)
            OR
            (status <> 'RESOLVED' AND adjudicator_party_id IS NULL
                AND outcome IS NULL AND resolution_note IS NULL AND resolved_at IS NULL)
        )
);

CREATE UNIQUE INDEX uq_crowd_submission_dispute_active
    ON crowd_submission_dispute (tenant_id, submission_id)
    WHERE status = 'OPEN';
CREATE INDEX ix_crowd_submission_dispute_deadline
    ON crowd_submission_dispute (tenant_id, status, resolution_deadline);
CREATE INDEX ix_crowd_submission_dispute_submission_history
    ON crowd_submission_dispute (tenant_id, submission_id, opened_at DESC);

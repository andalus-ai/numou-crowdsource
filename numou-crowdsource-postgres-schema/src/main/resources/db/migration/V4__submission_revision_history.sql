-- Track submission attempts and preserve every reviewer decision as immutable history.
ALTER TABLE crowd_submission
    ADD COLUMN revision_number INTEGER NOT NULL DEFAULT 1,
    ADD CONSTRAINT ck_crowd_submission_revision CHECK (revision_number >= 1);

CREATE TABLE crowd_submission_review (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    submission_id UUID NOT NULL,
    revision_number INTEGER NOT NULL,
    decision VARCHAR(32) NOT NULL,
    feedback TEXT NOT NULL DEFAULT '',
    reviewer_party_id VARCHAR(160) NOT NULL,
    reviewed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_crowd_submission_review PRIMARY KEY (id),
    CONSTRAINT fk_crowd_submission_review_submission
        FOREIGN KEY (tenant_id, submission_id)
        REFERENCES crowd_submission (tenant_id, id),
    CONSTRAINT uq_crowd_submission_review_revision
        UNIQUE (tenant_id, submission_id, revision_number),
    CONSTRAINT ck_crowd_submission_review_revision CHECK (revision_number >= 1),
    CONSTRAINT ck_crowd_submission_review_decision
        CHECK (decision IN ('APPROVED', 'REJECTED', 'REVISION_REQUESTED'))
);
CREATE INDEX ix_crowd_submission_review_history
    ON crowd_submission_review (tenant_id, submission_id, revision_number);

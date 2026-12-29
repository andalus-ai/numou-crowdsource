-- Preserve participant evidence and response content for every submitted revision.
CREATE TABLE crowd_submission_revision (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    submission_id UUID NOT NULL,
    revision_number INTEGER NOT NULL,
    evidence_document_ids JSONB NOT NULL,
    response_text TEXT NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_crowd_submission_revision PRIMARY KEY (id),
    CONSTRAINT fk_crowd_submission_revision_submission
        FOREIGN KEY (tenant_id, submission_id)
        REFERENCES crowd_submission (tenant_id, id),
    CONSTRAINT uq_crowd_submission_revision_number
        UNIQUE (tenant_id, submission_id, revision_number),
    CONSTRAINT ck_crowd_submission_revision_number CHECK (revision_number >= 1),
    CONSTRAINT ck_crowd_submission_revision_content
        CHECK (jsonb_typeof(evidence_document_ids) = 'array'
            AND (jsonb_array_length(evidence_document_ids) > 0 OR length(btrim(response_text)) > 0))
);

CREATE INDEX ix_crowd_submission_revision_history
    ON crowd_submission_revision (tenant_id, submission_id, revision_number);

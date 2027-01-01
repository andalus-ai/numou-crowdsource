-- Keep the persisted lifecycle aligned with the domain's UNDER_REVIEW state.
ALTER TABLE crowd_submission_dispute
    DROP CONSTRAINT ck_crowd_submission_dispute_status;

ALTER TABLE crowd_submission_dispute
    ADD CONSTRAINT ck_crowd_submission_dispute_status
    CHECK (status IN ('OPEN', 'UNDER_REVIEW', 'RESOLVED', 'WITHDRAWN'));

DROP INDEX uq_crowd_submission_dispute_active;
CREATE UNIQUE INDEX uq_crowd_submission_dispute_active
    ON crowd_submission_dispute (tenant_id, submission_id)
    WHERE status IN ('OPEN', 'UNDER_REVIEW');

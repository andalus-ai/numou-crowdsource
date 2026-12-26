-- Preserve replay audit metadata while allowing an operator to restart a dead-letter delivery cycle.
ALTER TABLE crowd_outbox_event
    ADD COLUMN replay_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN last_replayed_at TIMESTAMPTZ,
    ADD COLUMN last_replayed_by VARCHAR(160);

ALTER TABLE crowd_outbox_event
    ADD CONSTRAINT ck_crowd_outbox_replay_count CHECK (replay_count >= 0),
    ADD CONSTRAINT ck_crowd_outbox_replay_audit_pair
        CHECK ((last_replayed_at IS NULL AND last_replayed_by IS NULL)
            OR (last_replayed_at IS NOT NULL AND last_replayed_by IS NOT NULL));

CREATE INDEX ix_crowd_outbox_dead_letter_queue
    ON crowd_outbox_event (tenant_id, dead_lettered_at DESC, id)
    WHERE dead_lettered_at IS NOT NULL AND published_at IS NULL;

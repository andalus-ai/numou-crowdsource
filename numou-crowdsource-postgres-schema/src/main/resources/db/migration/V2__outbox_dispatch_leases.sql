-- Durable worker leases allow multiple dispatchers to claim disjoint batches.
-- Expired leases are reclaimable; delivery remains at-least-once and consumers deduplicate by event ID.
ALTER TABLE crowd_outbox_event
    ADD COLUMN claimed_by VARCHAR(160),
    ADD COLUMN claimed_until TIMESTAMPTZ,
    ADD COLUMN dead_lettered_at TIMESTAMPTZ;

ALTER TABLE crowd_outbox_event
    ADD CONSTRAINT ck_crowd_outbox_lease_pair
    CHECK ((claimed_by IS NULL AND claimed_until IS NULL)
        OR (claimed_by IS NOT NULL AND claimed_until IS NOT NULL));

CREATE INDEX ix_crowd_outbox_lease_recovery
    ON crowd_outbox_event (claimed_until, available_at, occurred_at)
    WHERE published_at IS NULL AND dead_lettered_at IS NULL;

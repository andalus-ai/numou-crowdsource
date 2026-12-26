package tech.kayys.numou.crowdsource.adapter.postgres;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "crowd_outbox_event")
public class OutboxEventEntity {
    @Id
    @Column(nullable = false)
    public UUID id;

    @Column(name = "tenant_id", nullable = false)
    public UUID tenantId;

    @Column(name = "aggregate_type", nullable = false, length = 80)
    public String aggregateType;

    @Column(name = "aggregate_id", nullable = false)
    public UUID aggregateId;

    @Column(name = "event_type", nullable = false, length = 160)
    public String eventType;

    @Column(name = "event_version", nullable = false)
    public int eventVersion;

    @Column(name = "idempotency_key", nullable = false, length = 240)
    public String idempotencyKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    public Map<String, Object> payload;

    @Column(name = "occurred_at", nullable = false)
    public Instant occurredAt;

    @Column(name = "available_at", nullable = false)
    public Instant availableAt;

    @Column(name = "published_at")
    public Instant publishedAt;

    @Column(name = "attempt_count", nullable = false)
    public int attemptCount;

    @Column(name = "last_error", columnDefinition = "text")
    public String lastError;

    @Column(name = "claimed_by", length = 160)
    public String claimedBy;

    @Column(name = "claimed_until")
    public Instant claimedUntil;

    @Column(name = "dead_lettered_at")
    public Instant deadLetteredAt;

    @Column(name = "replay_count", nullable = false)
    public int replayCount;

    @Column(name = "last_replayed_at")
    public Instant lastReplayedAt;

    @Column(name = "last_replayed_by", length = 160)
    public String lastReplayedBy;
}

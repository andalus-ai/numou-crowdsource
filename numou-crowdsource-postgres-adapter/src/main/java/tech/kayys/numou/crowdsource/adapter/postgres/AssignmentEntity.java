package tech.kayys.numou.crowdsource.adapter.postgres;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import tech.kayys.numou.crowdsource.domain.AssignmentStatus;

@Entity
@Table(name = "crowd_task_assignment")
public class AssignmentEntity {
    @EmbeddedId public TenantScopedId key;
    @Column(name = "task_id", nullable = false) public UUID taskId;
    @Column(name = "participant_party_id", nullable = false, length = 160) public String participantPartyId;
    @Column(name = "idempotency_key", nullable = false, length = 200) public String idempotencyKey;
    @Column(name = "claimed_at", nullable = false) public Instant claimedAt;
    @Column(name = "expires_at", nullable = false) public Instant expiresAt;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) public AssignmentStatus status;
    @Column(name = "updated_at", nullable = false) public Instant updatedAt;
    @Version @Column(name = "row_version", nullable = false) public long rowVersion;
}
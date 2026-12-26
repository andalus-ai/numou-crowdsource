package tech.kayys.numou.crowdsource.domain;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A participant's capacity-consuming claim on one task. */
public record CrowdTaskAssignment(UUID id, TenantId tenantId, UUID taskId,
        String participantPartyId, String idempotencyKey, Instant claimedAt,
        Instant expiresAt, AssignmentStatus status, Instant updatedAt) {
    public CrowdTaskAssignment {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(taskId, "taskId");
        participantPartyId = required(participantPartyId, "participantPartyId");
        idempotencyKey = required(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(claimedAt, "claimedAt");
        Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(claimedAt)) throw new IllegalArgumentException("expiresAt must follow claimedAt");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (updatedAt.isBefore(claimedAt)) throw new IllegalArgumentException("updatedAt cannot precede claimedAt");
    }
    public CrowdTaskAssignment markSubmitted(Instant now) { return transition(AssignmentStatus.SUBMITTED, now, AssignmentStatus.CLAIMED); }
    public CrowdTaskAssignment complete(Instant now) { return transition(AssignmentStatus.COMPLETED, now, AssignmentStatus.SUBMITTED); }

    /** Releases an unsubmitted claim; repeated release is an idempotent no-op. */
    public CrowdTaskAssignment release(Instant now) {
        Objects.requireNonNull(now, "now");
        if (status == AssignmentStatus.RELEASED) return this;
        return transition(AssignmentStatus.RELEASED, now, AssignmentStatus.CLAIMED);
    }

    public CrowdTaskAssignment expire(Instant now) {
        Objects.requireNonNull(now, "now");
        if (now.isBefore(expiresAt)) throw new IllegalStateException("Assignment has not expired");
        return transition(AssignmentStatus.EXPIRED, now, AssignmentStatus.CLAIMED);
    }
    private CrowdTaskAssignment transition(AssignmentStatus next, Instant now, AssignmentStatus expected) {
        Objects.requireNonNull(now, "now");
        if (status != expected) throw new IllegalStateException("Cannot transition assignment from " + status + " to " + next);
        if (now.isBefore(updatedAt)) throw new IllegalArgumentException("Transition time cannot precede updatedAt");
        if (next == AssignmentStatus.SUBMITTED || next == AssignmentStatus.COMPLETED) {
            if (now.isAfter(expiresAt)) throw new IllegalStateException("Assignment has expired");
        }
        return new CrowdTaskAssignment(id, tenantId, taskId, participantPartyId, idempotencyKey,
                claimedAt, expiresAt, next, now);
    }
    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.trim();
    }
}

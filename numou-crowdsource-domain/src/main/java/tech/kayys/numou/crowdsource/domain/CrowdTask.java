package tech.kayys.numou.crowdsource.domain;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A unit of work. Reward policy is referenced; money and payout are owned by Finance. */
public record CrowdTask(UUID id, TenantId tenantId, UUID campaignId, String title,
        String description, int capacity, String rewardPolicyId, Instant opensAt,
        Instant closesAt, TaskStatus status) {
    public CrowdTask {
        Objects.requireNonNull(id, "id is required");
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(campaignId, "campaignId");
        title = required(title, "title");
        description = required(description, "description");
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        rewardPolicyId = required(rewardPolicyId, "rewardPolicyId");
        Objects.requireNonNull(opensAt, "opensAt is required");
        Objects.requireNonNull(closesAt, "closesAt is required");
        if (!closesAt.isAfter(opensAt)) throw new IllegalArgumentException("closesAt must be after opensAt");
        Objects.requireNonNull(status, "status is required");
    }
    public CrowdTask open() {
        if (status != TaskStatus.DRAFT && status != TaskStatus.PAUSED) throw new IllegalStateException("Task cannot be opened from " + status);
        return withStatus(TaskStatus.OPEN);
    }
    public CrowdTask pause() {
        if (status != TaskStatus.OPEN) throw new IllegalStateException("Only open tasks can be paused");
        return withStatus(TaskStatus.PAUSED);
    }
    public CrowdTask close() {
        if (status != TaskStatus.OPEN && status != TaskStatus.PAUSED) throw new IllegalStateException("Task cannot be closed from " + status);
        return withStatus(TaskStatus.CLOSED);
    }
    private CrowdTask withStatus(TaskStatus next) {
        return new CrowdTask(id, tenantId, campaignId, title, description, capacity, rewardPolicyId, opensAt, closesAt, next);
    }
    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.trim();
    }
}

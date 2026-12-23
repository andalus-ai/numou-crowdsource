package tech.kayys.numou.crowdsource.domain;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Tenant-owned campaign coordinating independently managed tasks. */
public record CrowdCampaign(UUID id, TenantId tenantId, String ownerPartyId, String title,
        String description, Instant startsAt, Instant endsAt, Instant createdAt,
        Instant updatedAt, CampaignStatus status) {
    public CrowdCampaign {
        Objects.requireNonNull(id, "id is required");
        Objects.requireNonNull(tenantId, "tenantId is required");
        ownerPartyId = required(ownerPartyId, "ownerPartyId");
        title = required(title, "title");
        description = required(description, "description");
        Objects.requireNonNull(startsAt, "startsAt is required");
        Objects.requireNonNull(endsAt, "endsAt is required");
        if (!endsAt.isAfter(startsAt)) throw new IllegalArgumentException("endsAt must be after startsAt");
        Objects.requireNonNull(createdAt, "createdAt is required");
        Objects.requireNonNull(updatedAt, "updatedAt is required");
        if (updatedAt.isBefore(createdAt)) throw new IllegalArgumentException("updatedAt cannot precede createdAt");
        Objects.requireNonNull(status, "status is required");
    }
    public CrowdCampaign publish(Instant now) {
        if (status != CampaignStatus.DRAFT) throw new IllegalStateException("Only draft campaigns can be published");
        return revise(CampaignStatus.PUBLISHED, now);
    }
    public CrowdCampaign pause(Instant now) {
        if (status != CampaignStatus.PUBLISHED) throw new IllegalStateException("Only published campaigns can be paused");
        return revise(CampaignStatus.PAUSED, now);
    }
    public CrowdCampaign resume(Instant now) {
        if (status != CampaignStatus.PAUSED) throw new IllegalStateException("Only paused campaigns can be resumed");
        return revise(CampaignStatus.PUBLISHED, now);
    }
    public CrowdCampaign complete(Instant now) {
        if (status != CampaignStatus.PUBLISHED && status != CampaignStatus.PAUSED)
            throw new IllegalStateException("Campaign cannot be completed from " + status);
        return revise(CampaignStatus.COMPLETED, now);
    }
    public CrowdCampaign cancel(Instant now) {
        if (status == CampaignStatus.COMPLETED || status == CampaignStatus.CANCELLED)
            throw new IllegalStateException("Campaign cannot be cancelled from " + status);
        return revise(CampaignStatus.CANCELLED, now);
    }
    private CrowdCampaign revise(CampaignStatus next, Instant now) {
        Objects.requireNonNull(now, "now is required");
        if (now.isBefore(updatedAt)) throw new IllegalArgumentException("Transition time cannot precede updatedAt");
        return new CrowdCampaign(id, tenantId, ownerPartyId, title, description, startsAt, endsAt, createdAt, now, next);
    }
    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.trim();
    }
}

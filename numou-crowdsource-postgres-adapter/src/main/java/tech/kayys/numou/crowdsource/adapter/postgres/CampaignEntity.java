package tech.kayys.numou.crowdsource.adapter.postgres;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import tech.kayys.numou.crowdsource.domain.CampaignStatus;

@Entity
@Table(name = "crowd_campaign")
public class CampaignEntity {
    @EmbeddedId
    public TenantScopedId key;

    @Column(name = "owner_party_id", nullable = false, length = 160)
    public String ownerPartyId;

    @Column(nullable = false, length = 240)
    public String title;

    @Column(nullable = false, columnDefinition = "text")
    public String description;

    @Column(name = "starts_at", nullable = false)
    public Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    public Instant endsAt;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    public CampaignStatus status;

    @Version
    @Column(name = "row_version", nullable = false)
    public long rowVersion;
}

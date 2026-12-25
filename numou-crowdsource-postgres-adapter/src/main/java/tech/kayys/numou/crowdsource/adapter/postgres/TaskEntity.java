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
import tech.kayys.numou.crowdsource.domain.TaskStatus;

@Entity
@Table(name = "crowd_task")
public class TaskEntity {
    @EmbeddedId
    public TenantScopedId key;

    @Column(name = "campaign_id", nullable = false)
    public UUID campaignId;

    @Column(nullable = false, length = 240)
    public String title;

    @Column(nullable = false, columnDefinition = "text")
    public String description;

    @Column(nullable = false)
    public int capacity;

    @Column(name = "reward_policy_id", nullable = false, length = 160)
    public String rewardPolicyId;

    @Column(name = "opens_at", nullable = false)
    public Instant opensAt;

    @Column(name = "closes_at", nullable = false)
    public Instant closesAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    public TaskStatus status;

    @Version
    @Column(name = "row_version", nullable = false)
    public long rowVersion;
}

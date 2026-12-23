package tech.kayys.numou.crowdsource.application;

import tech.kayys.numou.crowdsource.application.port.CampaignRepository;
import tech.kayys.numou.crowdsource.application.port.TenantContext;
import tech.kayys.numou.crowdsource.domain.CrowdCampaign;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Tenant-scoped campaign use cases. */
public final class CampaignApplicationService {
    private final CampaignRepository campaigns;
    private final TenantContext tenantContext;
    public CampaignApplicationService(CampaignRepository campaigns, TenantContext tenantContext) {
        this.campaigns = Objects.requireNonNull(campaigns);
        this.tenantContext = Objects.requireNonNull(tenantContext);
    }
    public CrowdCampaign publish(UUID id, Instant now) { return transition(id, now, Action.PUBLISH); }
    public CrowdCampaign pause(UUID id, Instant now) { return transition(id, now, Action.PAUSE); }
    public CrowdCampaign resume(UUID id, Instant now) { return transition(id, now, Action.RESUME); }
    private CrowdCampaign transition(UUID id, Instant now, Action action) {
        String tenant = tenantContext.requiredTenantId();
        CrowdCampaign current = campaigns.findByTenantAndId(tenant, id)
                .orElseThrow(() -> new IllegalArgumentException("Campaign not found"));
        CrowdCampaign changed = switch (action) {
            case PUBLISH -> current.publish(now);
            case PAUSE -> current.pause(now);
            case RESUME -> current.resume(now);
        };
        return campaigns.save(changed);
    }
    private enum Action { PUBLISH, PAUSE, RESUME }
}

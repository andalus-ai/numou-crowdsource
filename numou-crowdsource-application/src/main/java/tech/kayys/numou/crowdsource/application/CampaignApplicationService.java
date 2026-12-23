package tech.kayys.numou.crowdsource.application;

import tech.kayys.numou.crowdsource.application.port.CampaignRepository;
import tech.kayys.numou.crowdsource.domain.CrowdCampaign;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Tenant-scoped campaign use cases using the canonical Numou execution context. */
public final class CampaignApplicationService {
    private final CampaignRepository campaigns;
    private final ExecutionContextProvider executionContext;

    public CampaignApplicationService(CampaignRepository campaigns, ExecutionContextProvider executionContext) {
        this.campaigns = Objects.requireNonNull(campaigns);
        this.executionContext = Objects.requireNonNull(executionContext);
    }

    public CrowdCampaign publish(UUID id, Instant now) { return transition(id, now, Action.PUBLISH); }
    public CrowdCampaign pause(UUID id, Instant now) { return transition(id, now, Action.PAUSE); }
    public CrowdCampaign resume(UUID id, Instant now) { return transition(id, now, Action.RESUME); }

    private CrowdCampaign transition(UUID id, Instant now, Action action) {
        String tenant = executionContext.requireTenant().toString();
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

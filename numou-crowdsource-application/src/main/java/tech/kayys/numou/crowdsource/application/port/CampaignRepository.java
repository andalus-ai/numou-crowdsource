package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.domain.CrowdCampaign;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;

/** Reactive tenant-scoped persistence port using Foundation's canonical tenant identifier. */
public interface CampaignRepository {
    Uni<Optional<CrowdCampaign>> findByTenantAndId(TenantId tenantId, UUID campaignId);
    Uni<CrowdCampaign> save(CrowdCampaign campaign);
}

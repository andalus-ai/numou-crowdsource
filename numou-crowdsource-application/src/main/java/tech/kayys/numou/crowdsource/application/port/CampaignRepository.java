package tech.kayys.numou.crowdsource.application.port;
import tech.kayys.numou.crowdsource.domain.CrowdCampaign;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;
/** Tenant-scoped persistence port using Foundation's canonical tenant identifier. */
public interface CampaignRepository {
    Optional<CrowdCampaign> findByTenantAndId(TenantId tenantId, UUID campaignId);
    CrowdCampaign save(CrowdCampaign campaign);
}

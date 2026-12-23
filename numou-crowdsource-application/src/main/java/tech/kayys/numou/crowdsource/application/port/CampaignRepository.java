package tech.kayys.numou.crowdsource.application.port;
import tech.kayys.numou.crowdsource.domain.CrowdCampaign;
import java.util.Optional;
import java.util.UUID;
/** Tenant-scoped persistence port; implementations must include tenant predicates in SQL. */
public interface CampaignRepository {
    Optional<CrowdCampaign> findByTenantAndId(String tenantId, UUID campaignId);
    CrowdCampaign save(CrowdCampaign campaign);
}

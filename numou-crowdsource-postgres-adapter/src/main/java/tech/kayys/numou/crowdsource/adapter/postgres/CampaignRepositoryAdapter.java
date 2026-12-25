package tech.kayys.numou.crowdsource.adapter.postgres;

import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.CampaignRepository;
import tech.kayys.numou.crowdsource.domain.CrowdCampaign;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@ApplicationScoped
public class CampaignRepositoryAdapter implements CampaignRepository {
    private final CampaignPanacheRepository repository;

    public CampaignRepositoryAdapter(CampaignPanacheRepository repository) {
        this.repository = repository;
    }

    @Override
    public Uni<Optional<CrowdCampaign>> findByTenantAndId(TenantId tenantId, UUID campaignId) {
        return repository.findById(key(tenantId, campaignId))
                .onItem().transform(entity -> Optional.ofNullable(entity).map(CampaignRepositoryAdapter::toDomain));
    }

    @Override
    public Uni<CrowdCampaign> save(CrowdCampaign campaign) {
        TenantScopedId key = key(campaign.tenantId(), campaign.id());
        return repository.findById(key).onItem().transformToUni(entity -> {
            boolean insert = entity == null;
            if (insert) {
                entity = new CampaignEntity();
                entity.key = key;
            }
            entity.ownerPartyId = campaign.ownerPartyId();
            entity.title = campaign.title();
            entity.description = campaign.description();
            entity.startsAt = campaign.startsAt();
            entity.endsAt = campaign.endsAt();
            entity.createdAt = campaign.createdAt();
            entity.updatedAt = campaign.updatedAt();
            entity.status = campaign.status();
            if (insert) return repository.persist(entity).replaceWith(campaign);
            return Uni.createFrom().item(campaign);
        });
    }

    private static TenantScopedId key(TenantId tenantId, UUID id) {
        return new TenantScopedId(tenantId.value(), id);
    }

    private static CrowdCampaign toDomain(CampaignEntity entity) {
        return new CrowdCampaign(entity.key.id, TenantId.of(entity.key.tenantId), entity.ownerPartyId,
                entity.title, entity.description, entity.startsAt, entity.endsAt, entity.createdAt,
                entity.updatedAt, entity.status);
    }
}

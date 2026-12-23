package tech.kayys.numou.crowdsource.application;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.application.port.CampaignRepository;
import tech.kayys.numou.crowdsource.domain.CrowdCampaign;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.application.transaction.UnitOfWork;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Reactive tenant-scoped campaign use cases. */
public final class CampaignApplicationService {
    private final CampaignRepository campaigns;
    private final ExecutionContextProvider executionContext;
    private final UnitOfWork unitOfWork;

    public CampaignApplicationService(CampaignRepository campaigns,
            ExecutionContextProvider executionContext, UnitOfWork unitOfWork) {
        this.campaigns = Objects.requireNonNull(campaigns);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
    }

    public Uni<CrowdCampaign> publish(UUID id, Instant now) { return transition(id, now, Action.PUBLISH); }
    public Uni<CrowdCampaign> pause(UUID id, Instant now) { return transition(id, now, Action.PAUSE); }
    public Uni<CrowdCampaign> resume(UUID id, Instant now) { return transition(id, now, Action.RESUME); }

    private Uni<CrowdCampaign> transition(UUID id, Instant now, Action action) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(now, "now");
        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            var tenantId = executionContext.requireTenant();
            return campaigns.findByTenantAndId(tenantId, id)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Campaign not found")))
                    .onItem().transform(current -> switch (action) {
                        case PUBLISH -> current.publish(now);
                        case PAUSE -> current.pause(now);
                        case RESUME -> current.resume(now);
                    })
                    .onItem().transformToUni(campaigns::save);
        }));
    }

    private enum Action { PUBLISH, PAUSE, RESUME }
}

package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.domain.CrowdTask;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;

public interface TaskRepository {
    Uni<Optional<CrowdTask>> findByTenantAndId(TenantId tenantId, UUID taskId);
    Uni<CrowdTask> save(CrowdTask task);
    Uni<Long> countActiveAssignments(TenantId tenantId, UUID taskId);
}

package tech.kayys.numou.crowdsource.application.port;
import tech.kayys.numou.crowdsource.domain.CrowdTask;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;
public interface TaskRepository {
    Optional<CrowdTask> findByTenantAndId(TenantId tenantId, UUID taskId);
    CrowdTask save(CrowdTask task);
    long countActiveAssignments(TenantId tenantId, UUID taskId);
}

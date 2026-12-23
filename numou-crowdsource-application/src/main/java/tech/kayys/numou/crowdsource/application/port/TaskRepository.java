package tech.kayys.numou.crowdsource.application.port;
import tech.kayys.numou.crowdsource.domain.CrowdTask;
import java.util.Optional;
import java.util.UUID;
public interface TaskRepository {
    Optional<CrowdTask> findByTenantAndId(String tenantId, UUID taskId);
    CrowdTask save(CrowdTask task);
    long countActiveAssignments(String tenantId, UUID taskId);
}

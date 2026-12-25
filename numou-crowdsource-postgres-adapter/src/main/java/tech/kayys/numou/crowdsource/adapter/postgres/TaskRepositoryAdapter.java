package tech.kayys.numou.crowdsource.adapter.postgres;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.TaskRepository;
import tech.kayys.numou.crowdsource.domain.CrowdTask;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@ApplicationScoped
public class TaskRepositoryAdapter implements TaskRepository {
    private final TaskPanacheRepository repository;

    public TaskRepositoryAdapter(TaskPanacheRepository repository) {
        this.repository = repository;
    }

    @Override
    public Uni<Optional<CrowdTask>> findByTenantAndId(TenantId tenantId, UUID taskId) {
        return repository.findById(key(tenantId, taskId))
                .onItem().transform(entity -> Optional.ofNullable(entity).map(TaskRepositoryAdapter::toDomain));
    }

    @Override
    public Uni<CrowdTask> save(CrowdTask task) {
        TenantScopedId key = key(task.tenantId(), task.id());
        return repository.findById(key).onItem().transformToUni(entity -> {
            boolean insert = entity == null;
            if (insert) {
                entity = new TaskEntity();
                entity.key = key;
            }
            entity.campaignId = task.campaignId();
            entity.title = task.title();
            entity.description = task.description();
            entity.capacity = task.capacity();
            entity.rewardPolicyId = task.rewardPolicyId();
            entity.opensAt = task.opensAt();
            entity.closesAt = task.closesAt();
            entity.status = task.status();
            if (insert) return repository.persist(entity).replaceWith(task);
            return Uni.createFrom().item(task);
        });
    }

    @Override
    public Uni<Long> countActiveAssignments(TenantId tenantId, UUID taskId) {
        return Panache.getSession().onItem().transformToUni(session ->
                session.createNativeQuery("""
                        SELECT count(*) FROM crowd_task_assignment
                        WHERE tenant_id = :tenantId AND task_id = :taskId
                          AND status IN ('CLAIMED', 'SUBMITTED')
                        """, Long.class)
                        .setParameter("tenantId", tenantId.value())
                        .setParameter("taskId", taskId)
                        .getSingleResult());
    }

    private static TenantScopedId key(TenantId tenantId, UUID id) {
        return new TenantScopedId(tenantId.value(), id);
    }

    private static CrowdTask toDomain(TaskEntity entity) {
        return new CrowdTask(entity.key.id, TenantId.of(entity.key.tenantId), entity.campaignId,
                entity.title, entity.description, entity.capacity, entity.rewardPolicyId,
                entity.opensAt, entity.closesAt, entity.status);
    }
}

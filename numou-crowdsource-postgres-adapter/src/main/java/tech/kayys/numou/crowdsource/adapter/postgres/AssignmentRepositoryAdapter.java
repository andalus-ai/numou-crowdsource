package tech.kayys.numou.crowdsource.adapter.postgres;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.LockMode;
import tech.kayys.numou.crowdsource.application.port.AssignmentRepository;
import tech.kayys.numou.crowdsource.domain.AssignmentStatus;
import tech.kayys.numou.crowdsource.domain.CrowdTaskAssignment;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/** PostgreSQL assignment adapter. claimAtomically must be called inside Foundation UnitOfWork. */
@ApplicationScoped
public class AssignmentRepositoryAdapter implements AssignmentRepository {
    private final AssignmentPanacheRepository assignments;

    public AssignmentRepositoryAdapter(AssignmentPanacheRepository assignments) {
        this.assignments = assignments;
    }

    @Override
    public Uni<Optional<CrowdTaskAssignment>> findByTenantAndId(TenantId tenantId, UUID assignmentId) {
        return assignments.findById(key(tenantId, assignmentId))
                .onItem().transform(entity -> Optional.ofNullable(entity).map(AssignmentRepositoryAdapter::toDomain));
    }

    @Override
    public Uni<Optional<CrowdTaskAssignment>> findForUpdateByTenantAndId(TenantId tenantId, UUID assignmentId) {
        return Panache.getSession().onItem().transformToUni(session ->
                session.find(AssignmentEntity.class, key(tenantId, assignmentId), LockMode.PESSIMISTIC_WRITE))
                .onItem().transform(entity -> Optional.ofNullable(entity).map(AssignmentRepositoryAdapter::toDomain));
    }

    @Override
    public Uni<Optional<CrowdTaskAssignment>> findActiveByTenantTaskAndParticipant(
            TenantId tenantId, UUID taskId, String participantPartyId) {
        return assignments.find(
                "key.tenantId = ?1 and taskId = ?2 and participantPartyId = ?3 and status in (?4, ?5)",
                tenantId.value(), taskId, participantPartyId, AssignmentStatus.CLAIMED, AssignmentStatus.SUBMITTED)
                .firstResult()
                .onItem().transform(entity -> Optional.ofNullable(entity).map(AssignmentRepositoryAdapter::toDomain));
    }

    @Override
    public Uni<CrowdTaskAssignment> claimAtomically(CrowdTaskAssignment proposed, int taskCapacity) {
        if (taskCapacity < 1) {
            return Uni.createFrom().failure(new IllegalArgumentException("taskCapacity must be positive"));
        }
        TenantScopedId taskKey = key(proposed.tenantId(), proposed.taskId());
        return Panache.getSession().onItem().transformToUni(session ->
                session.createNativeQuery(
                        "SELECT CASE WHEN pg_advisory_xact_lock(hashtext(:tenantId), hashtext(:idempotencyKey)) IS NULL THEN 1 ELSE 1 END",
                        Integer.class)
                        .setParameter("tenantId", proposed.tenantId().value().toString())
                        .setParameter("idempotencyKey", proposed.idempotencyKey())
                        .getSingleResult()
                        .onItem().transformToUni(ignored -> session.find(TaskEntity.class, taskKey, LockMode.PESSIMISTIC_WRITE))
                        .onItem().transformToUni(task -> {
                            if (task == null) return Uni.createFrom().failure(new IllegalStateException("Task does not exist in tenant"));
                            return findByIdempotency(proposed).onItem().transformToUni(existing -> {
                                if (existing != null) {
                                    if (!existing.taskId.equals(proposed.taskId())
                                            || !existing.participantPartyId.equals(proposed.participantPartyId())) {
                                        return Uni.createFrom().failure(new IllegalStateException(
                                                "Idempotency key was already used for a different claim"));
                                    }
                                    return Uni.createFrom().item(toDomain(existing));
                                }
                                if (task.capacity != taskCapacity) return Uni.createFrom().failure(
                                        new IllegalStateException("Task capacity does not match persisted task"));
                                return assignments.count(
                                        "key.tenantId = ?1 and taskId = ?2 and status in (?3, ?4)",
                                        proposed.tenantId().value(), proposed.taskId(),
                                        AssignmentStatus.CLAIMED, AssignmentStatus.SUBMITTED)
                                        .onItem().transformToUni(activeCount -> {
                                            if (activeCount >= taskCapacity) return Uni.createFrom().failure(
                                                    new IllegalStateException("Task capacity exhausted"));
                                            return findByActiveParticipant(proposed).onItem().transformToUni(active -> {
                                                if (active != null) return Uni.createFrom().failure(
                                                        new IllegalStateException("Participant already has an active assignment for this task"));
                                                return assignments.persist(fromDomain(proposed)).replaceWith(proposed);
                                            });
                                        });
                            });
                        }));
    }

    @Override
    public Uni<CrowdTaskAssignment> save(CrowdTaskAssignment assignment) {
        TenantScopedId id = key(assignment.tenantId(), assignment.id());
        return assignments.findById(id).onItem().transformToUni(existing -> {
            if (existing == null) {
                return assignments.persist(fromDomain(assignment)).replaceWith(assignment);
            }
            existing.taskId = assignment.taskId();
            existing.participantPartyId = assignment.participantPartyId();
            existing.idempotencyKey = assignment.idempotencyKey();
            existing.claimedAt = assignment.claimedAt();
            existing.expiresAt = assignment.expiresAt();
            existing.status = assignment.status();
            existing.updatedAt = assignment.updatedAt();
            return Uni.createFrom().item(assignment);
        });
    }

    @Override
    public Uni<List<CrowdTaskAssignment>> findExpiredClaims(TenantId tenantId, Instant now, int limit) {
        if (limit < 1 || limit > 500)
            return Uni.createFrom().failure(new IllegalArgumentException("limit must be between 1 and 500"));
        String sql = """
                SELECT *
                  FROM crowd_task_assignment
                 WHERE tenant_id = :tenantId
                   AND status = 'CLAIMED'
                   AND expires_at <= :now
                 ORDER BY expires_at, id
                 LIMIT :batchLimit
                 FOR UPDATE SKIP LOCKED
                """;
        return Panache.getSession().onItem().transformToUni(session ->
                session.createNativeQuery(sql, AssignmentEntity.class)
                        .setParameter("tenantId", tenantId.value())
                        .setParameter("now", now)
                        .setParameter("batchLimit", limit)
                        .getResultList())
                .onItem().transform(rows -> rows.stream()
                        .map(AssignmentRepositoryAdapter::toDomain).toList());
    }

    private Uni<AssignmentEntity> findByIdempotency(CrowdTaskAssignment proposed) {
        return assignments.find("key.tenantId = ?1 and idempotencyKey = ?2",
                proposed.tenantId().value(), proposed.idempotencyKey()).firstResult();
    }

    private Uni<AssignmentEntity> findByActiveParticipant(CrowdTaskAssignment proposed) {
        return assignments.find(
                "key.tenantId = ?1 and taskId = ?2 and participantPartyId = ?3 and status in (?4, ?5)",
                proposed.tenantId().value(), proposed.taskId(), proposed.participantPartyId(),
                AssignmentStatus.CLAIMED, AssignmentStatus.SUBMITTED).firstResult();
    }

    private static AssignmentEntity fromDomain(CrowdTaskAssignment value) {
        AssignmentEntity entity = new AssignmentEntity();
        entity.key = key(value.tenantId(), value.id());
        entity.taskId = value.taskId();
        entity.participantPartyId = value.participantPartyId();
        entity.idempotencyKey = value.idempotencyKey();
        entity.claimedAt = value.claimedAt();
        entity.expiresAt = value.expiresAt();
        entity.status = value.status();
        entity.updatedAt = value.updatedAt();
        return entity;
    }

    private static TenantScopedId key(TenantId tenantId, UUID id) {
        return new TenantScopedId(tenantId.value(), id);
    }

    private static CrowdTaskAssignment toDomain(AssignmentEntity entity) {
        return new CrowdTaskAssignment(entity.key.id, TenantId.of(entity.key.tenantId), entity.taskId,
                entity.participantPartyId, entity.idempotencyKey, entity.claimedAt, entity.expiresAt,
                entity.status, entity.updatedAt);
    }
}
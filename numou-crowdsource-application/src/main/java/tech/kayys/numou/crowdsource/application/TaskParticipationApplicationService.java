package tech.kayys.numou.crowdsource.application;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.application.port.*;
import tech.kayys.numou.crowdsource.domain.*;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.application.transaction.UnitOfWork;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Reactive participant-facing task claim and release boundary. */
public final class TaskParticipationApplicationService {
    private final TaskRepository tasks;
    private final AssignmentRepository assignments;
    private final ExecutionContextProvider executionContext;
    private final ParticipantContext participants;
    private final UnitOfWork unitOfWork;

    public TaskParticipationApplicationService(TaskRepository tasks, AssignmentRepository assignments,
            ExecutionContextProvider executionContext, ParticipantContext participants, UnitOfWork unitOfWork) {
        this.tasks = Objects.requireNonNull(tasks);
        this.assignments = Objects.requireNonNull(assignments);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.participants = Objects.requireNonNull(participants);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
    }

    public Uni<CrowdTaskAssignment> claim(UUID taskId, String idempotencyKey,
            Instant now, Instant assignmentExpiry) {
        Objects.requireNonNull(taskId, "taskId");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(assignmentExpiry, "assignmentExpiry");
        if (idempotencyKey == null || idempotencyKey.isBlank())
            throw new IllegalArgumentException("idempotencyKey is required");

        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            var tenantId = executionContext.requireTenant();
            String participant = participants.requiredParticipantPartyId();
            return tasks.findByTenantAndId(tenantId, taskId)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Task not found")))
                    .onItem().transformToUni(task -> {
                        if (task.status() != TaskStatus.OPEN)
                            return Uni.createFrom().failure(new IllegalStateException("Task is not open"));
                        if (now.isBefore(task.opensAt()) || !now.isBefore(task.closesAt()))
                            return Uni.createFrom().failure(new IllegalStateException("Task is outside its participation window"));
                        if (!assignmentExpiry.isAfter(now) || assignmentExpiry.isAfter(task.closesAt()))
                            return Uni.createFrom().failure(new IllegalArgumentException(
                                    "Assignment expiry must be after now and no later than task close"));
                        return assignments.findActiveByTenantTaskAndParticipant(tenantId, taskId, participant)
                                .onItem().transformToUni(active -> {
                                    if (active.isPresent()) {
                                        CrowdTaskAssignment existing = active.get();
                                        if (existing.idempotencyKey().equals(idempotencyKey))
                                            return Uni.createFrom().item(existing);
                                        return Uni.createFrom().failure(new IllegalStateException(
                                                "Participant already has an active assignment for this task"));
                                    }
                                    CrowdTaskAssignment proposed = new CrowdTaskAssignment(UUID.randomUUID(),
                                            tenantId, taskId, participant, idempotencyKey, now, assignmentExpiry,
                                            AssignmentStatus.CLAIMED, now);
                                    return assignments.claimAtomically(proposed, task.capacity());
                                });
                    });
        }));
    }

    /**
     * Releases only the authenticated participant's unsubmitted claim.
     * The row lock serializes release against submission and expiry transitions.
     */
    public Uni<CrowdTaskAssignment> release(UUID assignmentId, Instant now) {
        Objects.requireNonNull(assignmentId, "assignmentId");
        Objects.requireNonNull(now, "now");
        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            var tenantId = executionContext.requireTenant();
            String participant = participants.requiredParticipantPartyId();
            return assignments.findForUpdateByTenantAndId(tenantId, assignmentId)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Assignment not found")))
                    .onItem().transformToUni(assignment -> {
                        if (!assignment.participantPartyId().equals(participant))
                            return Uni.createFrom().failure(new SecurityException(
                                    "Assignment does not belong to the authenticated participant"));
                        if (assignment.status() == AssignmentStatus.RELEASED)
                            return Uni.createFrom().item(assignment);
                        try {
                            CrowdTaskAssignment released = assignment.release(now);
                            return assignments.save(released);
                        } catch (RuntimeException failure) {
                            return Uni.createFrom().failure(failure);
                        }
                    });
        }));
    }
}

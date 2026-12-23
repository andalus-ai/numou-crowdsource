package tech.kayys.numou.crowdsource.application;

import tech.kayys.numou.crowdsource.application.port.*;
import tech.kayys.numou.crowdsource.domain.*;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Participant-facing task discovery/claim application boundary. */
public final class TaskParticipationApplicationService {
    private final TaskRepository tasks;
    private final AssignmentRepository assignments;
    private final ExecutionContextProvider executionContext;
    private final ParticipantContext participants;

    public TaskParticipationApplicationService(TaskRepository tasks, AssignmentRepository assignments,
            ExecutionContextProvider executionContext, ParticipantContext participants) {
        this.tasks = Objects.requireNonNull(tasks);
        this.assignments = Objects.requireNonNull(assignments);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.participants = Objects.requireNonNull(participants);
    }

    public CrowdTaskAssignment claim(UUID taskId, String idempotencyKey, Instant now, Instant assignmentExpiry) {
        Objects.requireNonNull(taskId, "taskId");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(assignmentExpiry, "assignmentExpiry");
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new IllegalArgumentException("idempotencyKey is required");
        String tenant = executionContext.requireTenant().toString();
        String participant = participants.requiredParticipantPartyId();
        CrowdTask task = tasks.findByTenantAndId(tenant, taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));
        if (task.status() != TaskStatus.OPEN) throw new IllegalStateException("Task is not open");
        if (now.isBefore(task.opensAt()) || !now.isBefore(task.closesAt()))
            throw new IllegalStateException("Task is outside its participation window");
        if (!assignmentExpiry.isAfter(now) || assignmentExpiry.isAfter(task.closesAt()))
            throw new IllegalArgumentException("Assignment expiry must be after now and no later than task close");
        var active = assignments.findActiveByTenantTaskAndParticipant(tenant, taskId, participant);
        if (active.isPresent()) {
            if (active.get().idempotencyKey().equals(idempotencyKey)) return active.get();
            throw new IllegalStateException("Participant already has an active assignment for this task");
        }
        CrowdTaskAssignment proposed = new CrowdTaskAssignment(UUID.randomUUID(), tenant, taskId,
                participant, idempotencyKey, now, assignmentExpiry, AssignmentStatus.CLAIMED, now);
        return assignments.claimAtomically(proposed, task.capacity());
    }
}

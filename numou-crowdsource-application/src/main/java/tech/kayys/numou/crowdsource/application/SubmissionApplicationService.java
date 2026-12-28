package tech.kayys.numou.crowdsource.application;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.application.port.*;
import tech.kayys.numou.crowdsource.domain.*;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.application.transaction.UnitOfWork;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Reactive submission/review use cases; approval emits Finance-facing eligibility. */
public final class SubmissionApplicationService {
    private final TaskRepository tasks;
    private final AssignmentRepository assignments;
    private final SubmissionRepository submissions;
    private final ExecutionContextProvider executionContext;
    private final ParticipantContext participants;
    private final ReviewerContext reviewers;
    private final RewardEligibilityOutbox rewardOutbox;
    private final UnitOfWork unitOfWork;

    public SubmissionApplicationService(TaskRepository tasks, AssignmentRepository assignments,
            SubmissionRepository submissions, ExecutionContextProvider executionContext,
            ParticipantContext participants, ReviewerContext reviewers,
            RewardEligibilityOutbox rewardOutbox, UnitOfWork unitOfWork) {
        this.tasks = Objects.requireNonNull(tasks);
        this.assignments = Objects.requireNonNull(assignments);
        this.submissions = Objects.requireNonNull(submissions);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.participants = Objects.requireNonNull(participants);
        this.reviewers = Objects.requireNonNull(reviewers);
        this.rewardOutbox = Objects.requireNonNull(rewardOutbox);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
    }

    public Uni<CrowdSubmission> submit(UUID assignmentId, List<String> evidenceDocumentIds,
            String responseText, Instant now) {
        Objects.requireNonNull(assignmentId, "assignmentId");
        Objects.requireNonNull(evidenceDocumentIds, "evidenceDocumentIds");
        Objects.requireNonNull(now, "now");
        List<String> evidence = List.copyOf(evidenceDocumentIds);
        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            var tenantId = executionContext.requireTenant();
            String participant = participants.requiredParticipantPartyId();
            return assignments.findByTenantAndId(tenantId, assignmentId)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Assignment not found")))
                    .onItem().transformToUni(assignment -> {
                        if (!assignment.participantPartyId().equals(participant))
                            return Uni.createFrom().failure(new SecurityException(
                                    "Assignment does not belong to the authenticated participant"));
                        return tasks.findByTenantAndId(tenantId, assignment.taskId())
                                .onItem().transform(optional -> optional.orElseThrow(
                                        () -> new IllegalArgumentException("Task not found")))
                                .onItem().transformToUni(task -> {
                                    if (task.status() != TaskStatus.OPEN)
                                        return Uni.createFrom().failure(new IllegalStateException("Task is not open for submissions"));
                                    if (!now.isBefore(task.closesAt()))
                                        return Uni.createFrom().failure(new IllegalStateException("Task submission deadline has passed"));
                                    CrowdTaskAssignment submitted = assignment.markSubmitted(now);
                                    CrowdSubmission submission = new CrowdSubmission(UUID.randomUUID(), tenantId,
                                            task.id(), participant, evidence, responseText, now, now,
                                            SubmissionStatus.SUBMITTED, null, null, 1);
                                    return assignments.save(submitted)
                                            .onItem().transformToUni(ignored -> submissions.save(submission));
                                });
                    });
        }));
    }

    /** Resubmits the same submission after reviewer feedback; history remains append-only. */
    public Uni<CrowdSubmission> resubmit(UUID submissionId, List<String> replacementEvidenceDocumentIds,
            String replacementResponseText, Instant now) {
        Objects.requireNonNull(submissionId, "submissionId");
        Objects.requireNonNull(replacementEvidenceDocumentIds, "replacementEvidenceDocumentIds");
        Objects.requireNonNull(now, "now");
        List<String> evidence = List.copyOf(replacementEvidenceDocumentIds);
        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            var tenantId = executionContext.requireTenant();
            String participant = participants.requiredParticipantPartyId();
            return submissions.findForReviewByTenantAndId(tenantId, submissionId)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Submission not found")))
                    .onItem().transformToUni(current -> {
                        if (!current.participantPartyId().equals(participant))
                            return Uni.createFrom().failure(new SecurityException(
                                    "Submission does not belong to the authenticated participant"));
                        return tasks.findByTenantAndId(tenantId, current.taskId())
                                .onItem().transform(optional -> optional.orElseThrow(
                                        () -> new IllegalArgumentException("Task not found")))
                                .onItem().transformToUni(task -> {
                                    if (task.status() != TaskStatus.OPEN)
                                        return Uni.createFrom().failure(new IllegalStateException("Task is not open for resubmissions"));
                                    if (!now.isBefore(task.closesAt()))
                                        return Uni.createFrom().failure(new IllegalStateException("Task resubmission deadline has passed"));
                                    try {
                                        return submissions.save(current.resubmit(evidence, replacementResponseText, now));
                                    } catch (RuntimeException failure) {
                                        return Uni.createFrom().failure(failure);
                                    }
                                });
                    });
        }));
    }

    public Uni<CrowdSubmission> review(UUID submissionId, SubmissionStatus decision,
            String note, Instant now) {
        Objects.requireNonNull(submissionId, "submissionId");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(now, "now");
        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            String reviewerPartyId = reviewers.requiredReviewerPartyId();
            var tenantId = executionContext.requireTenant();
            return submissions.findForReviewByTenantAndId(tenantId, submissionId)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Submission not found")))
                    .onItem().transformToUni(current -> {
                        CrowdSubmission reviewed;
                        try {
                            reviewed = current.review(decision, note, reviewerPartyId, now);
                        } catch (RuntimeException failure) {
                            return Uni.createFrom().failure(failure);
                        }
                        CrowdSubmissionReview history = new CrowdSubmissionReview(UUID.randomUUID(),
                                tenantId, current.id(), current.revisionNumber(), decision, note,
                                reviewerPartyId, now);
                        return tasks.findByTenantAndId(tenantId, current.taskId())
                                .onItem().transform(optional -> optional.orElseThrow(
                                        () -> new IllegalArgumentException("Task not found")))
                                .onItem().transformToUni(task -> {
                                    Uni<Void> completeAssignment;
                                    if (decision == SubmissionStatus.APPROVED) {
                                        completeAssignment = assignments.findActiveByTenantTaskAndParticipant(
                                                tenantId, current.taskId(), current.participantPartyId())
                                                .onItem().transform(optional -> optional.orElseThrow(
                                                        () -> new IllegalStateException(
                                                                "Active assignment not found for approved submission")))
                                                .onItem().transformToUni(assignment -> assignments.save(assignment.complete(now)))
                                                .replaceWithVoid();
                                    } else {
                                        completeAssignment = Uni.createFrom().voidItem();
                                    }
                                    return completeAssignment
                                            .onItem().transformToUni(ignored -> submissions.appendReviewHistory(history))
                                            .onItem().transformToUni(ignored -> submissions.save(reviewed))
                                            .onItem().transformToUni(saved -> {
                                                if (decision != SubmissionStatus.APPROVED)
                                                    return Uni.createFrom().item(saved);
                                                return rewardOutbox.appendApprovedSubmission(tenantId, saved.id(),
                                                        task.id(), saved.participantPartyId(), task.rewardPolicyId(), now)
                                                        .replaceWith(saved);
                                            });
                                });
                    });
        }));
    }
}

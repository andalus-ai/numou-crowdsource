package tech.kayys.numou.crowdsource.application;

import tech.kayys.numou.crowdsource.application.port.*;
import tech.kayys.numou.crowdsource.domain.*;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Submission and review use cases; approval emits a Finance-facing eligibility event. */
public final class SubmissionApplicationService {
    private final TaskRepository tasks;
    private final AssignmentRepository assignments;
    private final SubmissionRepository submissions;
    private final ExecutionContextProvider executionContext;
    private final ParticipantContext participants;
    private final ReviewerContext reviewers;
    private final RewardEligibilityOutbox rewardOutbox;
    private final TransactionBoundary transactions;

    public SubmissionApplicationService(TaskRepository tasks, AssignmentRepository assignments,
            SubmissionRepository submissions, ExecutionContextProvider executionContext,
            ParticipantContext participants, ReviewerContext reviewers,
            RewardEligibilityOutbox rewardOutbox, TransactionBoundary transactions) {
        this.tasks = Objects.requireNonNull(tasks);
        this.assignments = Objects.requireNonNull(assignments);
        this.submissions = Objects.requireNonNull(submissions);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.participants = Objects.requireNonNull(participants);
        this.reviewers = Objects.requireNonNull(reviewers);
        this.rewardOutbox = Objects.requireNonNull(rewardOutbox);
        this.transactions = Objects.requireNonNull(transactions);
    }

    public CrowdSubmission submit(UUID assignmentId, List<String> evidenceDocumentIds,
            String responseText, Instant now) {
        return transactions.required(() -> submitInTransaction(assignmentId, evidenceDocumentIds, responseText, now));
    }

    private CrowdSubmission submitInTransaction(UUID assignmentId, List<String> evidenceDocumentIds,
            String responseText, Instant now) {
        String tenant = executionContext.requireTenant().toString();
        String participant = participants.requiredParticipantPartyId();
        CrowdTaskAssignment assignment = assignments.findByTenantAndId(tenant, assignmentId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment not found"));
        if (!assignment.participantPartyId().equals(participant))
            throw new SecurityException("Assignment does not belong to the authenticated participant");
        CrowdTask task = tasks.findByTenantAndId(tenant, assignment.taskId())
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));
        CrowdTaskAssignment submitted = assignment.markSubmitted(now);
        CrowdSubmission submission = new CrowdSubmission(UUID.randomUUID(), tenant, task.id(), participant,
                evidenceDocumentIds, responseText, now, now, SubmissionStatus.SUBMITTED, null, null);
        assignments.save(submitted);
        return submissions.save(submission);
    }

    public CrowdSubmission review(UUID submissionId, SubmissionStatus decision,
            String note, Instant now) {
        return transactions.required(() -> reviewInTransaction(submissionId, decision, note, now));
    }

    private CrowdSubmission reviewInTransaction(UUID submissionId, SubmissionStatus decision,
            String note, Instant now) {
        String reviewerPartyId = reviewers.requiredReviewerPartyId();
        String tenant = executionContext.requireTenant().toString();
        CrowdSubmission current = submissions.findByTenantAndId(tenant, submissionId)
                .orElseThrow(() -> new IllegalArgumentException("Submission not found"));
        CrowdSubmission reviewed = current.review(decision, note, reviewerPartyId, now);
        CrowdTask task = tasks.findByTenantAndId(tenant, current.taskId())
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));
        if (decision == SubmissionStatus.APPROVED) {
            CrowdTaskAssignment assignment = assignments.findActiveByTenantTaskAndParticipant(
                    tenant, current.taskId(), current.participantPartyId())
                    .orElseThrow(() -> new IllegalStateException("Active assignment not found for approved submission"));
            assignments.save(assignment.complete(now));
        }
        CrowdSubmission saved = submissions.save(reviewed);
        if (decision == SubmissionStatus.APPROVED) {
            rewardOutbox.appendApprovedSubmission(tenant, saved.id(), task.id(),
                    saved.participantPartyId(), task.rewardPolicyId(), now);
        }
        return saved;
    }
}

package tech.kayys.numou.crowdsource.application;

import io.smallrye.mutiny.Uni;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.*;
import tech.kayys.numou.crowdsource.domain.*;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.application.transaction.UnitOfWork;

/** Participant appeals and independent adjudication; Finance settlement remains external. */
public final class DisputeApplicationService {
    private final DisputeRepository disputes;
    private final ExecutionContextProvider executionContext;
    private final ParticipantContext participants;
    private final DisputeAdjudicatorContext adjudicators;
    private final DisputePolicy policy;
    private final DisputeResolutionOutbox outbox;
    private final UnitOfWork unitOfWork;

    public DisputeApplicationService(DisputeRepository disputes, ExecutionContextProvider executionContext,
            ParticipantContext participants, DisputeAdjudicatorContext adjudicators,
            DisputePolicy policy, DisputeResolutionOutbox outbox, UnitOfWork unitOfWork) {
        this.disputes = Objects.requireNonNull(disputes);
        this.executionContext = Objects.requireNonNull(executionContext);
        this.participants = Objects.requireNonNull(participants);
        this.adjudicators = Objects.requireNonNull(adjudicators);
        this.policy = Objects.requireNonNull(policy);
        this.outbox = Objects.requireNonNull(outbox);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
    }

    public Uni<CrowdSubmissionDispute> open(UUID submissionId, String reason,
            List<String> evidenceDocumentIds, Instant now) {
        Objects.requireNonNull(submissionId);
        Objects.requireNonNull(now);
        List<String> evidence = List.copyOf(Objects.requireNonNull(evidenceDocumentIds));
        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            var tenant = executionContext.requireTenant();
            String appellant = participants.requiredParticipantPartyId();
            return disputes.lockSubmission(tenant, submissionId)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Submission not found")))
                    .onItem().transformToUni(submission -> {
                        if (!submission.participantPartyId().equals(appellant))
                            return Uni.createFrom().failure(new SecurityException("Only the submitting participant may appeal"));
                        if (submission.status() != SubmissionStatus.REJECTED)
                            return Uni.createFrom().failure(new IllegalStateException("Only rejected submissions may be appealed"));
                        if (now.isBefore(submission.updatedAt()))
                            return Uni.createFrom().failure(new IllegalArgumentException("Appeal time precedes rejection"));
                        Instant appealDeadline = Objects.requireNonNull(policy.appealDeadline(submission), "appealDeadline");
                        if (now.isAfter(appealDeadline))
                            return Uni.createFrom().failure(new IllegalStateException("Appeal filing deadline has passed"));
                        return disputes.findOpenBySubmission(tenant, submissionId)
                                .onItem().transformToUni(existing -> {
                                    if (existing.isPresent())
                                        return Uni.createFrom().failure(new IllegalStateException("An active dispute already exists"));
                                    Instant deadline = Objects.requireNonNull(
                                            policy.resolutionDeadline(submission, now), "resolutionDeadline");
                                    var dispute = CrowdSubmissionDispute.open(UUID.randomUUID(), tenant,
                                            submissionId, submission.revisionNumber(), appellant,
                                            submission.reviewerPartyId(), reason, evidence, now, deadline);
                                    return disputes.save(dispute)
                                            .onItem().transformToUni(saved -> outbox.appendOpened(saved, now).replaceWith(saved));
                                });
                    });
        }));
    }

    /** The appellant may withdraw only while the dispute is still unassigned. */
    public Uni<CrowdSubmissionDispute> withdraw(UUID disputeId, Instant now) {
        Objects.requireNonNull(disputeId);
        Objects.requireNonNull(now);
        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            var tenant = executionContext.requireTenant();
            String appellant = participants.requiredParticipantPartyId();
            return disputes.lockDispute(tenant, disputeId)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Dispute not found")))
                    .onItem().transformToUni(current -> {
                        CrowdSubmissionDispute withdrawn = current.withdraw(appellant);
                        return disputes.save(withdrawn).onItem().transformToUni(saved ->
                                outbox.appendWithdrawn(saved, appellant, now).replaceWith(saved));
                    });
        }));
    }

    public Uni<CrowdSubmissionDispute> resolve(UUID disputeId, DisputeOutcome outcome,
            String resolutionNote, Instant now) {
        Objects.requireNonNull(disputeId);
        Objects.requireNonNull(outcome);
        Objects.requireNonNull(now);
        return unitOfWork.execute(() -> Uni.createFrom().deferred(() -> {
            var tenant = executionContext.requireTenant();
            String adjudicator = adjudicators.requiredAdjudicatorPartyId();
            return disputes.lockDispute(tenant, disputeId)
                    .onItem().transform(optional -> optional.orElseThrow(
                            () -> new IllegalArgumentException("Dispute not found")))
                    .onItem().transformToUni(current -> {
                        CrowdSubmissionDispute resolved;
                        try {
                            resolved = current.resolve(adjudicator, outcome, resolutionNote, now);
                        } catch (RuntimeException failure) {
                            return Uni.createFrom().failure(failure);
                        }
                        return disputes.save(resolved)
                                .onItem().transformToUni(saved -> outbox.appendResolved(saved, now).replaceWith(saved));
                    });
        }));
    }
}

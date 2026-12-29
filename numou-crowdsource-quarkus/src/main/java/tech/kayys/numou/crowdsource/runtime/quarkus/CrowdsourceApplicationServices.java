package tech.kayys.numou.crowdsource.runtime.quarkus;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import tech.kayys.numou.crowdsource.application.CampaignApplicationService;
import tech.kayys.numou.crowdsource.application.DisputeApplicationService;
import tech.kayys.numou.crowdsource.application.OutboxDispatchService;
import tech.kayys.numou.crowdsource.application.OutboxDeadLetterApplicationService;
import tech.kayys.numou.crowdsource.application.AssignmentExpiryApplicationService;
import tech.kayys.numou.crowdsource.application.SubmissionApplicationService;
import tech.kayys.numou.crowdsource.application.TaskParticipationApplicationService;
import tech.kayys.numou.crowdsource.application.port.AssignmentRepository;
import tech.kayys.numou.crowdsource.application.port.DisputeAdjudicatorContext;
import tech.kayys.numou.crowdsource.application.port.DisputePolicy;
import tech.kayys.numou.crowdsource.application.port.DisputeRepository;
import tech.kayys.numou.crowdsource.application.port.DisputeResolutionOutbox;
import tech.kayys.numou.crowdsource.application.port.CampaignRepository;
import tech.kayys.numou.crowdsource.application.port.OutboxDeadLetterRepository;
import tech.kayys.numou.crowdsource.application.port.OutboxOperationsAuthorization;
import tech.kayys.numou.crowdsource.application.port.OutboxDispatchRepository;
import tech.kayys.numou.crowdsource.application.port.OutboxEventPublisher;
import tech.kayys.numou.crowdsource.application.port.ParticipantContext;
import tech.kayys.numou.crowdsource.application.port.ReviewerContext;
import tech.kayys.numou.crowdsource.application.port.RewardEligibilityOutbox;
import tech.kayys.numou.crowdsource.application.port.SubmissionRepository;
import tech.kayys.numou.crowdsource.application.port.TaskRepository;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.application.transaction.UnitOfWork;

/**
 * Production CDI composition for the framework-neutral Crowdsource use cases.
 *
 * <p>The host application must provide trusted implementations of
 * {@link ExecutionContextProvider}, {@link ParticipantContext}, and
 * {@link ReviewerContext}, and {@code OutboxOperationsAuthorization}. This module intentionally supplies no fallback
 * identity or tenant context. The UnitOfWork is the Core
 * {@code PgUnitOfWork} bean from {@code numou-aggregate-persistence}.
 */
@ApplicationScoped
public class CrowdsourceApplicationServices {

    @Produces
    @ApplicationScoped
    public DisputeApplicationService disputeApplicationService(
            DisputeRepository disputes,
            ExecutionContextProvider executionContext,
            ParticipantContext participants,
            DisputeAdjudicatorContext adjudicators,
            DisputePolicy policy,
            DisputeResolutionOutbox outbox,
            UnitOfWork unitOfWork) {
        return new DisputeApplicationService(disputes, executionContext, participants,
                adjudicators, policy, outbox, unitOfWork);
    }

    @Produces
    @ApplicationScoped
    public OutboxDeadLetterApplicationService outboxDeadLetterApplicationService(
            OutboxDeadLetterRepository repository,
            OutboxOperationsAuthorization authorization,
            ExecutionContextProvider executionContext,
            UnitOfWork unitOfWork) {
        return new OutboxDeadLetterApplicationService(repository, authorization, executionContext, unitOfWork);
    }

    @Produces
    @ApplicationScoped
    public OutboxDispatchService outboxDispatchService(
            OutboxDispatchRepository outbox,
            OutboxEventPublisher publisher,
            ExecutionContextProvider executionContext,
            UnitOfWork unitOfWork) {
        return new OutboxDispatchService(outbox, publisher, executionContext, unitOfWork);
    }

    @Produces
    @ApplicationScoped
    public AssignmentExpiryApplicationService assignmentExpiryApplicationService(
            AssignmentRepository assignments,
            ExecutionContextProvider executionContext,
            UnitOfWork unitOfWork) {
        return new AssignmentExpiryApplicationService(assignments, executionContext, unitOfWork);
    }

    @Produces
    @ApplicationScoped
    public CampaignApplicationService campaignApplicationService(
            CampaignRepository campaigns,
            ExecutionContextProvider executionContext,
            UnitOfWork unitOfWork) {
        return new CampaignApplicationService(campaigns, executionContext, unitOfWork);
    }

    @Produces
    @ApplicationScoped
    public TaskParticipationApplicationService taskParticipationApplicationService(
            TaskRepository tasks,
            AssignmentRepository assignments,
            ExecutionContextProvider executionContext,
            ParticipantContext participants,
            UnitOfWork unitOfWork) {
        return new TaskParticipationApplicationService(
                tasks, assignments, executionContext, participants, unitOfWork);
    }

    @Produces
    @ApplicationScoped
    public SubmissionApplicationService submissionApplicationService(
            TaskRepository tasks,
            AssignmentRepository assignments,
            SubmissionRepository submissions,
            ExecutionContextProvider executionContext,
            ParticipantContext participants,
            ReviewerContext reviewers,
            RewardEligibilityOutbox rewardOutbox,
            UnitOfWork unitOfWork) {
        return new SubmissionApplicationService(
                tasks, assignments, submissions, executionContext,
                participants, reviewers, rewardOutbox, unitOfWork);
    }
}

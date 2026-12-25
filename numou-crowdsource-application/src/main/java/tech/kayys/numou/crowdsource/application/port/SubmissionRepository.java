package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;

public interface SubmissionRepository {
    Uni<Optional<CrowdSubmission>> findByTenantAndId(TenantId tenantId, UUID submissionId);

    /**
     * Loads a submission for a state-changing review while holding a database write
     * lock until the caller's UnitOfWork completes. Implementations must scope the
     * lock by tenant and submission ID. This prevents two reviewers from deciding
     * against the same stale SUBMITTED state.
     */
    Uni<Optional<CrowdSubmission>> findForReviewByTenantAndId(TenantId tenantId, UUID submissionId);

    Uni<CrowdSubmission> save(CrowdSubmission submission);
}

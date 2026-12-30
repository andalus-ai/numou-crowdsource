package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import java.util.Optional;
import java.util.UUID;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.crowdsource.domain.CrowdSubmissionDispute;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

public interface DisputeRepository {
    Uni<Optional<CrowdSubmission>> lockSubmission(TenantId tenantId, UUID submissionId);
    Uni<Optional<CrowdSubmissionDispute>> findOpenBySubmission(TenantId tenantId, UUID submissionId);
    Uni<Optional<CrowdSubmissionDispute>> lockDispute(TenantId tenantId, UUID disputeId);
    Uni<CrowdSubmissionDispute> save(CrowdSubmissionDispute dispute);
}

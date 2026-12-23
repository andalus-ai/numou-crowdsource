package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;

public interface SubmissionRepository {
    Uni<Optional<CrowdSubmission>> findByTenantAndId(TenantId tenantId, UUID submissionId);
    Uni<CrowdSubmission> save(CrowdSubmission submission);
}

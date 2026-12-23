package tech.kayys.numou.crowdsource.application.port;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;
public interface SubmissionRepository {
    Optional<CrowdSubmission> findByTenantAndId(TenantId tenantId, UUID submissionId);
    CrowdSubmission save(CrowdSubmission submission);
}

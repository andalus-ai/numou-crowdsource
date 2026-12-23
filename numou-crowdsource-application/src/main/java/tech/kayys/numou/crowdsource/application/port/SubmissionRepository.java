package tech.kayys.numou.crowdsource.application.port;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import java.util.Optional;
import java.util.UUID;
public interface SubmissionRepository {
    Optional<CrowdSubmission> findByTenantAndId(String tenantId, UUID submissionId);
    CrowdSubmission save(CrowdSubmission submission);
}

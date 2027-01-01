package tech.kayys.numou.crowdsource.application.port;

import java.time.Instant;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;

/** Host-owned policy for appeal eligibility and resolution deadlines. */
public interface DisputePolicy {
    Instant appealDeadline(CrowdSubmission rejectedSubmission);
    Instant resolutionDeadline(CrowdSubmission rejectedSubmission, Instant openedAt);
}

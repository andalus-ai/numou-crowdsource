package tech.kayys.numou.crowdsource.runtime.quarkus;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.ParticipantContext;
import tech.kayys.numou.crowdsource.application.port.ReviewerContext;
import tech.kayys.numou.foundation.application.context.ExecutionContext;
import tech.kayys.numou.foundation.application.context.ExecutionContextProvider;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/**
 * Explicit test-only trusted identity boundary. Never packaged in the production artifact.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class TestCrowdsourceContext implements ExecutionContextProvider, ParticipantContext, ReviewerContext {
    static final UUID TENANT = UUID.fromString("d7f5b2f1-1b21-4e1b-a9e1-7b1b77fbc201");

    @Override
    public ExecutionContext current() {
        return ExecutionContext.builder().tenantId(TenantId.of(TENANT)).build();
    }

    @Override
    public String requiredParticipantPartyId() {
        return "party-test-participant";
    }

    @Override
    public String requiredReviewerPartyId() {
        return "party-test-reviewer";
    }
}

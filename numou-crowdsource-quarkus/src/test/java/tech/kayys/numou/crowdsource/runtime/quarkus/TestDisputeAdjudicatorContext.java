package tech.kayys.numou.crowdsource.runtime.quarkus;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import tech.kayys.numou.crowdsource.application.port.DisputeAdjudicatorContext;

@Alternative
@Priority(1)
@ApplicationScoped
public class TestDisputeAdjudicatorContext implements DisputeAdjudicatorContext {
    @Override public String requiredAdjudicatorPartyId() { return "party-independent-adjudicator"; }
}

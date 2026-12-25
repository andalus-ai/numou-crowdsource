package tech.kayys.numou.crowdsource.adapter.postgres;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class SubmissionPanacheRepository implements PanacheRepositoryBase<SubmissionEntity, TenantScopedId> {
}

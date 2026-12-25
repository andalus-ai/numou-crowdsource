package tech.kayys.numou.crowdsource.adapter.postgres;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Persistence-only composite key matching Crowdsource tenant-scoped primary keys. */
@Embeddable
public class TenantScopedId implements Serializable {
    @Column(name = "tenant_id", nullable = false)
    public UUID tenantId;

    @Column(name = "id", nullable = false)
    public UUID id;

    protected TenantScopedId() {}

    public TenantScopedId(UUID tenantId, UUID id) {
        this.tenantId = Objects.requireNonNull(tenantId);
        this.id = Objects.requireNonNull(id);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TenantScopedId that)) return false;
        return Objects.equals(tenantId, that.tenantId) && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tenantId, id);
    }
}

package tech.kayys.numou.crowdsource.application.port;
/** Supplies authenticated tenant from trusted execution context, never request payload. */
public interface TenantContext { String requiredTenantId(); }

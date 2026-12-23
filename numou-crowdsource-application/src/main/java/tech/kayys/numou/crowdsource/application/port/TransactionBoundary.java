package tech.kayys.numou.crowdsource.application.port;

import java.util.function.Supplier;

/** Host-provided transaction boundary; implementations join or create a transaction. */
public interface TransactionBoundary {
    <T> T required(Supplier<T> work);
}

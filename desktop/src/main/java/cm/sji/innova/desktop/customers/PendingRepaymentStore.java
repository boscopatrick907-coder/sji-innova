package cm.sji.innova.desktop.customers;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/** Durable storage for the one repayment awaiting a certain answer from core. */
public interface PendingRepaymentStore {
    Optional<PendingRepayment> load() throws IOException;

    /** Saves before submission and never replaces a different unresolved operation. */
    void save(PendingRepayment repayment) throws IOException;

    /** Clears only the request with this operation ID. */
    void clear(UUID expectedOperationId) throws IOException;

    Path file();
}

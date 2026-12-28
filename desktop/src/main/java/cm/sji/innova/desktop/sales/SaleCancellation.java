package cm.sji.innova.desktop.sales;

import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.core.sale.SaleEvent;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.core.sale.SaleStatus;
import cm.sji.innova.core.sale.VoidSaleRequest;
import cm.sji.innova.core.sale.VoidSaleResult;
import cm.sji.innova.core.staff.PermissionDeniedException;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * C1 and C2: cancels one saved sale for the owner, without any screen code. The core puts the items back in stock
 * and records who cancelled and why, all in one transaction, and accepts only one cancellation for each sale.
 *
 * <p>The rule for a power cut, as for a sale in {@link Checkout}: <b>save the request first, send it second, forget
 * it only once the answer is certain.</b> After a restart, {@link #recover} finds a request left on the disk and asks
 * the database what happened to it. It never sends anything: only a person who clicks does.
 *
 * <p>Never call these methods on the Swing event thread: they use the disk and the database.
 */
final class SaleCancellation {
    static final int LONGEST_REASON = 200;
    private static final Logger LOG = Logger.getLogger(SaleCancellation.class.getName());

    private final SaleService sales;
    private final PendingCancellationStore store;
    private final UUID shopId;
    private final UUID deviceId;
    private final UUID ownerId;

    /** {@code ownerId} is the signed-in owner. The core refuses anyone else. */
    SaleCancellation(SaleService sales, PendingCancellationStore store, UUID shopId, UUID deviceId, UUID ownerId) {
        this.sales = Objects.requireNonNull(sales, "sales");
        this.store = Objects.requireNonNull(store, "store");
        this.shopId = Objects.requireNonNull(shopId, "shopId");
        this.deviceId = Objects.requireNonNull(deviceId, "deviceId");
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
    }

    /**
     * One cancellation: exactly what is sent, and the sale as it was read. Every retry, even after a restart, sends
     * the same {@code details}: the database then recognises a repeat, and the stock never comes back twice.
     */
    record Request(VoidSaleRequest details, SaleState sale) {
        Request {
            Objects.requireNonNull(details, "details");
            Objects.requireNonNull(sale, "sale");
            if (!details.saleId().equals(sale.sale().id())) throw new IllegalArgumentException("Another sale");
        }
    }

    /** A new request by the signed-in owner. The operation ID was chosen when the question opened. */
    Request request(UUID operationId, SaleState sale, String reason) {
        VoidSaleRequest details = new VoidSaleRequest(operationId, shopId, sale.sale().id(), deviceId, ownerId, reason);
        if (details.reason().length() > LONGEST_REASON) throw new IllegalArgumentException("The reason is too long");
        return new Request(details, sale);
    }

    /** Only the person who asked for a cancellation may send it again. */
    boolean isMine(Request request) { return ownerId.equals(request.details().performedBy()); }

    /** Why a sale is certainly still not cancelled by this request. */
    enum Why {
        OWNER_ONLY, REFUSED,
        /** The customer already paid back so much of the debt that it would go below zero. */
        REPAID,
        /** The database did not save it. */
        NOT_SAVED,
        /** The request could not be written to the disk, so it was not sent. */
        NOT_KEPT,
        /** A different cancellation is waiting, so this one was not sent. */
        ANOTHER_WAITING,
        /** Another window, a backup or a restore is working, so this one was not sent. */
        BUSY;

        /** False if the request never left: one already waiting on the disk is then still there. */
        boolean sent() { return this == OWNER_ONLY || this == REFUSED || this == REPAID || this == NOT_SAVED; }
    }

    sealed interface Outcome {
        /** The sale is cancelled by this request. */
        record Cancelled(SaleState sale) implements Outcome { }

        /** Another window had already cancelled it. This request changed nothing. */
        record AlreadyCancelled(SaleState sale) implements Outcome { }

        /** The sale is certainly not cancelled, and nothing was changed. */
        record NotCancelled(Why why, Exception cause) implements Outcome { }

        /** The owner keeps the sale, and it is certainly not cancelled. */
        record Kept(SaleState sale) implements Outcome { }

        /** No certain answer: the sale may be cancelled. The request stays on the disk. */
        record Uncertain(Exception cause) implements Outcome { }
    }

    /** What was found on the disk. Finding a request never sends it. */
    sealed interface Recovery {
        record Nothing() implements Recovery { }

        /** The sale is cancelled, so the request was forgotten. {@code byThisRequest} is false if another one did it. */
        record Finished(SaleState sale, boolean byThisRequest) implements Recovery { }

        /** The sale is certainly not cancelled: a person decides what happens next. */
        record Unfinished(Request request) implements Recovery { }

        /** A request is waiting, but the database could not say what happened to it. */
        record Unchecked(Exception cause) implements Recovery { }

        /** The file cannot be used here. It was left untouched. */
        record Damaged(Path file, Exception cause) implements Recovery { }

        /** Another window, a backup or a restore is working. Look again later. */
        record Busy() implements Recovery { }
    }

    /** Sends a request for the first time, or again: saved on the disk first, forgotten once the answer is certain. */
    Outcome send(Request request) {
        if (!isMine(request)) {
            return new Outcome.NotCancelled(Why.OWNER_ONLY, new IllegalStateException("Someone else asked for this cancellation"));
        }
        Outcome answer = null;
        try (var lease = store.acquire()) {
            store.save(request.details());
            answer = askTheCore(request);
            if (!(answer instanceof Outcome.Uncertain)) forget(request);
            return answer;
        } catch (IOException failure) {
            if (answer != null) return answer;
            return new Outcome.NotCancelled(switch (failure) {
                case PendingCheckoutStore.BusyException busy -> Why.BUSY;
                case PendingCancellationStore.ConflictException other -> Why.ANOTHER_WAITING;
                default -> Why.NOT_KEPT;
            }, failure);
        }
    }

    /** Forgets a request without sending it, but only after checking that it was not already saved. */
    Outcome giveUp(Request request) {
        Outcome answer = null;
        try (var lease = store.acquire()) {
            SaleState now = sales.getSaleState(shopId, request.details().saleId())
                    .orElseThrow(() -> new IllegalStateException("The sale is missing"));
            if (now.voided()) {
                answer = cancelledBy(request, now);
                forget(request);
                return answer;
            }
            store.clear(request.details().operationId());       // if this fails, the request is still waiting
            answer = new Outcome.Kept(now);
            return answer;
        } catch (IOException | SQLException | RuntimeException failure) {
            return answer != null ? answer : new Outcome.Uncertain(failure);
        }
    }

    /** Looks for a request left by an earlier run and asks the database about it. It never sends anything. */
    Recovery recover() {
        if (!store.exists()) return new Recovery.Nothing();
        try (var lease = store.acquire()) {
            return recoverLocked();
        } catch (PendingCheckoutStore.BusyException busy) {
            return new Recovery.Busy();
        } catch (IOException failure) {
            return new Recovery.Unchecked(failure);
        }
    }

    private Recovery recoverLocked() {
        VoidSaleRequest saved;
        try {
            Optional<VoidSaleRequest> loaded = store.load();
            if (loaded.isEmpty()) return new Recovery.Nothing();
            saved = loaded.get();
        } catch (IOException damaged) {
            return new Recovery.Damaged(store.file(), damaged);
        }
        if (!shopId.equals(saved.shopId())) {
            return new Recovery.Damaged(store.file(), new IOException("The file belongs to another shop"));
        }
        try {
            Optional<SaleState> sale = sales.getSaleState(shopId, saved.saleId());
            if (sale.isEmpty()) return new Recovery.Damaged(store.file(), new IOException("This shop has no such sale"));
            Request request = new Request(saved, sale.get());
            if (!sale.get().voided()) return new Recovery.Unfinished(request);
            forget(request);
            return new Recovery.Finished(sale.get(), isBy(request, sale.get()));
        } catch (SQLException | RuntimeException unreadable) {
            return new Recovery.Unchecked(unreadable);
        }
    }

    /** Renames a file that cannot be used. Refused if it became usable since it was shown. */
    Path setAside() throws IOException {
        try (var lease = store.acquire()) {
            if (!(recoverLocked() instanceof Recovery.Damaged)) throw new PendingCancellationStore.ConflictException();
            return store.setAside();
        }
    }

    private Outcome askTheCore(Request request) {
        VoidSaleRequest details = request.details();
        try {
            VoidSaleResult result = sales.voidSale(details.operationId(), details.shopId(), details.saleId(),
                    details.deviceId(), details.performedBy(), details.reason());
            return new Outcome.Cancelled(cancelled(request.sale(), result.voidEvent()));
        } catch (PermissionDeniedException notTheOwner) {
            return new Outcome.NotCancelled(Why.OWNER_ONLY, notTheOwner);
        } catch (SQLException | RuntimeException failure) {
            return askTheDatabase(request, failure);
        }
    }

    /** After a failure, only the saved sale can say what really happened. */
    private Outcome askTheDatabase(Request request, Exception failure) {
        try {
            Optional<SaleState> saved = sales.getSaleState(shopId, request.details().saleId());
            if (saved.isPresent() && saved.get().voided()) return cancelledBy(request, saved.get());
            // The core refuses a sale that is not cancelled with this exception only when too much was paid back.
            boolean repaid = failure instanceof IllegalStateException && request.sale().sale().paymentMethod() == PaymentMethod.CREDIT;
            return new Outcome.NotCancelled(failure instanceof SQLException ? Why.NOT_SAVED : repaid ? Why.REPAID : Why.REFUSED, failure);
        } catch (SQLException | RuntimeException unreadable) {
            failure.addSuppressed(unreadable);
            return new Outcome.Uncertain(failure);
        }
    }

    private static Outcome cancelledBy(Request request, SaleState saved) {
        return isBy(request, saved) ? new Outcome.Cancelled(saved) : new Outcome.AlreadyCancelled(saved);
    }

    private static boolean isBy(Request request, SaleState saved) {
        return saved.voidEvent().orElseThrow().id().equals(request.details().operationId());
    }

    /**
     * The answer is already certain here, so a file that cannot be removed is not an error. If it stays, the next
     * look at it asks the database and cleans up.
     */
    private void forget(Request request) {
        try {
            store.clear(request.details().operationId());
        } catch (IOException failure) {
            LOG.log(Level.WARNING, failure, () -> "Could not remove " + store.file());
        }
    }

    private static SaleState cancelled(SaleState before, SaleEvent cancellation) {
        List<SaleEvent> events = new ArrayList<>(before.events());
        events.add(cancellation);
        return new SaleState(before.sale(), SaleStatus.VOIDED, events, Optional.of(cancellation));
    }
}

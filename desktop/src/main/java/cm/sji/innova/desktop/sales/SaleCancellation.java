package cm.sji.innova.desktop.sales;

import cm.sji.innova.core.sale.SaleEvent;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.core.sale.SaleStatus;
import cm.sji.innova.core.sale.VoidSaleResult;
import cm.sji.innova.core.staff.PermissionDeniedException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * C1: cancels one saved sale for the owner, without any screen code. The core puts the items back in stock and
 * records who cancelled and why, all in one transaction, and accepts only one cancellation for each sale.
 *
 * <p>Never call {@link #send} on the Swing event thread: it writes to the database.
 */
final class SaleCancellation {
    static final int LONGEST_REASON = 200;

    private final SaleService sales;
    private final UUID shopId;
    private final UUID deviceId;
    private final UUID ownerId;

    /** {@code ownerId} is the signed-in owner. The core refuses anyone else. */
    SaleCancellation(SaleService sales, UUID shopId, UUID deviceId, UUID ownerId) {
        this.sales = Objects.requireNonNull(sales, "sales");
        this.shopId = Objects.requireNonNull(shopId, "shopId");
        this.deviceId = Objects.requireNonNull(deviceId, "deviceId");
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
    }

    /**
     * One cancellation. Its operation ID is chosen before it is sent, and every retry uses the same one: the
     * database then recognises a repeat, and the stock never comes back twice.
     */
    record Request(UUID operationId, SaleState sale, String reason) {
        Request {
            Objects.requireNonNull(operationId, "operationId");
            Objects.requireNonNull(sale, "sale");
            reason = Objects.requireNonNull(reason, "reason").strip();
            if (reason.isEmpty() || reason.length() > LONGEST_REASON) throw new IllegalArgumentException("Unusable reason");
        }
    }

    /** Why a sale is certainly still not cancelled. Only {@link #NOT_SAVED} is worth trying again. */
    enum Why { OWNER_ONLY, REFUSED, NOT_SAVED }

    sealed interface Outcome {
        /** The sale is cancelled by this request. */
        record Cancelled(SaleState sale) implements Outcome { }

        /** Another window had already cancelled it. This request changed nothing. */
        record AlreadyCancelled(SaleState sale) implements Outcome { }

        /** The sale is certainly not cancelled, and nothing was changed. */
        record NotCancelled(Why why, Exception cause) implements Outcome { }

        /** No certain answer: the sale may be cancelled. Send the same request again. */
        record Uncertain(Exception cause) implements Outcome { }
    }

    Outcome send(Request request) {
        try {
            VoidSaleResult result = sales.voidCashSale(request.operationId(), shopId, request.sale().sale().id(),
                    deviceId, ownerId, request.reason());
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
            Optional<SaleState> saved = sales.getSaleState(shopId, request.sale().sale().id());
            if (saved.isPresent() && saved.get().voided()) {
                boolean ours = saved.get().voidEvent().orElseThrow().id().equals(request.operationId());
                return ours ? new Outcome.Cancelled(saved.get()) : new Outcome.AlreadyCancelled(saved.get());
            }
            return new Outcome.NotCancelled(failure instanceof SQLException ? Why.NOT_SAVED : Why.REFUSED, failure);
        } catch (SQLException | RuntimeException unreadable) {
            failure.addSuppressed(unreadable);
            return new Outcome.Uncertain(failure);
        }
    }

    private static SaleState cancelled(SaleState before, SaleEvent cancellation) {
        List<SaleEvent> events = new ArrayList<>(before.events());
        events.add(cancellation);
        return new SaleState(before.sale(), SaleStatus.VOIDED, events, Optional.of(cancellation));
    }
}

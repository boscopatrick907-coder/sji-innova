package cm.sji.innova.desktop.customers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.sale.PaymentMethod;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PendingRepaymentStoreTest {
    @TempDir Path directory;

    @Test void savesTheExactRequestAndRefusesToReplaceAnotherOperation() throws Exception {
        FilePendingRepaymentStore store = store();
        PendingRepayment original = request(PaymentMethod.MOMO, "MM-123");

        store.save(original);
        assertEquals(original, store.load().orElseThrow());
        store.save(original); // An exact retry keeps the first durable copy.

        PendingRepayment changed = new PendingRepayment(UUID.randomUUID(), original.shopId(), original.customerId(),
                original.amount(), original.method(), original.momoReference(), original.deviceId(),
                original.performedBy(), original.debtBefore());
        assertThrows(FilePendingRepaymentStore.ConflictException.class, () -> store.save(changed));
        assertEquals(original, store.load().orElseThrow());
    }

    @Test void clearIsIdempotentButOnlyRemovesTheExpectedOperation() throws Exception {
        FilePendingRepaymentStore store = store();
        PendingRepayment original = request(PaymentMethod.CASH, null);
        store.save(original);

        assertThrows(FilePendingRepaymentStore.ConflictException.class, () -> store.clear(UUID.randomUUID()));
        assertEquals(original, store.load().orElseThrow());
        store.clear(original.operationId());
        store.clear(original.operationId());
        assertTrue(store.load().isEmpty());
    }

    @Test void malformedRequestIsKeptByteForByte() throws Exception {
        FilePendingRepaymentStore store = store();
        byte[] original = "format=1\noperationId=not-a-uuid\n".getBytes(StandardCharsets.UTF_8);
        Files.write(store.file(), original);

        assertThrows(FilePendingRepaymentStore.DamagedPendingRepaymentException.class, store::load);
        assertTrue(Files.exists(store.file()));
        assertEquals(new String(original, StandardCharsets.UTF_8), Files.readString(store.file()));
        assertThrows(FilePendingRepaymentStore.DamagedPendingRepaymentException.class,
                () -> store.save(request(PaymentMethod.CASH, null)));
    }

    @Test void leaseBlocksAnotherThreadAndReleasesForRetry() throws Exception {
        FilePendingRepaymentStore store = store();
        try (PendingRepaymentFileLease ignored = PendingRepaymentFileLease.acquire(store.file());
             var executor = Executors.newSingleThreadExecutor()) {
            var blocked = executor.submit(() -> {
                try (PendingRepaymentFileLease nested = PendingRepaymentFileLease.acquire(store.file())) {
                    return null;
                } catch (IOException failure) {
                    return failure;
                }
            });
            assertInstanceOf(PendingRepaymentFileLease.PendingRepaymentStoreBusyException.class,
                    blocked.get(5, TimeUnit.SECONDS));
        }
        assertFalse(Files.exists(store.file()));
        store.save(request(PaymentMethod.CASH, null));
        assertTrue(store.load().isPresent());
    }

    private FilePendingRepaymentStore store() {
        return new FilePendingRepaymentStore(directory.resolve("pending-repayment.properties"));
    }

    private static PendingRepayment request(PaymentMethod method, String reference) {
        return new PendingRepayment(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 250, method,
                reference, UUID.randomUUID(), UUID.randomUUID(), 1_000);
    }
}

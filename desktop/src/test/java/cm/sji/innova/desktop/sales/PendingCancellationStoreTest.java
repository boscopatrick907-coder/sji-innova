package cm.sji.innova.desktop.sales;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.sale.VoidSaleRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** C2: the file that keeps one unfinished cancellation. */
class PendingCancellationStoreTest {
    @TempDir Path directory;

    private PendingCancellationStore store() { return new PendingCancellationStore(directory.resolve("pending-cancellation.properties")); }

    private static VoidSaleRequest request(String reason) {
        return new VoidSaleRequest(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), reason);
    }

    private List<String> files() throws IOException {
        try (var listed = Files.list(directory)) {
            return listed.map(path -> path.getFileName().toString()).filter(name -> !name.endsWith(".lock")).sorted().toList();
        }
    }

    @Test
    void aRequestIsReadBackExactlyWithItsAccentsAndNoTemporaryFileStays() throws Exception {
        VoidSaleRequest saved = request("Erreur de caisse : « 2 = 3 » \\ client #4\nà revoir — ça");
        assertEquals(Optional.empty(), store().load());

        store().save(saved);

        assertEquals(Optional.of(saved), store().load(), "Also for another store object, as after a restart");
        assertEquals(List.of("pending-cancellation.properties"), files());
        store().clear(saved.operationId());
        assertEquals(List.of(), files());
    }

    @Test
    void theSameRequestMayBeSavedAgainButADifferentOneNeverReplacesOrRemovesIt() throws Exception {
        VoidSaleRequest first = request("First");
        store().save(first);
        byte[] before = Files.readAllBytes(store().file());

        store().save(first);
        VoidSaleRequest changed = new VoidSaleRequest(first.operationId(), first.shopId(), first.saleId(), first.deviceId(), first.performedBy(), "Changed");
        for (VoidSaleRequest other : List.of(request("Second"), changed)) {
            assertThrows(PendingCancellationStore.ConflictException.class, () -> store().save(other));
        }
        assertThrows(PendingCancellationStore.ConflictException.class, () -> store().clear(UUID.randomUUID()));

        assertArrayEquals(before, Files.readAllBytes(store().file()));
    }

    @Test
    void aDamagedFileIsNeverGuessedNorDeleted() throws Exception {
        store().save(request("Good"));
        String good = Files.readString(store().file());
        for (String damaged : List.of("", "not our file", good.replace("format=1", "format=2"), good.replace("reason=Good", "reason= "),
                good.replaceAll("performedBy=.*", ""), good.replaceAll("saleId=.*", "saleId=7"), "x".repeat(70_000))) {
            Files.writeString(store().file(), damaged);
            assertThrows(IOException.class, () -> store().load(), damaged.lines().limit(1).toList().toString());
            assertThrows(IOException.class, () -> store().save(request("New")));
            assertThrows(IOException.class, () -> store().clear(UUID.randomUUID()));
            assertEquals(damaged, Files.readString(store().file()));
        }

        Path kept = store().setAside();

        assertTrue(kept.getFileName().toString().matches("pending-cancellation-damaged-[0-9a-f-]{36}\\.properties"), kept.toString());
        assertEquals("x".repeat(70_000), Files.readString(kept));
        assertFalse(store().exists());
    }

    @Test
    void onlyOneOfTwoWindowsWorksOnItAtATime() throws Exception {
        try (var other = Executors.newSingleThreadExecutor(); var lease = store().acquire()) {
            store().save(request("Mine"));      // the same thread goes on
            var refused = assertThrows(ExecutionException.class, () -> other.submit(() -> store().load()).get(10, TimeUnit.SECONDS));
            assertTrue(refused.getCause() instanceof PendingCheckoutStore.BusyException, String.valueOf(refused.getCause()));
        }
    }
}

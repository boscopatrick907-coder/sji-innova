package cm.sji.innova.desktop.sales;

import cm.sji.innova.core.sale.VoidSaleRequest;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

/**
 * C2: keeps the one cancellation being sent in a small text file, so it survives a power cut or a restart. It
 * follows {@link PendingCheckoutStore}, which does the same for a sale: a temporary file is forced onto the disk,
 * then renamed into place, so an interruption leaves the old state or the new one, never half a file.
 *
 * <p>The format is described in docs/desktop/SALES_SCREEN.md. Call these methods off the Swing event thread.
 */
public final class PendingCancellationStore {
    private static final String FORMAT = "1";
    private static final String COMMENT = "Cella: a cancelled sale waiting for confirmation. Do not edit.";
    private static final long LARGEST = 64 * 1024;

    private final Path file;

    public PendingCancellationStore(Path file) {
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
    }

    /** Another cancellation is already waiting: one request never replaces a different one. */
    static final class ConflictException extends IOException {
        ConflictException() { super("A different cancellation is waiting; finish it first"); }
    }

    Path file() { return file; }

    boolean exists() { return Files.exists(file); }

    /** One cancellation at a time, from saving it to its certain answer. A backup or a restore takes it too. */
    CheckoutFileLease acquire() throws IOException { return CheckoutFileLease.acquire(file); }

    /** Saves the request. The same request may be saved again; a different one is refused. */
    void save(VoidSaleRequest request) throws IOException {
        try (var lease = acquire()) {
            Optional<VoidSaleRequest> waiting = load();
            if (waiting.isPresent()) {
                if (!waiting.get().equals(request)) throw new ConflictException();
                return;                                 // a retry never rewrites a good file
            }
            Path temporary = Files.createTempFile(file.getParent(), file.getFileName() + "-", ".tmp");
            try {
                try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                     Writer writer = Channels.newWriter(channel, StandardCharsets.UTF_8)) {
                    toProperties(request).store(writer, COMMENT);
                    writer.flush();
                    channel.force(true);
                }
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
    }

    /**
     * @return the saved request, or empty if there is none
     * @throws IOException if the file cannot be read or is damaged; it is left untouched
     */
    Optional<VoidSaleRequest> load() throws IOException {
        try (var lease = acquire()) {
            if (!Files.exists(file)) return Optional.empty();
            if (Files.size(file) > LARGEST) throw new IOException("The unfinished cancellation file is too large");
            Properties saved = new Properties();
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                saved.load(reader);
                return Optional.of(fromProperties(saved));
            } catch (IllegalArgumentException damaged) {
                throw new IOException("The unfinished cancellation file is damaged: " + damaged.getMessage(), damaged);
            }
        }
    }

    /** Forgets this request once its answer is certain. Another request's file is never removed. */
    void clear(UUID operationId) throws IOException {
        try (var lease = acquire()) {
            Optional<VoidSaleRequest> waiting = load();
            if (waiting.isPresent() && !waiting.get().operationId().equals(operationId)) throw new ConflictException();
            Files.deleteIfExists(file);
        }
    }

    /** Renames a file that cannot be used, so nothing is deleted, and returns its new name. */
    public Path setAside() throws IOException {
        try (var lease = acquire()) {
            String why = "damaged";
            try {
                if (load().isPresent()) why = "set-aside";      // it can be read, but it is not for this shop
            } catch (IOException damaged) {
                // the name says so
            }
            return Files.move(file, file.resolveSibling("pending-cancellation-" + why + "-" + UUID.randomUUID() + ".properties"));
        }
    }

    private static Properties toProperties(VoidSaleRequest request) {
        Properties saved = new Properties();
        saved.setProperty("format", FORMAT);
        saved.setProperty("operationId", request.operationId().toString());
        saved.setProperty("shopId", request.shopId().toString());
        saved.setProperty("saleId", request.saleId().toString());
        saved.setProperty("deviceId", request.deviceId().toString());
        saved.setProperty("performedBy", request.performedBy().toString());
        saved.setProperty("reason", request.reason());
        return saved;
    }

    private static VoidSaleRequest fromProperties(Properties saved) throws IOException {
        if (!FORMAT.equals(saved.getProperty("format"))) throw new IOException("Unknown or missing format");
        return new VoidSaleRequest(id(saved, "operationId"), id(saved, "shopId"), id(saved, "saleId"),
                id(saved, "deviceId"), id(saved, "performedBy"), required(saved, "reason"));
    }

    private static UUID id(Properties saved, String key) throws IOException { return UUID.fromString(required(saved, key)); }

    private static String required(Properties saved, String key) throws IOException {
        String value = saved.getProperty(key);
        if (value == null) throw new IOException("Missing value: " + key);
        return value;
    }
}

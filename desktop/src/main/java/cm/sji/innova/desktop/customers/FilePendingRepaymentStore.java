package cm.sji.innova.desktop.customers;

import cm.sji.innova.core.sale.PaymentMethod;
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

/** File-backed durable store. Every method is called from a background worker. */
public final class FilePendingRepaymentStore implements PendingRepaymentStore {
    private static final String FORMAT = "1";
    private static final String COMMENT = "Cella: a repayment awaiting confirmation. Do not edit.";
    private static final long MAX_FILE_BYTES = 64 * 1024;

    private final Path file;

    public FilePendingRepaymentStore(Path file) {
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
    }

    @Override public Path file() { return file; }

    @Override public Optional<PendingRepayment> load() throws IOException {
        try (var ignored = PendingRepaymentFileLease.acquire(file)) {
            return loadLocked();
        }
    }

    @Override public void save(PendingRepayment repayment) throws IOException {
        Objects.requireNonNull(repayment, "repayment");
        try (var ignored = PendingRepaymentFileLease.acquire(file)) {
            Optional<PendingRepayment> existing = loadLocked();
            if (existing.isPresent()) {
                if (!existing.get().equals(repayment)) throw new ConflictException();
                return;
            }
            writeNewLocked(repayment);
        }
    }

    @Override public void clear(UUID expectedOperationId) throws IOException {
        Objects.requireNonNull(expectedOperationId, "expectedOperationId");
        try (var ignored = PendingRepaymentFileLease.acquire(file)) {
            Optional<PendingRepayment> current = loadLocked();
            if (current.isEmpty()) return;
            if (!current.get().operationId().equals(expectedOperationId)) throw new ConflictException();
            Files.delete(file);
        }
    }

    private Optional<PendingRepayment> loadLocked() throws IOException {
        if (!Files.exists(file)) return Optional.empty();
        if (Files.size(file) > MAX_FILE_BYTES) {
            throw new DamagedPendingRepaymentException("Pending repayment file is too large; the original file was preserved");
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
            if (!FORMAT.equals(required(properties, "format"))) {
                throw new DamagedPendingRepaymentException("Unknown pending repayment format");
            }
            PendingRepayment repayment = new PendingRepayment(
                    UUID.fromString(required(properties, "operationId")),
                    UUID.fromString(required(properties, "shopId")),
                    UUID.fromString(required(properties, "customerId")),
                    Long.parseLong(required(properties, "amount")),
                    PaymentMethod.fromCode(required(properties, "method")),
                    properties.getProperty("momoReference"),
                    UUID.fromString(required(properties, "deviceId")),
                    UUID.fromString(required(properties, "performedBy")),
                    Long.parseLong(required(properties, "debtBefore")));
            return Optional.of(repayment);
        } catch (IllegalArgumentException | ArithmeticException damaged) {
            throw new DamagedPendingRepaymentException("Pending repayment file is damaged; the original file was preserved", damaged);
        }
    }

    private void writeNewLocked(PendingRepayment repayment) throws IOException {
        Path parent = file.getParent();
        if (parent == null) throw new IOException("Pending repayment path has no parent directory");
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, file.getFileName() + "-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                 Writer writer = Channels.newWriter(channel, StandardCharsets.UTF_8)) {
                toProperties(repayment).store(writer, COMMENT);
                writer.flush();
                channel.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Properties toProperties(PendingRepayment repayment) {
        Properties properties = new Properties();
        properties.setProperty("format", FORMAT);
        properties.setProperty("operationId", repayment.operationId().toString());
        properties.setProperty("shopId", repayment.shopId().toString());
        properties.setProperty("customerId", repayment.customerId().toString());
        properties.setProperty("amount", Long.toString(repayment.amount()));
        properties.setProperty("method", repayment.method().code());
        if (repayment.momoReference() != null) properties.setProperty("momoReference", repayment.momoReference());
        properties.setProperty("deviceId", repayment.deviceId().toString());
        properties.setProperty("performedBy", repayment.performedBy().toString());
        properties.setProperty("debtBefore", Long.toString(repayment.debtBefore()));
        return properties;
    }

    private static String required(Properties properties, String key) throws IOException {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) throw new DamagedPendingRepaymentException("Missing pending repayment value: " + key);
        return value;
    }

    public static final class ConflictException extends IOException {
        public ConflictException() { super("A different repayment is pending; recover it before starting another"); }
    }

    public static final class DamagedPendingRepaymentException extends IOException {
        public DamagedPendingRepaymentException(String message) { super(message); }
        public DamagedPendingRepaymentException(String message, Throwable cause) { super(message, cause); }
    }
}

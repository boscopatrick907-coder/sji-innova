package cm.sji.innova.desktop.customers;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/** Serializes pending-repayment access inside this JVM and across Cella processes. */
public final class PendingRepaymentFileLease implements AutoCloseable {
    private static final ConcurrentHashMap<Path, ReentrantLock> JVM_LOCKS = new ConcurrentHashMap<>();

    private final ReentrantLock localLock;
    private final FileChannel channel;
    private final FileLock fileLock;

    private PendingRepaymentFileLease(ReentrantLock localLock, FileChannel channel, FileLock fileLock) {
        this.localLock = localLock;
        this.channel = channel;
        this.fileLock = fileLock;
    }

    public static PendingRepaymentFileLease acquire(Path pendingFile) throws IOException {
        Path parent = pendingFile.toAbsolutePath().normalize().getParent();
        if (parent == null) throw new IOException("Pending repayment path has no parent directory");
        Files.createDirectories(parent);
        Path lockPath = parent.toRealPath().resolve(".pending-repayment.lock");
        ReentrantLock local = JVM_LOCKS.computeIfAbsent(lockPath, ignored -> new ReentrantLock());
        if (!local.tryLock()) throw new PendingRepaymentStoreBusyException();
        if (local.getHoldCount() > 1) return new PendingRepaymentFileLease(local, null, null);

        FileChannel channel = null;
        try {
            channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock lock;
            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException busy) {
                throw new PendingRepaymentStoreBusyException(busy);
            }
            if (lock == null) throw new PendingRepaymentStoreBusyException();
            return new PendingRepaymentFileLease(local, channel, lock);
        } catch (IOException | RuntimeException failure) {
            if (channel != null) {
                try { channel.close(); } catch (IOException closeFailure) { failure.addSuppressed(closeFailure); }
            }
            local.unlock();
            if (failure instanceof IOException io) throw io;
            throw new PendingRepaymentStoreBusyException(failure);
        }
    }

    @Override public void close() throws IOException {
        try {
            if (fileLock != null) fileLock.release();
        } finally {
            try { if (channel != null) channel.close(); }
            finally { localLock.unlock(); }
        }
    }

    /** Signals that another window or process currently owns the repayment request. */
    public static final class PendingRepaymentStoreBusyException extends IOException {
        public PendingRepaymentStoreBusyException() { super("Another Cella window is using the pending repayment file"); }
        public PendingRepaymentStoreBusyException(Throwable cause) {
            super("Another Cella window is using the pending repayment file", cause);
        }
    }
}

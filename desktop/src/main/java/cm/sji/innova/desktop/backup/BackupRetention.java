package cm.sji.innova.desktop.backup;

import cm.sji.innova.core.persistence.DatabaseGate;
import cm.sji.innova.desktop.shell.LocalAppData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.SwingUtilities;

/**
 * OFF-03c4c: keeps only the last backups in a backup folder, when the shop has turned that on in Settings. It
 * runs after a new backup was saved in that folder, and deletes only the files it is sure of. A file is one of
 * them when it is:
 * <ul>
 *   <li>directly in that folder, with exactly the name a backup gets ({@code cella-backup-<date>-<id>.zip});</li>
 *   <li>a complete backup: it passes the same check a restore makes, and its name holds its own backup ID;</li>
 *   <li>of this shop, made on this computer.</li>
 * </ul>
 * Of those, it keeps the {@code keep} newest by the date recorded inside them, any copy of those, and the last
 * backup this shop recorded, whatever its date. It deletes the others, oldest first.
 *
 * <p>Everything else in the folder is left alone: other shops' and other computers' backups, files it cannot
 * check, copies under another name, unfinished ones and folders. It never looks inside the shop's data
 * folder, where the pre-restore backups, the old generations and a prepared restore are kept, and it deletes
 * nothing while a restore is scheduled or under way. Never call it on the Swing event thread.
 */
public final class BackupRetention {
    /** The name {@link BackupService} gives a published backup; the group is the start of its backup ID. */
    static final Pattern NAME = Pattern.compile("cella-backup-\\d{4}-\\d{2}-\\d{2}-\\d{6}-([0-9a-f]{8})\\.zip");

    /** What one run did: the files deleted, the ones that could not be, and whether a restore stopped it. */
    public record Outcome(List<Path> deleted, List<Path> notDeleted, boolean restorePending) {
        public Outcome {
            deleted = List.copyOf(deleted);
            notDeleted = List.copyOf(notDeleted);
        }
    }

    /** Deletes one file. The real one is {@link Files#delete}; tests use others to act like a file that is in use. */
    @FunctionalInterface
    interface Deletion {
        void delete(Path file) throws IOException;
    }

    /** One complete backup of this shop, made on this computer. */
    private record Found(Path file, UUID backupId, Instant createdAt) { }

    private final LocalAppData location;
    private final UUID shopId;
    private final UUID deviceId;
    private final Deletion deletion;

    public BackupRetention(LocalAppData location, UUID shopId, UUID deviceId) {
        this(location, shopId, deviceId, Files::delete);
    }

    /** For tests: {@code deletion} takes the place of deleting a file. */
    BackupRetention(LocalAppData location, UUID shopId, UUID deviceId, Deletion deletion) {
        this.location = Objects.requireNonNull(location, "location");
        this.shopId = Objects.requireNonNull(shopId, "shopId");
        this.deviceId = Objects.requireNonNull(deviceId, "deviceId");
        this.deletion = Objects.requireNonNull(deletion, "deletion");
    }

    /**
     * Keeps the {@code keep} newest backups of this shop made on this computer in {@code folder}, and deletes
     * the older ones. A file that cannot be deleted is reported, and the others are still deleted.
     */
    public Outcome keepLast(Path folder, int keep) throws IOException {
        if (SwingUtilities.isEventDispatchThread()) throw new IllegalStateException("Never check or delete backups on the Swing event thread");
        if (keep < 1) throw new IllegalArgumentException("At least one backup is always kept");
        Path target = folder.toRealPath();
        if (target.startsWith(location.directory().toRealPath())) {
            throw new BackupException(BackupException.Reason.DESTINATION_REFUSED, List.of(folder.toString()),
                    "Old backups are deleted only from a backup folder outside the shop's data folder.");
        }
        if (restorePending()) return new Outcome(List.of(), List.of(), true);
        Optional<UUID> last = BackupService.lastSuccess(location).map(BackupService.LastBackup::backupId);

        List<Path> named;
        try (var files = Files.list(target)) {
            named = files.filter(file -> NAME.matcher(file.getFileName().toString()).matches()).sorted().toList();
        }
        List<Found> ours = new ArrayList<>();
        for (Path file : named) ourBackup(file).ifPresent(ours::add);
        ours.sort(Comparator.comparing(Found::createdAt).thenComparing(found -> found.file().getFileName().toString()).reversed());

        Set<UUID> kept = new HashSet<>();
        List<Found> old = new ArrayList<>();
        for (Found found : ours) {
            boolean keepIt = kept.size() < keep || kept.contains(found.backupId()) || last.equals(Optional.of(found.backupId()));
            if (keepIt) kept.add(found.backupId());
            else old.add(found);
        }
        List<Path> deleted = new ArrayList<>();
        List<Path> notDeleted = new ArrayList<>();
        for (Found found : old.reversed()) {   // oldest first
            try {
                deletion.delete(found.file());
                deleted.add(found.file());
            } catch (IOException inUse) {
                notDeleted.add(found.file());
            }
        }
        return new Outcome(deleted, notDeleted, false);
    }

    /** A complete backup of this shop made on this computer, or nothing: what cannot be checked is never deleted. */
    private Optional<Found> ourBackup(Path file) {
        Matcher name = NAME.matcher(file.getFileName().toString());
        if (!name.matches() || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
        Path scratch = null;
        try {
            scratch = Files.createTempDirectory("cella-check-");
            BackupArchive.Contents contents = BackupArchive.check(file, scratch);
            boolean ours = contents.shopId().equals(shopId) && contents.sourceDeviceId().equals(deviceId)
                    && contents.backupId().toString().startsWith(name.group(1));
            return ours ? Optional.of(new Found(file, contents.backupId(), contents.createdAt())) : Optional.empty();
        } catch (IOException | RuntimeException cannotCheck) {
            return Optional.empty();
        } finally {
            if (scratch != null) {
                try {
                    BackupService.deleteTree(scratch);
                } catch (IOException leftBehind) {
                    // a copy in the system's temporary folder; the backup itself is untouched
                }
            }
        }
    }

    /** A restore is scheduled for the next start, or one is under way. */
    private boolean restorePending() throws IOException {
        try (DatabaseGate.Work ignored = DatabaseGate.enterFolder(location.directory())) {
            Path data = location.directory();
            return Files.exists(data.resolve(RestoreJournal.FILE))
                    || Files.exists(data.resolve(RestorePreparation.RESTORE_FOLDER).resolve(RestorePreparation.SCHEDULED));
        } catch (SQLException paused) {
            throw new IOException("Cannot read the restore state while the folder is paused", paused);
        }
    }
}

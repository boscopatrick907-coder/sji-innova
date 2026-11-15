package cm.sji.innova.desktop.backup;

import cm.sji.innova.core.persistence.DatabaseGate;
import cm.sji.innova.desktop.shell.LocalAppData;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Properties;
import javax.swing.SwingUtilities;

/**
 * OFF-03c4: this computer's backup settings, kept in {@code backup-settings.properties} in the data folder: the
 * folder the person chose for backups, so Settings offers it again after a restart, and how many backups to
 * keep in it (OFF-03c4c). Until the shop chooses a number, every backup is kept.
 *
 * <p>The file belongs to this computer, like its device ID: a backup does not contain it, and a restore
 * leaves it in place. It is read and written through the folder's gate, so it waits while a backup or
 * restore holds the folder. A file that cannot be read counts as no setting: Settings then asks again.
 */
public final class BackupSettings {
    public static final String FILE = "backup-settings.properties";
    /** The numbers of backups the shop can choose to keep (OFF-03c4c). */
    public static final List<Integer> KEEP_CHOICES = List.of(5, 10, 20, 30);
    private static final String FOLDER = "folder";
    private static final String KEEP = "keepLast";
    private static final String ALL = "all";

    private final LocalAppData location;

    public BackupSettings(LocalAppData location) {
        this.location = Objects.requireNonNull(location, "location");
    }

    /** The folder chosen for backups, if one was remembered and can be read. */
    public Optional<Path> folder() throws IOException {
        refuseTheSwingThread();
        try (DatabaseGate.Work ignored = DatabaseGate.enterFolder(location.directory())) {
            String folder = read().getProperty(FOLDER);
            if (folder == null || folder.isBlank()) return Optional.empty();
            Path path = Path.of(folder);
            return path.isAbsolute() ? Optional.of(path) : Optional.empty();
        } catch (InvalidPathException unreadable) {
            return Optional.empty();
        } catch (SQLException paused) {
            throw new IOException("Cannot read the backup settings while the folder is paused", paused);
        }
    }

    /** Remembers {@code folder} for the next backups. Other settings in the file are kept. */
    public void rememberFolder(Path folder) throws IOException {
        change(FOLDER, folder.toAbsolutePath().normalize().toString());
    }

    /**
     * How many backups to keep in the backup folder: one of {@link #KEEP_CHOICES}, or none, the default, to
     * keep every backup. Anything else in the file counts as none, so nothing is deleted by mistake.
     */
    public OptionalInt keepLast() throws IOException {
        refuseTheSwingThread();
        try (DatabaseGate.Work ignored = DatabaseGate.enterFolder(location.directory())) {
            String value = read().getProperty(KEEP, ALL).strip();
            return KEEP_CHOICES.stream().filter(choice -> value.equals(Integer.toString(choice))).mapToInt(Integer::intValue).findFirst();
        } catch (SQLException paused) {
            throw new IOException("Cannot read the backup settings while the folder is paused", paused);
        }
    }

    /** Saves how many backups to keep: one of {@link #KEEP_CHOICES}, or none to keep every backup. */
    public void keepLast(OptionalInt keep) throws IOException {
        if (keep.isPresent() && !KEEP_CHOICES.contains(keep.getAsInt())) {
            throw new IllegalArgumentException("Not one of the offered choices: " + keep.getAsInt());
        }
        change(KEEP, keep.isPresent() ? Integer.toString(keep.getAsInt()) : ALL);
    }

    /** Sets one setting and keeps the others. */
    private void change(String key, String value) throws IOException {
        refuseTheSwingThread();
        try (DatabaseGate.Work ignored = DatabaseGate.enterFolder(location.directory())) {
            Properties settings = read();
            settings.setProperty("format", "1");
            settings.setProperty(key, value);
            write(settings);
        } catch (SQLException paused) {
            throw new IOException("Cannot save the backup settings while the folder is paused", paused);
        }
    }

    /** The file's settings; none if it is missing or cannot be read. */
    private Properties read() {
        Properties settings = new Properties();
        Path file = location.directory().resolve(FILE);
        if (!Files.isRegularFile(file)) return settings;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            settings.load(reader);
            return settings;
        } catch (IOException | IllegalArgumentException unreadable) {
            return new Properties();
        }
    }

    /** Replaces the file in one step, so a crash leaves the old file or the new one, never half of one. */
    private void write(Properties settings) throws IOException {
        Path file = location.directory().resolve(FILE);
        Path temporary = Files.createTempFile(location.directory(), ".backup-settings-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                 Writer writer = Channels.newWriter(channel, StandardCharsets.UTF_8)) {
                settings.store(writer, "Cella: this computer's backup settings");
                writer.flush();
                channel.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void refuseTheSwingThread() {
        if (SwingUtilities.isEventDispatchThread()) throw new IllegalStateException("Never read or write backup settings on the Swing event thread");
    }
}

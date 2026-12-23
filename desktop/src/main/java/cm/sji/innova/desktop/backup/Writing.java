package cm.sji.innova.desktop.backup;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;

/**
 * OFF-03d2: opens a file that a backup or a restore writes: the backup's ZIP, the copy of a chosen backup, and
 * the files unpacked from it. The real one is {@link #FILES}; tests use one that acts like a full disk, to
 * check that nothing half-written stays and the shop is not changed.
 */
@FunctionalInterface
interface Writing {
    Writing FILES = Files::newOutputStream;

    OutputStream open(Path file, OpenOption... options) throws IOException;
}

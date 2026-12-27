package cm.sji.innova.desktop;

import static org.junit.jupiter.api.Assertions.fail;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

/**
 * Test helper: Cella's window goes on reading the shop in the background after a test has seen what it wanted. Call
 * {@link #finish} after each test that opens the window, before JUnit deletes the shop's temporary folder: Windows
 * cannot delete a database that is being read, and a late read can even create it again.
 */
public final class BackgroundWork {
    private static final String OURS = "cm.sji.innova.";

    private BackgroundWork() { }

    /** Waits until none of Cella's code has run on another thread for a quarter of a second. */
    public static void finish() throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        for (int quiet = 0; quiet < 5; quiet = working() ? 0 : quiet + 1) {
            if (System.nanoTime() > end) fail("The window never finished its background work: " + Thread.getAllStackTraces());
            Thread.sleep(50);
            SwingUtilities.invokeAndWait(() -> { });        // an answer may start another read
        }
    }

    private static boolean working() {
        for (Map.Entry<Thread, StackTraceElement[]> thread : Thread.getAllStackTraces().entrySet()) {
            if (thread.getKey() != Thread.currentThread()
                    && Arrays.stream(thread.getValue()).anyMatch(call -> call.getClassName().startsWith(OURS))) return true;
        }
        return false;
    }
}

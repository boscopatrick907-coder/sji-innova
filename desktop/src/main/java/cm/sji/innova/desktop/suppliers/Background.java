package cm.sji.innova.desktop.suppliers;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.SwingWorker;

/** Reads or writes the shop off the event thread, then answers on it, so that the window never freezes. */
final class Background {
    private Background() { }

    static <T> CompletableFuture<Void> run(Callable<T> work, Consumer<T> done, Consumer<Throwable> failed) {
        CompletableFuture<Void> finished = new CompletableFuture<>();
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return work.call(); }

            @Override protected void done() {
                try {
                    done.accept(get());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failed.accept(interrupted);
                } catch (ExecutionException failure) {
                    failed.accept(failure.getCause() == null ? failure : failure.getCause());
                } finally {
                    finished.complete(null);
                }
            }
        }.execute();
        return finished;
    }
}

package burn;

import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.SwingWorker;

/** Create once at startup. Pass the single loaded bundle to the application's controllers. */
public final class SwingModelLoader extends SwingWorker<ModelBundle,Void> {
    private final Path file;
    private final Consumer<ModelBundle> ready;
    private final Consumer<Throwable> failed;

    public SwingModelLoader(Path file, Consumer<ModelBundle> ready, Consumer<Throwable> failed) {
        this.file = file;
        this.ready = ready;
        this.failed = failed;
    }

    @Override protected ModelBundle doInBackground() throws Exception {
        return new ModelRepository().load(file);
    }

    @Override protected void done() {
        if (isCancelled()) return;
        try {
            ready.accept(get());
        } catch (ExecutionException ex) {
            failed.accept(ex.getCause());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            failed.accept(ex);
        }
    }
}

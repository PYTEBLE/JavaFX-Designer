package designer;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;

/** Startet JavaFX einmal je Testlauf und führt Code auf dessen Faden aus. */
final class Fx {
    private static boolean started;

    private Fx() {}

    static synchronized <T> T on(Callable<T> work) throws Exception {
        if (!started) {
            CountDownLatch up = new CountDownLatch(1);
            Platform.startup(up::countDown);
            Platform.setImplicitExit(false);
            if (!up.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("JavaFX startet nicht");
            started = true;
        }
        FutureTask<T> task = new FutureTask<>(work);
        Platform.runLater(task);
        try {
            return task.get(60, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Exception x) throw x;
            if (e.getCause() instanceof Error x) throw x;
            throw e;
        }
    }
}

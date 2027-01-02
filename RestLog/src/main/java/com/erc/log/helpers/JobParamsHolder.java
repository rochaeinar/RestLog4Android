package com.erc.log.helpers;

/**
 * The JobParameters of a running JobIntentService job, shared by its worker and the main thread.
 *
 * <p>Bug (Biblia AIO 80-83, Play: ANR «main thread being blocked» at SafeJobServiceEngineImpl.onStopJob):
 * the worker called {@code JobParameters.dequeueWork()} and {@code completeWork()}, calls into the
 * system's JobScheduler, while holding the lock that onStopJob needs on the main thread to clear the
 * parameters. When the system stopped the job, the main thread waited for the worker, and the worker
 * for the system. Those calls now run on a copy taken under the lock, outside it; a call that races a
 * stop fails with the exceptions the engine already ignores.
 *
 * @param <P> JobParameters (a fake in the tests)
 */
public final class JobParamsHolder<P> {

    /** One call on the parameters, made outside the lock. */
    public interface Call<P, R> {
        R on(P params);
    }

    private final Object lock = new Object();
    private P params;

    public void set(P params) {
        synchronized (lock) {
            this.params = params;
        }
    }

    public void clear() {
        set(null);
    }

    /** Runs {@code call} on the current parameters, without holding the lock; null if the job stopped. */
    public <R> R withParams(Call<P, R> call) {
        P current;
        synchronized (lock) {
            current = params;
        }
        return current == null ? null : call.on(current);
    }
}

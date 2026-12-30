package com.erc.log.helpers;

import java.util.concurrent.Executor;

/**
 * Reads the log configuration away from the main thread as soon as the process starts.
 *
 * <p>The first log of a process read rest-log.json and the preferences and parsed them with
 * Gson on the thread that logged, usually the main thread of a receiver or a job during a cold
 * start; on slow phones that alone took long enough for an ANR (Biblia AIO 80: 53 reports at
 * LogAdapter.deserialize, «slow operations in main thread»). RestLogInitProvider now starts the
 * read here; LogConfiguration.getInstance is synchronized, so a log that comes meanwhile only
 * waits for the read already running.
 */
public final class BackgroundPreload {

    private BackgroundPreload() {
    }

    public static void start(Executor executor, Runnable load) {
        executor.execute(() -> {
            try {
                load.run();
            } catch (Throwable ignored) {
                // The configuration loads again on the first log; a preload never crashes the app.
            }
        });
    }

    /** A daemon thread of its own, at low priority. */
    public static Executor thread(String name) {
        return command -> {
            Thread t = new Thread(command, name);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 1);
            t.start();
        };
    }
}

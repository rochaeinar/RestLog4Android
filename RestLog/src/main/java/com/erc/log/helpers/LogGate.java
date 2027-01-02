package com.erc.log.helpers;

/**
 * Whether a log waits for the configuration or is handed to a background thread.
 *
 * <p>Bug (Biblia AIO 83, Play: ANR «Broadcast of Intent» in DailyReadingReceiver and BootReceiver):
 * the receiver's first {@code Log.w} called {@code LogConfiguration.getInstance} on the main thread
 * while RestLogInitProvider's low-priority preload still held its lock, parsing rest-log.json with
 * Gson on a slow phone; the main thread stayed Blocked until the broadcast timed out. A log that
 * comes on the main thread before the configuration is read is now filtered and written from a
 * background thread, with the time it was logged; any other thread may wait as before.
 */
public final class LogGate {

    private LogGate() {
    }

    /** True when the log must not wait on this thread for the configuration. */
    public static boolean defers(boolean configurationRead, boolean mainThread) {
        return mainThread && !configurationRead;
    }
}

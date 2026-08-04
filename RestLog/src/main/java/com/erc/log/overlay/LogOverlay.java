package com.erc.log.overlay;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import com.erc.log.AppContext;
import com.erc.log.Constants;
import com.erc.log.configuration.Level;

/**
 * Public entry point of the on-device log panel: a floating, draggable console that shows
 * the very same logs the other appenders receive, so a device can be debugged without a
 * cable or a PC attached.
 * <p>
 * It can be turned on from the configuration file:
 * <pre>
 * { "type": "overlay", "keepScreenOn": true, "level": "debug", "maxEntries": 300 }
 * </pre>
 * or programmatically:
 * <pre>
 * LogOverlay.enable(new LogOverlayConfig().keepScreenOn(true).level(Level.DEBUG));
 * </pre>
 * No change to the call sites is needed: {@code Log.d(...)} already feeds the panel,
 * filtered by the same level and filters as every other appender.
 */
public final class LogOverlay {

    private LogOverlay() {
    }

    /** Turns the panel on with default settings. */
    public static void enable() {
        enable(new LogOverlayConfig());
    }

    /**
     * Turns the panel on. Ignored on a non-debuggable build unless the configuration sets
     * {@link LogOverlayConfig#force(boolean)}, so a forgotten call cannot ship a debug
     * panel to users.
     */
    public static void enable(LogOverlayConfig config) {
        LogOverlayConfig effective = config == null ? new LogOverlayConfig() : config;
        if (!effective.isEnabled()) {
            disable();
            return;
        }
        if (!effective.isForce() && !isDebuggable()) {
            Log.i(Constants.TAG, "overlay: skipped on a non-debuggable build (use force(true) to override)");
            return;
        }
        LogOverlayManager.getInstance().enable(effective);
    }

    /** Turns the panel off and drops it from the screen. Collection stops too. */
    public static void disable() {
        LogOverlayManager.getInstance().disable();
    }

    /** Flips the panel on or off, reusing the configuration it was last enabled with. */
    public static void toggle() {
        if (isEnabled()) {
            disable();
        } else {
            enable(LogOverlayManager.getInstance().getConfig());
        }
    }

    /** @return whether the panel is currently collecting and displaying logs. */
    public static boolean isEnabled() {
        return LogOverlayManager.getInstance().isActive();
    }

    /** Empties the panel and its buffer. */
    public static void clear() {
        LogOverlayManager.getInstance().clear();
    }

    /** Freezes the panel so a line can be read while logs keep arriving. */
    public static void setPaused(boolean paused) {
        LogOverlayManager.getInstance().setPaused(paused);
    }

    public static boolean isPaused() {
        return LogOverlayManager.getInstance().isPaused();
    }

    /**
     * Raises or lowers the panel threshold at runtime. Only affects logs from this point
     * on: whatever the previous threshold already rejected was never buffered.
     */
    public static void setLevel(Level level) {
        LogOverlayManager.getInstance().setLevel(level);
    }

    /** Keeps the screen awake while the panel is on screen. */
    public static void setKeepScreenOn(boolean keepScreenOn) {
        LogOverlayManager.getInstance().setKeepScreenOn(keepScreenOn);
    }

    /** Live substring filter over tag and message; {@code null} or empty clears it. */
    public static void setTextFilter(String filter) {
        LogOverlayManager.getInstance().setTextFilter(filter);
    }

    /** Plain-text dump of the lines currently visible. */
    public static String export() {
        return LogOverlayManager.getInstance().exportVisible();
    }

    /**
     * @return whether the app is allowed to draw over other apps, which is what
     * {@link LogOverlayConfig#systemOverlay(boolean)} needs. When it is not granted the
     * panel stays inside the app instead of failing.
     */
    public static boolean canDrawSystemOverlay() {
        return LogOverlayManager.getInstance().canDrawSystemOverlay();
    }

    private static boolean isDebuggable() {
        Context context = AppContext.getContext();
        if (context == null) {
            return false;
        }
        ApplicationInfo info = context.getApplicationInfo();
        return info != null && (info.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }
}

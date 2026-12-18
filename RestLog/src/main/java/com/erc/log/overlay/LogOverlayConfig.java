package com.erc.log.overlay;

import com.erc.log.configuration.Level;

/**
 * Tunables of the on-device log panel. Every value has a sane default, so both the JSON
 * configuration ({@code {"type":"overlay", ...}}) and the programmatic API only need to
 * set what they care about.
 * <p>
 * Fluent setters return {@code this} so the panel can be described in one expression:
 * <pre>
 * LogOverlay.enable(new LogOverlayConfig()
 *         .keepScreenOn(true)
 *         .level(Level.DEBUG)
 *         .maxEntries(500));
 * </pre>
 */
public class LogOverlayConfig {

    /** Panel keeps at most this many entries in memory. */
    static final int DEFAULT_MAX_ENTRIES = 300;

    /** How many past entries to reload from disk the moment the panel is (re)activated. */
    static final int DEFAULT_HISTORY_PRELOAD = 100;

    private boolean enabled = true;
    private boolean keepScreenOn = false;
    private Level level = Level.VERBOSE;
    private int maxEntries = DEFAULT_MAX_ENTRIES;
    private float opacity = 0.75f;
    private int textSize = 11;
    private boolean startCollapsed = false;
    private boolean rememberPosition = true;
    private boolean systemOverlay = false;
    private boolean force = false;
    private int historyPreload = DEFAULT_HISTORY_PRELOAD;

    public LogOverlayConfig() {
    }

    /** Copy constructor: the manager keeps its own snapshot of whatever the caller passed. */
    public LogOverlayConfig(LogOverlayConfig other) {
        if (other == null) {
            return;
        }
        this.enabled = other.enabled;
        this.keepScreenOn = other.keepScreenOn;
        this.level = other.level;
        this.maxEntries = other.maxEntries;
        this.opacity = other.opacity;
        this.textSize = other.textSize;
        this.startCollapsed = other.startCollapsed;
        this.rememberPosition = other.rememberPosition;
        this.systemOverlay = other.systemOverlay;
        this.force = other.force;
        this.historyPreload = other.historyPreload;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public LogOverlayConfig enabled(boolean enabled) {
        this.enabled = enabled;
        return this;
    }

    public boolean isKeepScreenOn() {
        return keepScreenOn;
    }

    /** Keeps the display awake while the panel is attached, so logs can be watched hands-free. */
    public LogOverlayConfig keepScreenOn(boolean keepScreenOn) {
        this.keepScreenOn = keepScreenOn;
        return this;
    }

    public Level getLevel() {
        return level;
    }

    /**
     * Panel-only threshold. It can be stricter than the global one, never looser: a log
     * discarded by {@code LogConfiguration.level} never reaches any appender.
     */
    public LogOverlayConfig level(Level level) {
        if (level != null) {
            this.level = level;
        }
        return this;
    }

    public int getMaxEntries() {
        return maxEntries;
    }

    public LogOverlayConfig maxEntries(int maxEntries) {
        this.maxEntries = Math.max(10, maxEntries);
        return this;
    }

    public float getOpacity() {
        return opacity;
    }

    /** Background opacity of the panel, 0 (invisible) to 1 (solid). */
    public LogOverlayConfig opacity(float opacity) {
        this.opacity = Math.min(1f, Math.max(0.1f, opacity));
        return this;
    }

    public int getTextSize() {
        return textSize;
    }

    public LogOverlayConfig textSize(int textSize) {
        this.textSize = Math.min(24, Math.max(6, textSize));
        return this;
    }

    public boolean isStartCollapsed() {
        return startCollapsed;
    }

    /** Starts as a small draggable bubble; a tap expands it into the full panel. */
    public LogOverlayConfig startCollapsed(boolean startCollapsed) {
        this.startCollapsed = startCollapsed;
        return this;
    }

    public boolean isRememberPosition() {
        return rememberPosition;
    }

    /** Persists position, size and collapsed state across launches. */
    public LogOverlayConfig rememberPosition(boolean rememberPosition) {
        this.rememberPosition = rememberPosition;
        return this;
    }

    public boolean isSystemOverlay() {
        return systemOverlay;
    }

    /**
     * Draws the panel through the {@code WindowManager} so it survives on top of other
     * apps. Requires the user to grant {@code SYSTEM_ALERT_WINDOW}; when the permission is
     * missing the panel silently falls back to the in-activity host.
     *
     * @see LogOverlay#canDrawSystemOverlay()
     */
    public LogOverlayConfig systemOverlay(boolean systemOverlay) {
        this.systemOverlay = systemOverlay;
        return this;
    }

    public boolean isForce() {
        return force;
    }

    /**
     * Shows the panel even on a non-debuggable build. Off by default so a forgotten
     * {@code enable()} can never leak the panel into production.
     */
    public LogOverlayConfig force(boolean force) {
        this.force = force;
        return this;
    }

    public int getHistoryPreload() {
        return historyPreload;
    }

    /**
     * How many past entries to reload from the panel's own persisted history right after
     * activation, so it is not empty on first open or after an app restart. {@code 0} turns
     * preloading off. Capped at {@link #maxEntries}: no point loading more than the buffer
     * can hold.
     */
    public LogOverlayConfig historyPreload(int historyPreload) {
        this.historyPreload = Math.max(0, historyPreload);
        return this;
    }
}

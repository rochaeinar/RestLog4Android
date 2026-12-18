package com.erc.log.appenders;

import com.erc.log.configuration.Level;
import com.erc.log.containers.LOG;
import com.erc.log.overlay.LogOverlay;
import com.erc.log.overlay.LogOverlayConfig;
import com.erc.log.overlay.LogOverlayManager;

import java.util.List;

/**
 * Feeds the on-device log panel. Being a regular appender means the panel receives exactly
 * what the file or the REST appender receive — already filtered by the global level and by
 * the configured {@code filters} — with no change to any call site.
 * <p>
 * Fields are wrapper types on purpose: Gson leaves an absent JSON key as {@code null},
 * which is how an omitted setting is told apart from one explicitly set to {@code 0} or
 * {@code false}. Only the keys actually present override the defaults.
 */
public class OverlayAppender extends BaseAppender {

    private Boolean enabled;
    private Boolean keepScreenOn;
    private String level;
    private Integer maxEntries;
    private Float opacity;
    private Integer textSize;
    private Boolean startCollapsed;
    private Boolean rememberPosition;
    private Boolean systemOverlay;
    private Boolean force;
    private Integer historyPreload;

    /** The panel is switched on the first time a log reaches it, never at parse time. */
    private transient boolean bound;

    public OverlayAppender() {
    }

    @Override
    public void append(LOG log) {
        bind();
        LogOverlayManager.getInstance().offer(log);
    }

    @Override
    public void append(List<LOG> logs) {
        if (logs == null || logs.isEmpty()) {
            return;
        }
        bind();
        LogOverlayManager manager = LogOverlayManager.getInstance();
        for (LOG log : logs) {
            manager.offer(log);
        }
    }

    /**
     * Activates the panel from this appender's JSON settings. Deferred to the first append
     * because Gson populates the fields after construction, and because at parse time there
     * is usually no activity to host the panel yet.
     */
    private void bind() {
        if (bound) {
            return;
        }
        bound = true;
        if (enabled != null && !enabled) {
            return;
        }
        if (!LogOverlay.isEnabled()) {
            LogOverlay.enable(toConfig());
        }
    }

    private LogOverlayConfig toConfig() {
        LogOverlayConfig config = new LogOverlayConfig();
        if (keepScreenOn != null) {
            config.keepScreenOn(keepScreenOn);
        }
        if (level != null) {
            config.level(parseLevel(level));
        }
        if (maxEntries != null) {
            config.maxEntries(maxEntries);
        }
        if (opacity != null) {
            config.opacity(opacity);
        }
        if (textSize != null) {
            config.textSize(textSize);
        }
        if (startCollapsed != null) {
            config.startCollapsed(startCollapsed);
        }
        if (rememberPosition != null) {
            config.rememberPosition(rememberPosition);
        }
        if (systemOverlay != null) {
            config.systemOverlay(systemOverlay);
        }
        if (force != null) {
            config.force(force);
        }
        if (historyPreload != null) {
            config.historyPreload(historyPreload);
        }
        return config;
    }

    private Level parseLevel(String value) {
        try {
            return Level.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            // Unknown name: keep the default instead of silencing the panel.
            return null;
        }
    }
}

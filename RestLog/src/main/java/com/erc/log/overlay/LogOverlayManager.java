package com.erc.log.overlay;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.erc.log.AppContext;
import com.erc.log.Constants;
import com.erc.log.appenders.AppenderType;
import com.erc.log.appenders.BaseAppender;
import com.erc.log.appenders.LogcatAppender;
import com.erc.log.appenders.OverlayAppender;
import com.erc.log.configuration.Level;
import com.erc.log.configuration.LogConfiguration;
import com.erc.log.containers.LOG;
import com.erc.log.model.LogModel;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Owns the state of the on-device log panel: the ring buffer, the host window and the
 * lifecycle plumbing that re-attaches the panel to whatever activity is in foreground.
 * <p>
 * The buffer lives here (not in the view) on purpose: an activity recreation — a rotation,
 * a navigation — throws the view away, and the history has to survive it.
 * <p>
 * Nothing in this package ever calls {@code com.erc.log.Log}: a panel that logged through
 * RestLog would feed itself. Internal problems go to {@code android.util.Log}.
 */
public final class LogOverlayManager implements Application.ActivityLifecycleCallbacks {

    /** Repaints are coalesced into one pass per window, so a log storm cannot drop frames. */
    private static final long FLUSH_DELAY_MS = 60;

    /** Upper bound for the shared text; {@code EXTRA_TEXT} beyond this risks a binder failure. */
    private static final int SHARE_MAX_CHARS = 200_000;

    private static LogOverlayManager instance;

    /** One immutable line of the panel. */
    public static final class Entry {
        public final long date;
        public final int level;
        public final String tag;
        public final String message;

        Entry(LOG log) {
            this.date = log.date;
            this.level = log.level;
            this.tag = log.tag;
            this.message = log.message;
        }
    }

    private final Object lock = new Object();
    private final Deque<Entry> buffer = new ArrayDeque<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final OverlayHistoryStore historyStore = new OverlayHistoryStore();

    private LogOverlayConfig config = new LogOverlayConfig();
    private boolean active;
    private boolean paused;
    private boolean lifecycleRegistered;
    private boolean flushScheduled;
    private String textFilter = "";

    private WeakReference<Activity> currentActivity = new WeakReference<>(null);
    private LogOverlayView view;
    /** True while the view is hosted by the WindowManager instead of an activity. */
    private boolean hostedBySystemWindow;

    private final Runnable flushRunnable = new Runnable() {
        @Override
        public void run() {
            synchronized (lock) {
                flushScheduled = false;
            }
            deliverPending();
        }
    };

    private LogOverlayManager() {
    }

    public static synchronized LogOverlayManager getInstance() {
        if (instance == null) {
            instance = new LogOverlayManager();
        }
        return instance;
    }

    // ------------------------------------------------------------------
    // Activation
    // ------------------------------------------------------------------

    /** @return {@code true} while the panel is collecting logs. */
    public boolean isActive() {
        synchronized (lock) {
            return active;
        }
    }

    public LogOverlayConfig getConfig() {
        synchronized (lock) {
            return config;
        }
    }

    /**
     * Turns the panel on with the given configuration. Safe to call repeatedly: a second
     * call re-configures the live panel instead of stacking a new one.
     */
    public void enable(LogOverlayConfig newConfig) {
        LogOverlayConfig snapshot = new LogOverlayConfig(newConfig);
        boolean shouldPreload;
        synchronized (lock) {
            config = snapshot;
            active = true;
            trimLocked();
            // Only seed from disk on a genuinely fresh activation (first-ever enable, or the
            // first one after an app restart). If the buffer already has live entries - e.g.
            // disable() then enable() again within the same process - reloading history would
            // just duplicate what is already there.
            shouldPreload = buffer.isEmpty();
        }
        registerLifecycle();
        if (shouldPreload && snapshot.getHistoryPreload() > 0) {
            preloadHistory(Math.min(snapshot.getHistoryPreload(), snapshot.getMaxEntries()));
        }
        runOnMain(new Runnable() {
            @Override
            public void run() {
                attach();
                LogOverlayView v = view;
                if (v != null) {
                    v.applyConfig(getConfig());
                    rebuildView();
                }
            }
        });
    }

    /**
     * Reloads the last {@code limit} persisted entries so the panel is not empty right after
     * activation. Runs off the calling thread - a DB read should never block {@link #enable}.
     */
    private void preloadHistory(final int limit) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<LOG> logs = historyStore.getLast(limit);
                if (logs.isEmpty()) {
                    return;
                }
                synchronized (lock) {
                    if (!buffer.isEmpty()) {
                        // Lost the race against a live log (or a second enable()); the
                        // buffer already reflects reality, don't prepend stale history.
                        return;
                    }
                    for (LOG log : logs) {
                        buffer.add(new Entry(log));
                    }
                    trimLocked();
                }
                runOnMain(new Runnable() {
                    @Override
                    public void run() {
                        rebuildView();
                    }
                });
            }
        }, "RestLog-OverlayHistoryPreload").start();
    }

    public void disable() {
        synchronized (lock) {
            active = false;
        }
        runOnMain(new Runnable() {
            @Override
            public void run() {
                detach();
            }
        });
    }

    // ------------------------------------------------------------------
    // Ingestion (called from the dispatcher thread)
    // ------------------------------------------------------------------

    /**
     * Accepts a log coming from {@link com.erc.log.appenders.OverlayAppender}. Runs on the
     * dispatcher thread: it touches the buffer, persists a copy for {@link #preloadHistory}
     * to find after a restart, and schedules a repaint.
     */
    public void offer(LOG log) {
        if (log == null) {
            return;
        }
        boolean schedule = false;
        synchronized (lock) {
            if (!active || !passesLevelLocked(log.level)) {
                return;
            }
            buffer.add(new Entry(log));
            trimLocked();
            if (!flushScheduled) {
                flushScheduled = true;
                schedule = true;
            }
        }
        historyStore.add(log);
        if (schedule) {
            mainHandler.postDelayed(flushRunnable, FLUSH_DELAY_MS);
        }
    }

    /** Panel threshold: same convention as the global one — a higher value is more verbose. */
    private boolean passesLevelLocked(int logLevel) {
        return config.getLevel().value() >= logLevel;
    }

    private void trimLocked() {
        int max = config.getMaxEntries();
        while (buffer.size() > max) {
            buffer.removeFirst();
        }
    }

    // ------------------------------------------------------------------
    // Panel controls
    // ------------------------------------------------------------------

    public void clear() {
        synchronized (lock) {
            buffer.clear();
        }
        runOnMain(new Runnable() {
            @Override
            public void run() {
                rebuildView();
            }
        });
    }

    /**
     * Clears the panel and wipes its persisted history too, so a restart does not bring the
     * just-cleared entries back via {@link #preloadHistory}. The delete runs on a background
     * thread: it hits SQLite directly and this can be called from the main thread.
     */
    public void clearAll() {
        synchronized (lock) {
            buffer.clear();
        }
        runOnMain(new Runnable() {
            @Override
            public void run() {
                rebuildView();
            }
        });
        new Thread(new Runnable() {
            @Override
            public void run() {
                historyStore.clear();
            }
        }, "RestLog-ClearAll").start();
    }

    public boolean isPaused() {
        synchronized (lock) {
            return paused;
        }
    }

    /** Freezes the panel so a line can be read while logs keep piling up in the buffer. */
    public void setPaused(boolean value) {
        synchronized (lock) {
            paused = value;
        }
        if (!value) {
            runOnMain(new Runnable() {
                @Override
                public void run() {
                    rebuildView();
                }
            });
        }
    }

    public String getTextFilter() {
        synchronized (lock) {
            return textFilter;
        }
    }

    /** Live substring filter over tag and message. Empty string shows everything. */
    public void setTextFilter(String value) {
        synchronized (lock) {
            textFilter = value == null ? "" : value.trim().toLowerCase();
        }
        runOnMain(new Runnable() {
            @Override
            public void run() {
                rebuildView();
            }
        });
    }

    public void setLevel(Level level) {
        synchronized (lock) {
            config.level(level);
        }
        runOnMain(new Runnable() {
            @Override
            public void run() {
                rebuildView();
            }
        });
    }

    public void setKeepScreenOn(boolean keepScreenOn) {
        synchronized (lock) {
            config.keepScreenOn(keepScreenOn);
        }
        runOnMain(new Runnable() {
            @Override
            public void run() {
                LogOverlayView v = view;
                if (v != null) {
                    v.applyConfig(getConfig());
                }
            }
        });
    }

    /** Entries currently visible, i.e. the buffer minus whatever the filters reject. */
    private List<Entry> visibleEntries() {
        List<Entry> out = new ArrayList<>();
        synchronized (lock) {
            String filter = textFilter;
            for (Entry entry : buffer) {
                if (matches(entry, filter)) {
                    out.add(entry);
                }
            }
        }
        return out;
    }

    private boolean matches(Entry entry, String filter) {
        if (!passesLevelLocked(entry.level)) {
            return false;
        }
        if (filter.isEmpty()) {
            return true;
        }
        return (entry.message != null && entry.message.toLowerCase().contains(filter))
                || (entry.tag != null && entry.tag.toLowerCase().contains(filter));
    }

    /** Plain-text dump of what the panel shows, for the share action. */
    String exportVisible() {
        StringBuilder sb = new StringBuilder();
        for (Entry entry : visibleEntries()) {
            sb.append(LogOverlayView.formatLine(entry)).append('\n');
        }
        if (sb.length() > SHARE_MAX_CHARS) {
            sb.delete(0, sb.length() - SHARE_MAX_CHARS);
        }
        return sb.toString();
    }

    void share() {
        String body = exportVisible();
        if (body.isEmpty()) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, "RestLog");
        intent.putExtra(Intent.EXTRA_TEXT, body);
        Intent chooser = Intent.createChooser(intent, "RestLog");

        Activity activity = currentActivity.get();
        try {
            if (activity != null && !activity.isFinishing()) {
                activity.startActivity(chooser);
            } else {
                Context context = AppContext.getContext();
                if (context == null) {
                    return;
                }
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(chooser);
            }
        } catch (Exception e) {
            Log.w(Constants.TAG, "overlay: share failed - " + e.getMessage());
        }
    }

    /**
     * Dumps every log currently held in the panel's buffer (not filtered by the text/level
     * filter the user may have typed - that's what {@link #exportVisible()} is for) to a
     * text file in the device's Downloads folder. Runs entirely off the main thread: writing
     * a file can take a while with a large history.
     * <p>
     * This intentionally reads the in-memory buffer, not {@link LogModel}'s database: that
     * table is only ever populated by {@code RestAppender}'s forwarding queue, which is
     * unrelated to the overlay panel and normally empty, so reading from it produced an
     * empty export file regardless of how many logs the panel had collected.
     *
     * @param deleteAfterExport when {@code true}, the buffer is cleared once the file has
     *                          been written successfully; a failed export never deletes.
     */
    public void downloadLogs(final boolean deleteAfterExport) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean success = exportLogsToDownloads();
                if (success && deleteAfterExport) {
                    synchronized (lock) {
                        buffer.clear();
                    }
                }
                final boolean deleted = success && deleteAfterExport;
                runOnMain(new Runnable() {
                    @Override
                    public void run() {
                        if (deleted) {
                            rebuildView();
                        }
                        notifyDownloadResult(success);
                    }
                });
            }
        }, "RestLog-Download").start();
    }

    private boolean exportLogsToDownloads() {
        StringBuilder sb = new StringBuilder();
        synchronized (lock) {
            for (Entry entry : buffer) {
                sb.append(LogOverlayView.formatLine(entry)).append('\n');
            }
        }
        File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        String fileName = "restlog_"
                + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".txt";
        try {
            if (!downloadsDir.exists()) {
                downloadsDir.mkdirs();
            }
            FileOutputStream out = new FileOutputStream(new File(downloadsDir, fileName));
            try {
                out.write(sb.toString().getBytes());
            } finally {
                out.close();
            }
            return true;
        } catch (Exception e) {
            Log.w(Constants.TAG, "overlay: downloadLogs write failed - " + e.getMessage());
            return false;
        }
    }

    private void notifyDownloadResult(boolean success) {
        Context context = AppContext.getContext();
        if (context == null) {
            return;
        }
        Toast.makeText(context,
                success ? "RestLog: logs exported to Downloads" : "RestLog: export failed",
                Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    /** Scheduled repaint after new logs arrived. Does nothing while the panel is frozen. */
    private void deliverPending() {
        if (isPaused()) {
            return;
        }
        rebuildView();
    }

    /**
     * Repaints unconditionally, including while paused: a filter or level change is an
     * explicit request to see something different, not an automatic update.
     */
    private void rebuildView() {
        LogOverlayView v = view;
        if (v != null) {
            v.render(visibleEntries());
        }
    }

    // ------------------------------------------------------------------
    // Hosting
    // ------------------------------------------------------------------

    /**
     * Starts tracking which activity is in foreground. Called at process start so the panel
     * knows where to attach the moment it is enabled — waiting until {@code enable()} would
     * miss the {@code onResume()} that already happened, leaving the panel invisible until
     * the next activity change.
     */
    public void installLifecycleTracking() {
        registerLifecycle();
    }

    private void registerLifecycle() {
        if (lifecycleRegistered) {
            return;
        }
        Application application = resolveApplication();
        if (application == null) {
            Log.w(Constants.TAG, "overlay: no Application available, panel cannot follow activities");
            return;
        }
        application.registerActivityLifecycleCallbacks(this);
        lifecycleRegistered = true;
    }

    private Application resolveApplication() {
        Context context = AppContext.getContext();
        if (context instanceof Application) {
            return (Application) context;
        }
        if (context != null && context.getApplicationContext() instanceof Application) {
            return (Application) context.getApplicationContext();
        }
        return null;
    }

    /** Attaches the panel to the best host available: the system window or the foreground activity. */
    private void attach() {
        if (!isActive()) {
            return;
        }
        if (getConfig().isSystemOverlay() && canDrawSystemOverlay()) {
            attachToSystemWindow();
        } else {
            attachToActivity(currentActivity.get());
        }
    }

    private void attachToActivity(Activity activity) {
        if (activity == null || activity.isFinishing() || hostedBySystemWindow) {
            return;
        }
        ViewGroup host = activity.findViewById(android.R.id.content);
        if (host == null) {
            return;
        }
        LogOverlayView v = view;
        if (v != null && v.getParent() == host) {
            return;
        }
        detach();
        v = new LogOverlayView(activity, this);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.TOP | Gravity.START;
        host.addView(v, params);
        view = v;
        v.applyConfig(getConfig());
        v.render(visibleEntries());
    }

    private void attachToSystemWindow() {
        if (hostedBySystemWindow && view != null) {
            return;
        }
        Context context = AppContext.getContext();
        WindowManager windowManager = windowManager(context);
        if (windowManager == null) {
            return;
        }
        detach();
        LogOverlayView v = new LogOverlayView(context, this);
        try {
            windowManager.addView(v, v.buildSystemWindowParams());
        } catch (Exception e) {
            // Permission revoked between the check and the call, or a manufacturer quirk:
            // fall back to the activity host rather than losing the panel.
            Log.w(Constants.TAG, "overlay: system window rejected - " + e.getMessage());
            attachToActivity(currentActivity.get());
            return;
        }
        view = v;
        hostedBySystemWindow = true;
        v.applyConfig(getConfig());
        v.render(visibleEntries());
    }

    private void detach() {
        LogOverlayView v = view;
        if (v == null) {
            return;
        }
        view = null;
        if (hostedBySystemWindow) {
            WindowManager windowManager = windowManager(AppContext.getContext());
            if (windowManager != null) {
                try {
                    windowManager.removeViewImmediate(v);
                } catch (Exception ignored) {
                    // Already gone.
                }
            }
            hostedBySystemWindow = false;
        }
        // Unconditionally, and after the branch above: dropping the reference without
        // taking the view off its parent would leave a stale panel painted on screen while
        // a new one is attached over it.
        if (v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    boolean isHostedBySystemWindow() {
        return hostedBySystemWindow;
    }

    private WindowManager windowManager(Context context) {
        if (context == null) {
            return null;
        }
        return (WindowManager) context.getApplicationContext().getSystemService(Context.WINDOW_SERVICE);
    }

    /** @return whether the app may draw over other apps right now. */
    public boolean canDrawSystemOverlay() {
        Context context = AppContext.getContext();
        if (context == null) {
            return false;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        return Settings.canDrawOverlays(context);
    }

    private void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            mainHandler.post(action);
        }
    }

    // ------------------------------------------------------------------
    // ActivityLifecycleCallbacks
    // ------------------------------------------------------------------

    @Override
    public void onActivityResumed(Activity activity) {
        currentActivity = new WeakReference<>(activity);
        if (isActive()) {
            attach();
        }
    }

    @Override
    public void onActivityPaused(Activity activity) {
        if (currentActivity.get() == activity && !hostedBySystemWindow) {
            detach();
        }
    }

    @Override
    public void onActivityDestroyed(Activity activity) {
        if (currentActivity.get() == activity) {
            currentActivity = new WeakReference<>(null);
        }
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
    }

    @Override
    public void onActivityStarted(Activity activity) {
    }

    @Override
    public void onActivityStopped(Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
    }

    // ------------------------------------------------------------------
    // Configuration bridge
    // ------------------------------------------------------------------

    /**
     * Makes sure an {@code OVERLAY} appender is part of the running configuration, so a
     * purely programmatic {@code LogOverlay.enable()} — with nothing declared in
     * {@code rest-log.json} — still receives logs. Called by
     * {@link com.erc.log.appenders.AvailableAppenders} on every dispatch: cheap when there
     * is nothing to do, and idempotent. Re-running it also repairs the injection after a
     * configuration reload, which rebuilds the appender list from scratch.
     */
    public void ensureAppenderRegistered() {
        if (!isActive()) {
            return;
        }
        Context context = AppContext.getContext();
        if (context == null) {
            return;
        }
        synchronized (lock) {
            LogConfiguration configuration = LogConfiguration.getInstance(context);
            // Checked by class, not by type: an appender whose type was left unset would
            // never be found by getAppender(), and this method would then inject a fresh
            // one on every single dispatch — delivering each log once per copy.
            for (BaseAppender appender : configuration.getAppenders()) {
                if (appender instanceof OverlayAppender) {
                    return;
                }
            }
            // An empty appender list means "fall back to logcat"; adding ours to it would
            // silently take logcat away, so make that default explicit first.
            if (configuration.getAppenders().isEmpty()) {
                configuration.addAppender(typed(new LogcatAppender(), AppenderType.LOGCAT));
            }
            configuration.addAppender(typed(new OverlayAppender(), AppenderType.OVERLAY));
        }
    }

    /**
     * Appenders built by hand need their type set explicitly: only
     * {@link com.erc.log.appenders.AppenderFactory} does it when parsing the configuration
     * file, and {@code LogConfiguration.getAppender(...)} looks appenders up by type.
     */
    private BaseAppender typed(BaseAppender appender, AppenderType type) {
        appender.setType(type);
        return appender;
    }
}

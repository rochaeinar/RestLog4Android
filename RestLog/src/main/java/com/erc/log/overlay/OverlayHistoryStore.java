package com.erc.log.overlay;

import android.util.Log;

import com.erc.dal.DB;
import com.erc.dal.Options;
import com.erc.dal.upgrade.DBConfig;
import com.erc.log.AppContext;
import com.erc.log.Constants;
import com.erc.log.containers.LOG;
import com.erc.log.helpers.Util;

import java.util.ArrayList;
import java.util.Collections;

/**
 * Small, self-contained persisted history for the overlay panel, independent of whichever
 * appenders (file / database / rest) the host app has configured for itself.
 * <p>
 * Without this, the panel started empty on every fresh app process - re-enabling it (e.g. on
 * app restart, once unlocked) showed nothing until a new log actually arrived, because the
 * live {@code buffer} in {@link LogOverlayManager} only lives in memory. This gives it its
 * own tiny database (a table it owns exclusively), written to on every log the panel accepts,
 * so a handful of recent entries can be reloaded to seed the buffer right after activation.
 */
final class OverlayHistoryStore {

    private static final String DATABASE_NAME = "restlog_overlay_history.db";
    private static final int DATABASE_VERSION = 1;

    /** Rows beyond this are pruned regardless of what any single panel asks to preload. */
    private static final int HARD_CAP = 500;

    /** Trim on every Nth insert rather than every insert - a delete is not free. */
    private static final int TRIM_EVERY = 20;

    private static volatile DB db;

    private int insertsSinceTrim;

    private static DB getDb() {
        if (db == null) {
            synchronized (OverlayHistoryStore.class) {
                if (db == null) {
                    DBConfig dbConfig = new DBConfig(AppContext.getContext(), DATABASE_NAME, DATABASE_VERSION,
                            Util.getAppPath(AppContext.getContext()));
                    dbConfig.setPackageFilter("com.erc.log");
                    db = new DB(dbConfig);
                }
            }
        }
        return db;
    }

    /**
     * Persists one accepted log. Called from wherever {@link LogOverlayManager#offer} runs
     * (the dispatcher thread), so a blocking write here is the same tradeoff every other
     * appender already makes.
     * <p>
     * The same {@code LOG} instance is shared with every other appender in the dispatch
     * chain, and {@code DB.save} treats a non-zero id as "update that row" rather than
     * "insert a new one" - so if a database appender already ran first and stamped its own
     * (unrelated) id onto this object, saving it as-is here could silently overwrite an
     * unrelated row in this store's own, separate database. The id is reset to 0 for the
     * duration of this call, and restored right after, so this store always assigns its own
     * id and never touches - or is confused by - one that belongs to another appender's db.
     */
    void add(LOG log) {
        long originalId = log.id;
        log.id = 0;
        try {
            getDb().save(log);
            if (++insertsSinceTrim >= TRIM_EVERY) {
                insertsSinceTrim = 0;
                trim();
            }
        } catch (Exception e) {
            Log.w(Constants.TAG, "overlay: history persist failed - " + e.getMessage());
        } finally {
            log.id = originalId;
        }
    }

    private void trim() {
        try {
            getDb().execSQL("DELETE FROM LOG WHERE id NOT IN (SELECT id FROM LOG ORDER BY date DESC LIMIT " + HARD_CAP + ")");
        } catch (Exception e) {
            Log.w(Constants.TAG, "overlay: history trim failed - " + e.getMessage());
        }
    }

    /** Last {@code limit} entries, oldest first - ready to drop straight into the buffer. */
    ArrayList<LOG> getLast(int limit) {
        try {
            Options options = new Options();
            options.orderBy("date", false);
            options.limit(limit);
            ArrayList<LOG> logs = getDb().getAll(LOG.class, options);
            Collections.reverse(logs);
            return logs;
        } catch (Exception e) {
            Log.w(Constants.TAG, "overlay: history read failed - " + e.getMessage());
            return new ArrayList<>();
        }
    }

    void clear() {
        try {
            getDb().execSQL("DELETE FROM LOG");
        } catch (Exception e) {
            Log.w(Constants.TAG, "overlay: history clear failed - " + e.getMessage());
        }
    }
}

package com.erc.log;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;

import com.erc.log.configuration.LogConfiguration;
import com.erc.log.helpers.AlarmHelper;
import com.erc.log.helpers.BackgroundPreload;
import com.erc.log.overlay.LogOverlayManager;

public class RestLogInitProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return false;
    }

    @Override
    public void attachInfo(Context context, ProviderInfo providerInfo) {
        if (providerInfo == null) {
            throw new NullPointerException("YourLibraryInitProvider ProviderInfo cannot be null.");
        }
        // So if the authorities equal the library internal ones, the developer forgot to set his applicationId
        if ("<your-library-applicationid>.yourlibraryinitprovider".equals(providerInfo.authority)) {
            throw new IllegalStateException("Incorrect provider authority in manifest. Most likely due to a "
                    + "missing applicationId variable in application\'s build.gradle.");
        }

        AppContext.setContext(context);
        // Read the configuration now, off the main thread (BackgroundPreload).
        final Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        BackgroundPreload.start(BackgroundPreload.thread("restlog-preload"),
                () -> LogConfiguration.getInstance(appContext));
        AlarmHelper.setAlarm(context);
        // Track the foreground activity from process start; the log panel needs a host the
        // moment it is enabled, which may be long after the first activity resumed.
        LogOverlayManager.getInstance().installLifecycleTracking();
        super.attachInfo(context, providerInfo);
    }


    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }


    @Override
    public String getType(Uri uri) {
        return null;
    }


    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}

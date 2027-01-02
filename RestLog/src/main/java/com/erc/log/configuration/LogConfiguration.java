package com.erc.log.configuration;

import android.content.Context;

import com.erc.log.AppContext;
import com.erc.log.appenders.AppenderType;
import com.erc.log.appenders.BaseAppender;
import com.erc.log.helpers.AssetsHelper;
import com.erc.log.helpers.Preferences;
import com.erc.log.helpers.StringUtil;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.ArrayList;

public class LogConfiguration {
    private boolean enabled;
    private boolean avoidDuplicated;
    private int maxFileSizeMb;
    private long maxRecordNumber;
    private Level level;
    private int deleteAfter;
    private String tag;

    private ArrayList<BaseAppender> appenders;
    private ArrayList<Filter> filters;

    private static final String FILE_NAME = "rest-log.json";

    // volatile: peek() reads it without the lock.
    private static volatile LogConfiguration ourInstance;

    public static synchronized LogConfiguration getInstance(Context context) {
        if (ourInstance == null) {
            if (context == null) {
                // No context yet: RestLogInitProvider did not run in this process (Android
                // starts some processes without the app's content providers, e.g. for a
                // backup, and a job or receiver can still log there). The configuration
                // cannot be read: logging is off for that call, and the real configuration
                // loads on the first call that has a context. It crashed before
                // (NullPointerException in AssetsHelper.readTextFromAssets).
                return withoutContext();
            }
            loadConfiguration(context);
        }
        return ourInstance;
    }

    /** The configuration if it was already read, else null; never waits for the lock. */
    public static LogConfiguration peek() {
        return ourInstance;
    }

    /** The configuration when there is no context to read it: nothing is logged. */
    static LogConfiguration withoutContext() {
        LogConfiguration configuration = new LogConfiguration();
        configuration.enabled = false;
        return configuration;
    }

    public static synchronized void clear() {
        ourInstance = null;
    }

    private LogConfiguration() {
        enabled = true;
        level = Level.VERBOSE;
        filters = new ArrayList<>();
        appenders = new ArrayList<>();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        saveConfiguration();
    }

    public boolean isAvoidDuplicated() {
        return avoidDuplicated;
    }

    public void setAvoidDuplicated(boolean avoidDuplicated) {
        this.avoidDuplicated = avoidDuplicated;
        saveConfiguration();
    }

    public int getMaxFileSizeMb() {
        return maxFileSizeMb;
    }

    public void setMaxFileSizeMb(int maxFileSizeMb) {
        this.maxFileSizeMb = maxFileSizeMb;
        saveConfiguration();
    }

    public long getMaxRecordNumber() {
        return maxRecordNumber;
    }

    public void setMaxRecordNumber(long maxRecordNumber) {
        this.maxRecordNumber = maxRecordNumber;
        saveConfiguration();
    }

    public Level getLevel() {
        return level;
    }

    public void setLevel(Level level) {
        this.level = level;
    }

    public int getDeleteAfter() {
        return deleteAfter;
    }

    public void setDeleteAfter(int deleteAfter) {
        this.deleteAfter = deleteAfter;
    }

    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }


    public ArrayList<BaseAppender> getAppenders() {
        return appenders;
    }

    public BaseAppender getAppender(AppenderType appenderType) {

        for (BaseAppender appender : appenders) {
            if (appender.getType() == appenderType) {
                return appender;
            }
        }
        return null;
    }

    public void addAppender(BaseAppender appender) {
        this.appenders.add(appender);
    }

    public void setAppenders(ArrayList<BaseAppender> appenders) {
        this.appenders = appenders;
    }

    public ArrayList<Filter> getFilters() {
        return filters;
    }

    public void setFilters(ArrayList<Filter> filters) {
        this.filters = filters;
    }

    public void addFilter(Filter filter) {
        this.filters.add(filter);
    }

    private static LogConfiguration loadDefaultConfiguration() {
        return new LogConfiguration();
    }

    private static synchronized void loadConfiguration(Context context) {
        String jsonFile = null;
        String jsonFilePreferences = Preferences.get(context, Preferences.JSON_CONFIGURATION, "");
        String jsonFileAssets = AssetsHelper.readTextFromAssets(context, FILE_NAME);
        String jsonFileAssetsPreference = Preferences.get(AppContext.getContext(), Preferences.JSON_CONFIGURATION_ASSETS, "");

        if (StringUtil.isNullOrEmpty(jsonFilePreferences) && StringUtil.isNullOrEmpty(jsonFileAssets)) {
            ourInstance = loadDefaultConfiguration();
        } else {
            if (isANewJsonFileVersion(jsonFileAssets, jsonFileAssetsPreference)) {
                Preferences.set(AppContext.getContext(), Preferences.JSON_CONFIGURATION_ASSETS, jsonFileAssets);
                if (!StringUtil.isNullOrEmpty(jsonFileAssets)) {
                    jsonFile = jsonFileAssets;
                } else {
                    jsonFile = jsonFilePreferences;
                }
            } else {
                if (!StringUtil.isNullOrEmpty(jsonFilePreferences)) {
                    jsonFile = jsonFilePreferences;
                } else {
                    jsonFile = jsonFileAssets;
                }
            }
        }

        if (jsonFile != null) {
            String dateFormat = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'";
            Gson gson = new GsonBuilder()
                    .setDateFormat(dateFormat)
                    .registerTypeAdapter(LogConfiguration.class, new LogAdapter())
                    .create();
            ourInstance = gson.fromJson(jsonFile, LogConfiguration.class);
        }
    }

    private static boolean isANewJsonFileVersion(String jsonFileAssets, String jsonFileAssetsPreference) {
        return !(StringUtil.isNullOrEmpty(jsonFileAssets)
                || jsonFileAssetsPreference.equalsIgnoreCase(jsonFileAssets));
    }

    private void saveConfiguration() {
        String dateFormat = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'";
        Gson gson = new GsonBuilder().setDateFormat(dateFormat).create();
        String jsonString = gson.toJson(ourInstance);
        Preferences.set(AppContext.getContext(), Preferences.JSON_CONFIGURATION, jsonString);
        loadConfiguration(AppContext.getContext());
    }
}

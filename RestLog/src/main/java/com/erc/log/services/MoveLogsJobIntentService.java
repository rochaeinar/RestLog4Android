package com.erc.log.services;

import android.content.Context;
import android.content.Intent;
import android.os.Environment;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.SafeJobIntentService;

import com.erc.log.AppContext;
import com.erc.log.Constants;
import com.erc.log.appenders.AppenderType;
import com.erc.log.appenders.FileAppender;
import com.erc.log.configuration.LogConfiguration;
import com.erc.log.containers.FILE;
import com.erc.log.containers.LOG;
import com.erc.log.helpers.DateHelper;
import com.erc.log.helpers.FileHelper;
import com.erc.log.model.FilesModel;
import com.erc.log.model.LogModel;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;


public class MoveLogsJobIntentService extends SafeJobIntentService {

    private static final int JOB_ID = 1302;

    public static void moveFilesFromYesterday(Context context) {
        Intent intent = new Intent();
        intent.putExtra("copy", false);
        enqueueWork(context, MoveLogsJobIntentService.class, JOB_ID, intent);
    }

    public static void copyTodaysFiles(Context context) {
        Intent intent = new Intent();
        intent.putExtra("copy", true);
        enqueueWork(context, MoveLogsJobIntentService.class, JOB_ID, intent);
    }

    public static void exportAndDeleteAll(Context context) {
        Intent intent = new Intent();
        intent.putExtra("mode", "exportAndDeleteAll");
        enqueueWork(context, MoveLogsJobIntentService.class, JOB_ID, intent);
    }

    public static void deleteAll(Context context) {
        Intent intent = new Intent();
        intent.putExtra("mode", "deleteAll");
        enqueueWork(context, MoveLogsJobIntentService.class, JOB_ID, intent);
    }

    @Override
    protected void onHandleWork(@NonNull Intent intent) {
        // Logging is a secondary feature: whatever goes wrong in here must never propagate
        // and take the host app down (e.g. crash a daily background job it never asked about).
        try {
            handleWork(intent);
        } catch (Throwable t) {
            Log.e(Constants.TAG, "MoveLogsJob: unexpected failure, skipping this run", t);
        }
    }

    private void handleWork(@NonNull Intent intent) {
        Log.w(Constants.TAG, "MoveLogsJob: STARTING");
        FileAppender fileAppender = ((FileAppender) LogConfiguration
                .getInstance(AppContext.getContext())
                .getAppender(AppenderType.FILE));
        if (fileAppender == null) {
            return;
        }

        String mode = intent.getStringExtra("mode");
        if ("exportAndDeleteAll".equals(mode)) {
            exportAllLogs(fileAppender);
            deleteAllLogs(fileAppender);
        } else if ("deleteAll".equals(mode)) {
            deleteAllLogs(fileAppender);
        } else if (intent.getBooleanExtra("copy", false)) {
            copy(fileAppender);
        } else if (fileAppender.usesAppExternalDestination()) {
            // Files already live in their final, permission-free, user-visible location -
            // there is nothing to move. Just enforce the retention window in place.
            purgeOldFiles(fileAppender);
        } else {
            moveAndDeleteLogs(fileAppender);
        }
    }

    /**
     * Deletes files tracked by {@link FilesModel} older than {@link FileAppender#getRetentionDays()}.
     * A no-op when retention is disabled (0/unset). Every file is handled independently so one
     * failure (already gone, storage briefly unavailable, etc.) never blocks the rest, and the
     * tracking row is always dropped afterwards so an undeletable file can't be retried forever.
     */
    private void purgeOldFiles(FileAppender fileAppender) {
        int retentionDays = fileAppender.getRetentionDays();
        if (retentionDays <= 0) {
            return;
        }

        ArrayList<FILE> oldFiles = FilesModel.getFilesOlderThan(retentionDays);
        int deleted = 0;
        for (FILE file : oldFiles) {
            try {
                if (FileHelper.deleteFile(file.fullPath)) {
                    deleted++;
                }
                FileHelper.deleteFile(file.fullPath + "-journal");
            } catch (Throwable t) {
                Log.e(Constants.TAG, "PurgeOldFiles: failed to delete " + file.fullPath, t);
            } finally {
                FilesModel.deleteFile(file.id);
            }
        }
        Log.w(Constants.TAG, "PurgeOldFiles: deleted " + deleted + "/" + oldFiles.size()
                + " file(s) older than " + retentionDays + " day(s)");

        // Independent of where FILE-tracked log files live, still enforce the LOG-table
        // retention window (used by e.g. RestAppender) so switching destinations never
        // silently disables that cleanup for other consumers of this shared library.
        pruneOldLogRows();
    }

    private void pruneOldLogRows() {
        ArrayList<LOG> logs = LogModel.getLogsToDelete();
        for (LOG log : logs) {
            LogModel.delete(log.id);
        }
    }

    private void exportAllLogs(FileAppender fileAppender) {
        String relativePath = fileAppender.getPath();
        ArrayList<FILE> files = FilesModel.getAllFiles();
        File downloadsPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);

        for (FILE file : files) {
            if (FileHelper.exist(file.fullPath)) {
                String fileName = FileHelper.removeExtension(FileHelper.getFileName(file.fullPath));
                String extension = FileHelper.getExtension(file.fullPath);
                String time = DateHelper.getDateWithFormat(new Date(), "_hh.mm.ss");
                FileHelper.copyFileChangingName(file.fullPath,
                        downloadsPath.getPath() + "/" + relativePath,
                        fileName + time + "." + extension);
            }
        }
        Log.w(Constants.TAG, "ExportAllLogs: files " + files.size());
    }

    private void deleteAllLogs(FileAppender fileAppender) {
        ArrayList<FILE> files = FilesModel.getAllFiles();
        for (FILE file : files) {
            FileHelper.deleteFile(file.fullPath);
            FileHelper.deleteFile(file.fullPath + "-journal");
            FilesModel.deleteFile(file.id);
        }

        pruneOldLogRows();
        Log.w(Constants.TAG, "DeleteAllLogs: files " + files.size());
    }

    private void moveAndDeleteLogs(FileAppender fileAppender) {
        String relativePath = fileAppender.getPath();
        ArrayList<FILE> files = FilesModel.getFilesToMove();
        File downloadsPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);

        for (FILE file : files) {
            if (FileHelper.exist(file.fullPath)) {
                FileHelper.copyFile(file.fullPath, downloadsPath.getPath() + "/" + relativePath);
                if (FileHelper.deleteFile(file.fullPath)) {
                    FilesModel.deleteFile(file.id);
                    FileHelper.deleteFile(file.fullPath + "-journal");
                }
            } else {
                FilesModel.deleteFile(file.id);
            }
        }

        pruneOldLogRows();
        Log.w(Constants.TAG, "MoveLogsJob: files " + files.size());
    }

    private void copy(FileAppender fileAppender) {
        String relativePath = fileAppender.getPath();
        ArrayList<FILE> files = FilesModel.getFilesToCopy();
        File downloadsPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);

        for (FILE file : files) {
            if (FileHelper.exist(file.fullPath)) {
                String fileName = FileHelper.removeExtension(FileHelper.getFileName(file.fullPath));
                String extension = FileHelper.getExtension(file.fullPath);
                String time = DateHelper.getDateWithFormat(new Date(), "_hh.mm.ss");
                FileHelper.copyFileChangingName(file.fullPath,
                        downloadsPath.getPath() + "/" + relativePath,
                        fileName + time + "." + extension);
            }
        }
        Log.w(Constants.TAG, "CopyLogsJob: files " + files.size());
    }
}

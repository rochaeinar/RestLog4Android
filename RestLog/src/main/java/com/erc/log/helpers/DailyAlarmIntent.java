package com.erc.log.helpers;

import android.app.PendingIntent;

/**
 * Flags of the daily alarm that moves yesterday's log files (DailyReceiver, 1 a.m.).
 *
 * <p>Its broadcast used FLAG_RECEIVER_FOREGROUND: 10 s instead of 60 s for the receiver. The
 * alarm usually starts the host app cold in the background, and on low-end phones that start
 * alone took longer than 10 s, so Android reported an ANR with the main thread idle (Biblia AIO
 * 80: 146 reports, «Broadcast of Intent { cmp=.../com.erc.log.DailyReceiver }»).
 *
 * <p>FLAG_CANCEL_CURRENT replaces the PendingIntent that earlier versions already scheduled:
 * FLAG_UPDATE_CURRENT would only replace its extras and keep the old foreground flag.
 */
public final class DailyAlarmIntent {

    private DailyAlarmIntent() {
    }

    public static int receiverFlags() {
        return 0;
    }

    public static int pendingIntentFlags(int sdkInt) {
        int flags = PendingIntent.FLAG_CANCEL_CURRENT;
        if (sdkInt >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return flags;
    }
}

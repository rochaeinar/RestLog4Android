package com.erc.log.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.PendingIntent;
import android.content.Intent;

import org.junit.Test;

/** See {@link DailyAlarmIntent}: the DailyReceiver ANR of the host apps on slow cold starts. */
public class DailyAlarmIntentTest {

    @Test
    public void theDailyAlarmIsNotAForegroundBroadcast() {
        assertEquals(0, DailyAlarmIntent.receiverFlags() & Intent.FLAG_RECEIVER_FOREGROUND);
    }

    @Test
    public void theDailyAlarmReplacesThePendingIntentOfEarlierVersions() {
        assertTrue((DailyAlarmIntent.pendingIntentFlags(34) & PendingIntent.FLAG_CANCEL_CURRENT) != 0);
        assertTrue((DailyAlarmIntent.pendingIntentFlags(34) & PendingIntent.FLAG_IMMUTABLE) != 0);
        assertEquals(0, DailyAlarmIntent.pendingIntentFlags(22) & PendingIntent.FLAG_IMMUTABLE);
    }
}

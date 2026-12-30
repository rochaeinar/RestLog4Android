package com.erc.log;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.erc.log.helpers.AlarmHelper;
import com.erc.log.helpers.ReceiverContext;
import com.erc.log.services.MoveLogsJobIntentService;

public class DailyReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.w(Constants.TAG, "DailyReceiver");
        AlarmHelper.setAlarm(context);
        // The receiver's own context: AppContext is null when the process started without
        // RestLogInitProvider, and enqueueWork(null) would crash.
        MoveLogsJobIntentService.moveFilesFromYesterday(
                ReceiverContext.forWork(context.getApplicationContext(), context, AppContext.getContext()));
    }
}

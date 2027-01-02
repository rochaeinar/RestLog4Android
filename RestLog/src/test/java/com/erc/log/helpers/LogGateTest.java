package com.erc.log.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Play, Biblia AIO 83: ANR «Broadcast of Intent { DailyReadingReceiver }» and «BOOT_COMPLETED»,
 * main thread Blocked at LogConfiguration.getInstance (Log.addLog from the receiver's onReceive)
 * while the thread "restlog-preload" was still in Gson inside loadConfiguration. A main-thread log
 * must never wait for that read.
 */
public class LogGateTest {

    @Test
    public void aLogOnTheMainThread_beforeTheConfigurationIsRead_doesNotWait() {
        assertTrue(LogGate.defers(false, true));
    }

    @Test
    public void onceTheConfigurationIsRead_theMainThreadLogsDirectly() {
        assertFalse(LogGate.defers(true, true));
    }

    @Test
    public void aBackgroundThread_mayWaitForTheRead() {
        assertFalse(LogGate.defers(false, false));
        assertFalse(LogGate.defers(true, false));
    }
}

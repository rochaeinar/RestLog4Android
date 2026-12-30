package com.erc.log.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

/**
 * DailyReceiver called MoveLogsJobIntentService.moveFilesFromYesterday(AppContext.getContext()):
 * null in a process started without RestLogInitProvider, so enqueueWork crashed. It must use the
 * receiver's own context.
 */
public class ReceiverContextTest {

    @Test
    public void usesTheReceiversContext_whenTheCachedOneIsMissing() {
        assertNotNull(ReceiverContext.forWork("app", "receiver", null));
        assertEquals("app", ReceiverContext.forWork("app", "receiver", null));
    }

    @Test
    public void prefersTheReceiversApplicationContext_overTheCachedOne() {
        assertEquals("app", ReceiverContext.forWork("app", "receiver", "cached"));
    }

    @Test
    public void fallsBackToTheReceiverItself() {
        assertEquals("receiver", ReceiverContext.forWork(null, "receiver", null));
    }
}

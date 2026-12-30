package com.erc.log.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Biblia AIO 80 (53 reports): ANR «slow operations in main thread» at LogAdapter.deserialize,
 * the first log of a cold start reading the configuration on the main thread. See
 * {@link BackgroundPreload}.
 */
public class BackgroundPreloadTest {

    @Test
    public void theReadDoesNotRunOnTheCallingThread() {
        List<Runnable> queued = new ArrayList<>();
        boolean[] loaded = {false};

        BackgroundPreload.start(queued::add, () -> loaded[0] = true);

        assertEquals(1, queued.size());
        assertTrue(!loaded[0]);
        queued.get(0).run();
        assertTrue(loaded[0]);
    }

    @Test
    public void aFailingReadNeverCrashes() {
        List<Runnable> queued = new ArrayList<>();
        BackgroundPreload.start(queued::add, () -> {
            throw new NullPointerException("no assets");
        });
        queued.get(0).run();
    }

    @Test
    public void itsThreadIsADaemon() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        boolean[] daemon = {false};
        BackgroundPreload.thread("restlog-preload").execute(() -> {
            daemon[0] = Thread.currentThread().isDaemon();
            done.countDown();
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertTrue(daemon[0]);
    }
}

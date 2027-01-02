package com.erc.log.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Play, Biblia AIO 80-83: ANR «main thread being blocked» at SafeJobServiceEngineImpl.onStopJob.
 * The worker held the engine's lock during JobParameters.dequeueWork/completeWork (binder calls
 * into JobScheduler); onStopJob, on the main thread, waited for that lock to clear the parameters.
 */
public class JobParamsHolderTest {

    @Test(timeout = 10_000)
    public void stoppingTheJob_doesNotWaitForASlowCallOnTheParameters() throws Exception {
        JobParamsHolder<String> holder = new JobParamsHolder<>();
        holder.set("job-100");
        CountDownLatch inCall = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread worker = new Thread(() -> holder.withParams(params -> {
            inCall.countDown();
            try {
                release.await();             // dequeueWork() stuck in the system
            } catch (InterruptedException ignored) {
            }
            return null;
        }));
        worker.start();
        assertTrue(inCall.await(5, TimeUnit.SECONDS));

        Thread main = new Thread(holder::clear);  // onStopJob
        main.start();
        main.join(2_000);
        boolean stopped = !main.isAlive();
        release.countDown();
        worker.join();

        assertTrue("onStopJob waited for the worker's call", stopped);
    }

    @Test
    public void afterTheStop_noCallIsMade() {
        JobParamsHolder<String> holder = new JobParamsHolder<>();
        holder.set("job-100");
        holder.clear();
        assertNull(holder.withParams(params -> {
            throw new AssertionError("called after the stop");
        }));
    }

    @Test
    public void whileRunning_theCallGetsTheParameters() {
        JobParamsHolder<String> holder = new JobParamsHolder<>();
        holder.set("job-100");
        assertEquals("job-100!", holder.withParams(params -> params + "!"));
    }
}

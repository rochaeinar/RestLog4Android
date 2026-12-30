package com.erc.log.configuration;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * RestLogInitProvider reads the configuration on its own thread (BackgroundPreload) while the
 * main thread may log at the same time: reading, replacing and clearing the single configuration
 * must hold the same lock, or two threads each load it and one of them sees a half-made one.
 */
public class LogConfigurationThreadsTest {

    @Test
    public void readingReplacingAndClearingTheConfigurationHoldTheSameLock() throws Exception {
        for (String name : new String[]{"getInstance", "loadConfiguration", "clear"}) {
            Method m = find(name);
            assertTrue(name + " is static synchronized",
                    Modifier.isStatic(m.getModifiers()) && Modifier.isSynchronized(m.getModifiers()));
        }
    }

    @Test
    public void aSecondThreadGetsAConfigurationToo() throws Exception {
        LogConfiguration.clear();
        LogConfiguration[] seen = new LogConfiguration[2];
        Thread a = new Thread(() -> seen[0] = LogConfiguration.getInstance(null));
        Thread b = new Thread(() -> seen[1] = LogConfiguration.getInstance(null));
        a.start();
        b.start();
        a.join(5000);
        b.join(5000);
        assertTrue(seen[0] != null && seen[1] != null);
        LogConfiguration.clear();
    }

    private static Method find(String name) {
        for (Method m : LogConfiguration.class.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                return m;
            }
        }
        throw new AssertionError("no method " + name);
    }
}

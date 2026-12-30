package com.erc.log.configuration;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Biblia AIO 80, Play Vitals (111 reports): {@code NullPointerException: ... Context.getAssets()
 * on a null object reference} at {@code AssetsHelper.readTextFromAssets} from
 * {@code LogConfiguration.loadConfiguration} / {@code getInstance}, called by {@code Log.i} in a
 * JobService and by the ads logger. {@code AppContext.getContext()} was null: the process ran
 * without RestLogInitProvider (Android does not install content providers in every process
 * start), and loading the configuration needs a context.
 */
public class LogConfigurationTest {

    @Before
    @After
    public void reset() {
        LogConfiguration.clear();
    }

    @Test
    public void withoutAContext_logsNothingInsteadOfCrashing() {
        LogConfiguration configuration = LogConfiguration.getInstance(null);

        assertNotNull(configuration);
        assertFalse(configuration.isEnabled());
    }

    @Test
    public void withoutAContext_theConfigurationIsNotKept() {
        LogConfiguration first = LogConfiguration.getInstance(null);
        LogConfiguration second = LogConfiguration.getInstance(null);

        // Not cached: the next call that has a context loads the real configuration.
        assertFalse(first == second);
    }
}

package com.shahzad.intelligentai

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityStartupInstrumentedTest {
    @Test
    fun mainActivityStartsAndReturnsTheMainLooperToIdle() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertNotNull("MainActivity window must be created", activity.window)
                assertNotNull("MainActivity content view must be attached", activity.window.decorView)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        } finally {
            scenario.close()
        }
    }
}

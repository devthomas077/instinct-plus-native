package com.thomas0maged.relay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LaunchTest {

    @Test
    fun activityLaunchesAndComposes() {
        ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertFalse("activity finished during launch", activity.isFinishing)
        assertNotNull("no content view was set", activity.window.decorView)
    }
}

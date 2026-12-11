package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Smoke test that resources and generated BuildConfig are wired up. Everything else in the suite is
 * plain JVM so `./gradlew test` stays fast.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppResourcesTest {

    @Test
    fun appNameIsEchoCap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("EchoCap", context.getString(R.string.app_name))
    }

    @Test
    fun captureErrorStringsExist() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(context.getString(R.string.error_missing_record_audio).isNotBlank())
        assertTrue(context.getString(R.string.error_audio_device_lost).isNotBlank())
    }

    @Test
    fun versionCodeAndPackageAreConfigured() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.aistudio.echocap.vxqrmk", BuildConfig.APPLICATION_ID)
        assertTrue(BuildConfig.VERSION_CODE >= 1)
        assertTrue(context.packageName.isNotBlank())
    }
}

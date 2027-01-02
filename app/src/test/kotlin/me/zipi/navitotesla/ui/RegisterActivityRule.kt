package me.zipi.navitotesla.ui

import android.app.Application
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/** 매니페스트에 없는 Activity(FragmentActivity 등)를 테스트용으로 등록함. */
class RegisterActivityRule(
    private val activity: Class<*>,
) : ExternalResource() {
    override fun before() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(application.packageManager).addActivityIfNotPresent(ComponentName(application, activity))
    }
}

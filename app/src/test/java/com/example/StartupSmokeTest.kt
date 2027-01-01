package com.example

import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StartupSmokeTest {

    @Test
    fun `application and main activity start without crashing`() {
        val app = ApplicationProvider.getApplicationContext<CapitainApp>()
        app.onCreate()
        val vm = com.example.ui.CapitainViewModel(app)
        vm.refreshDiagnostics()
        Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
    }
}

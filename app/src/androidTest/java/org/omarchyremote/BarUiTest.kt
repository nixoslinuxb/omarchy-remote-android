package org.omarchyremote

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** UI checks driven through the accessibility tree, no external test harness. */
@RunWith(AndroidJUnit4::class)
class BarUiTest {
    private lateinit var device: UiDevice

    @Before
    fun setUp() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        UiTestActivity.content = null
        UiTestActivity.onLongPress = null
        UiTestActivity.onClick = null
        synchronized(UiTestActivity.launched) { UiTestActivity.launched.clear() }
    }

    private fun waitForText(text: String, timeout: Long = 8_000) {
        if (device.wait(Until.hasObject(By.text(text)), timeout)) return
        val texts = device.findObjects(By.textContains("")).mapNotNull { it.text }.take(60)
        assertTrue("text '$text' not shown; texts=$texts", false)
    }

    @Test
    fun appTileShowsItsNameAndHandlesTapAndLongPress() {
        var held = 0
        var clicked = 0
        UiTestActivity.onLongPress = { held++ }
        UiTestActivity.onClick = { clicked++ }
        ActivityScenario.launch(UiTestActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            waitForText("Blender")
            device.findObject(By.text("Blender")).click()
            device.waitForIdle()
            assertEquals(1, clicked)
            assertEquals(0, held)
            device.findObject(By.text("Blender")).longClick()
            device.waitForIdle()
            assertTrue("long press not delivered", held >= 1)
        }
    }

    @Test
    fun appsPageListsNamesAndLongPressShowsDescriptionWithoutLaunching() {
        UiTestActivity.content = UiTestActivity.appsContent()
        ActivityScenario.launch(UiTestActivity::class.java).use {
            waitForText("Blender")
            waitForText("Firefox")
            device.findObject(By.text("Blender")).longClick()
            waitForText("3D creation suite")
            synchronized(UiTestActivity.launched) {
                assertTrue("long press must not launch", UiTestActivity.launched.isEmpty())
            }
            // The held card above the grid shows the same name, so the tile is
            // the lower of the two "Blender" nodes.
            val names = device.findObjects(By.text("Blender"))
            assertTrue("tile and held card expected", names.size >= 2)
            names.last().click()
            val deadline = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < deadline &&
                synchronized(UiTestActivity.launched) { UiTestActivity.launched.isEmpty() }) {
                Thread.sleep(100)
            }
            synchronized(UiTestActivity.launched) {
                assertEquals(listOf("launch:blender"), UiTestActivity.launched.toList())
            }
        }
    }

    @Test
    fun workspacesPageCountsAppsPerTabAndInTheHeader() {
        UiTestActivity.content = UiTestActivity.workspacesContent()
        ActivityScenario.launch(UiTestActivity::class.java).use {
            waitForText("4 spaces · 3 apps")
            waitForText("2 apps")
            waitForText("1 app")
            waitForText("Terminal")
        }
    }
}

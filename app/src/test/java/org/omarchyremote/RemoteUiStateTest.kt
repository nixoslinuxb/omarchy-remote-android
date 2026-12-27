package org.omarchyremote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteUiStateTest {
    @Test
    fun missingPermissionMeansAllowedForOlderPlugins() {
        val state = RemoteUiState(connected = true)
        assertTrue(state.allows("terminal"))
        assertTrue(state.allows("system_update"))
    }

    @Test
    fun explicitPermissionsAreHonoured() {
        val state = RemoteUiState(
            connected = true,
            permissions = mapOf("terminal" to false, "system_update" to true, "apps_launch" to false),
        )
        assertFalse(state.allows("terminal"))
        assertTrue(state.allows("system_update"))
        assertFalse(state.allows("apps_launch"))
        assertTrue(state.allows("bluetooth_forget"))
    }
}

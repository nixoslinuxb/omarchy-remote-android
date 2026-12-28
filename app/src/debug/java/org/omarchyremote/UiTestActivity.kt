package org.omarchyremote

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** Host activity for UI tests: renders one bar page with fixed data. */
class UiTestActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val content = content
        setContent {
            OmarchyRemoteTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF101A1A))
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(20.dp),
                ) {
                    if (content != null) content() else AppIconOnly(
                        app = JSONObject().put("id", "blender").put("name", "Blender"),
                        accent = Color.Cyan,
                        icon = null,
                        onLongPress = { onLongPress?.invoke() },
                        onClick = { onClick?.invoke() },
                    )
                }
            }
        }
    }

    companion object {
        @Volatile var content: (@Composable () -> Unit)? = null
        @Volatile var onLongPress: (() -> Unit)? = null
        @Volatile var onClick: (() -> Unit)? = null
        val launched = ArrayList<String>()

        fun appsContent(): @Composable () -> Unit = {
            val apps = JSONArray()
                .put(JSONObject().put("id", "blender").put("name", "Blender").put("comment", "3D creation suite"))
                .put(JSONObject().put("id", "firefox").put("name", "Firefox").put("comment", "Web browser"))
            MenuDetail(
                data = JSONObject().put("apps", apps),
                accent = Color.Cyan,
                onAction = { synchronized(launched) { launched.add(it.optString("action") + ":" + it.optString("id")) } },
                loadIcon = { _, done -> done(null) },
            )
        }

        fun workspacesContent(): @Composable () -> Unit = {
            val data = JSONObject()
                .put("active", 1)
                .put("count", 2)
                .put("workspaces", JSONArray()
                    .put(JSONObject().put("id", 1).put("windows", 2))
                    .put(JSONObject().put("id", 2).put("windows", 1)))
                .put("windows", JSONArray()
                    .put(JSONObject().put("address", "0x1").put("workspace", 1).put("class", "foot").put("title", "Terminal"))
                    .put(JSONObject().put("address", "0x2").put("workspace", 1).put("class", "blender").put("title", "Blender"))
                    .put(JSONObject().put("address", "0x3").put("workspace", 2).put("class", "firefox").put("title", "Firefox")))
            WorkspacesDetail(
                data = data,
                accent = Color.Cyan,
                onAction = {},
                loadWindowIcon = { _, done -> done(null) },
            )
        }
    }
}

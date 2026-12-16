package org.omarchyremote

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.svg.SvgDecoder

class OmarchyRemoteApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        // The mirror's "screen off" calls android.view.SurfaceControl's hidden
        // display-power method (the same call scrcpy uses). Exempt that class
        // from the hidden-API blocklist once, before anything reflects on it.
        runCatching {
            org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions(
                "Landroid/view/SurfaceControl;",
            )
        }.onFailure {
            android.util.Log.w("OmarchyRemoteApp", "hidden-api exempt: ${it.message}")
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(SvgDecoder.Factory()) }
            .build()
}

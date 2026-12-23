package it.vfsfitvnm.vimusic.car

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorCapabilities
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorMode
import it.vfsfitvnm.vimusic.car.surface.BlendCarAppService

/**
 * Active Android Auto runtime implementation for `vimusic.androidAutoMode=surface`.
 * Exposes the exact same symbol as `:car-dancefloor-compliant` so `:app` requires zero
 * branching or Car App imports.
 */
object AutoDanceFloorRuntime : AutoDanceFloorCapabilities {
    override val mode: AutoDanceFloorMode = AutoDanceFloorMode.SURFACE_SIDELOAD

    override val isCarAppToggleable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M

    override fun isCarAppEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val component = ComponentName(context, BlendCarAppService::class.java)
        val state = context.packageManager.getComponentEnabledSetting(component)
        // Service is android:enabled="false" in manifest so ViMusic registers as a MEDIA app
        // alongside Google Maps by default; only explicit ENABLED turns on the Navigation Car App.
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    override fun setCarAppEnabled(context: Context, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val component = ComponentName(context, BlendCarAppService::class.java)
        val newState = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        context.packageManager.setComponentEnabledSetting(
            component,
            newState,
            PackageManager.DONT_KILL_APP
        )
    }
}

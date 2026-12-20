package it.vfsfitvnm.vimusic.car

import android.content.Context
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorCapabilities
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorMode

/**
 * Play Store–compliant Android Auto runtime implementation (`vimusic.androidAutoMode=compliant`).
 * Ships only standard MediaBrowserService metadata/artwork with zero CarAppService or
 * navigation surface permissions.
 */
object AutoDanceFloorRuntime : AutoDanceFloorCapabilities {
    override val mode: AutoDanceFloorMode = AutoDanceFloorMode.MEDIA_COMPLIANT
    override val isCarAppToggleable: Boolean = false
    override fun isCarAppEnabled(context: Context): Boolean = false
    override fun setCarAppEnabled(context: Context, enabled: Boolean) = Unit
}

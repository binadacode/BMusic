package it.vfsfitvnm.vimusic.car.surface

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/**
 * Sideload-only Android Auto Car App Service that renders the live 30 fps 3D Dance Floor
 * onto a NavigationTemplate Surface.
 *
 * Swapping `vimusic.androidAutoMode=compliant` in gradle.properties completely excludes
 * this module, service, and its NAVIGATION_TEMPLATES permission from the APK.
 */
class BlendCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator {
        // Sideload module: allow DHU and projected head units without Play Store signing allowlist.
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    }

    override fun onCreateSession(): Session = BlendCarSession()
}

class BlendCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        return BlendDanceFloorCarScreen(carContext)
    }
}

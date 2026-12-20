package it.vfsfitvnm.vimusic.car.surface

import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import it.vfsfitvnm.vimusic.car.contract.AnimatedDanceFloorRenderer
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorBridge
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Fullscreen Android Auto Car Screen hosting the animated 3D Dance Floor on a Car Surface,
 * with floating Previous / Play-Pause / Next transport controls in the NavigationTemplate ActionStrip.
 */
class BlendDanceFloorCarScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {

    private val surfaceLock = Any()
    private var surfaceContainer: SurfaceContainer? = null
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null
    @Volatile
    private var isScreenVisible: Boolean = false

    @Volatile
    private var latestState: AutoDanceFloorState = AutoDanceFloorBridge.state.value
    private var lastTemplatePlayingState: Boolean = latestState.isPlaying

    private var renderThread: HandlerThread? = null
    private var renderHandler: Handler? = null
    private val animationOriginMs: Long = SystemClock.elapsedRealtime()

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectorJob: Job? = null

    private val renderRunnable = object : Runnable {
        override fun run() {
            val rendered = renderFrameLocked()
            val handler = renderHandler ?: return
            if (rendered && isScreenVisible) {
                val frameDelayMs = if (latestState.isPlaying) ACTIVE_FRAME_MS else IDLE_FRAME_MS
                handler.postDelayed(this, frameDelayMs)
            }
        }
    }

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            synchronized(surfaceLock) {
                surfaceContainer = container
            }
            scheduleRenderNow()
        }

        override fun onVisibleAreaChanged(visibleArea: Rect) {
            synchronized(surfaceLock) {
                this@BlendDanceFloorCarScreen.visibleArea = Rect(visibleArea)
            }
            scheduleRenderNow()
        }

        override fun onStableAreaChanged(stableArea: Rect) {
            synchronized(surfaceLock) {
                this@BlendDanceFloorCarScreen.stableArea = Rect(stableArea)
            }
            scheduleRenderNow()
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) {
            renderHandler?.removeCallbacks(renderRunnable)
            synchronized(surfaceLock) {
                if (surfaceContainer == container || surfaceContainer?.surface == container.surface) {
                    surfaceContainer = null
                }
            }
        }
    }

    init {
        lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        Log.i(TAG, "Car App API level negotiated: ${carContext.carAppApiLevel}")
        startRenderThread()
        runCatching {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
        }.onFailure { err ->
            Log.w(TAG, "Failed to register SurfaceCallback", err)
        }

        stateCollectorJob?.cancel()
        stateCollectorJob = mainScope.launch {
            AutoDanceFloorBridge.state.collectLatest { state ->
                val playingChanged = state.isPlaying != lastTemplatePlayingState
                latestState = state
                if (playingChanged) {
                    lastTemplatePlayingState = state.isPlaying
                    invalidate()
                }
                scheduleRenderNow()
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        isScreenVisible = true
        scheduleRenderNow()
    }

    override fun onStop(owner: LifecycleOwner) {
        isScreenVisible = false
        renderHandler?.removeCallbacks(renderRunnable)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        isScreenVisible = false
        stateCollectorJob?.cancel()
        stateCollectorJob = null
        mainScope.cancel()
        runCatching {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        }
        stopRenderThread()
    }

    override fun onGetTemplate(): Template {
        val isPlaying = latestState.isPlaying
        lastTemplatePlayingState = isPlaying

        val prevAction = buildTransportAction(
            iconRes = R.drawable.ic_car_prev,
            onClick = { AutoDanceFloorBridge.skipToPrevious() }
        )

        val playPauseAction = buildTransportAction(
            iconRes = if (isPlaying) R.drawable.ic_car_pause else R.drawable.ic_car_play,
            title = if (isPlaying) "Pause" else "Play",
            onClick = { AutoDanceFloorBridge.togglePlayPause() }
        )

        val nextAction = buildTransportAction(
            iconRes = R.drawable.ic_car_next,
            onClick = { AutoDanceFloorBridge.skipToNext() }
        )

        val actionStrip = ActionStrip.Builder()
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .build()

        return NavigationTemplate.Builder()
            .setActionStrip(actionStrip)
            .build()
    }

    private fun buildTransportAction(
        iconRes: Int,
        title: String? = null,
        onClick: () -> Unit
    ): Action {
        val icon = CarIcon.Builder(IconCompat.createWithResource(carContext, iconRes))
            .setTint(CarColor.DEFAULT)
            .build()

        val builder = Action.Builder()
            .setIcon(icon)
            .setOnClickListener(onClick)

        if (!title.isNullOrBlank()) {
            builder.setTitle(title)
        }

        if (carContext.carAppApiLevel >= 5) {
            builder.setFlags(Action.FLAG_IS_PERSISTENT)
        }

        return builder.build()
    }

    private fun startRenderThread() {
        if (renderThread != null) return
        val thread = HandlerThread("ViMusicCarDanceFloor").apply { start() }
        renderThread = thread
        renderHandler = Handler(thread.looper)
    }

    private fun stopRenderThread() {
        renderHandler?.removeCallbacksAndMessages(null)
        synchronized(surfaceLock) {
            surfaceContainer = null
        }
        renderThread?.quitSafely()
        renderThread = null
        renderHandler = null
    }

    private fun scheduleRenderNow() {
        val handler = renderHandler ?: return
        handler.removeCallbacks(renderRunnable)
        handler.post(renderRunnable)
    }

    private fun renderFrameLocked(): Boolean {
        synchronized(surfaceLock) {
            val container = surfaceContainer ?: return false
            val surface = container.surface ?: return false
            if (!surface.isValid || container.width <= 0 || container.height <= 0) return false

            val safeRect = visibleArea?.takeIf { !it.isEmpty }
                ?: stableArea?.takeIf { !it.isEmpty }

            val canvas = try {
                surface.lockCanvas(null)
            } catch (err: Exception) {
                Log.w(TAG, "Surface lockCanvas failed", err)
                return false
            } ?: return false

            try {
                val timeSec = (SystemClock.elapsedRealtime() - animationOriginMs) / 1000f
                AnimatedDanceFloorRenderer.drawWidescreenScene(
                    canvas = canvas,
                    surfaceWidth = container.width,
                    surfaceHeight = container.height,
                    safeRect = safeRect,
                    state = latestState,
                    timeSec = timeSec
                )
            } catch (err: Exception) {
                Log.w(TAG, "Dance floor render failed", err)
            } finally {
                runCatching { surface.unlockCanvasAndPost(canvas) }
            }
            return true
        }
    }

    private companion object {
        const val TAG = "BlendDanceFloorCar"
        const val ACTIVE_FRAME_MS = 33L // ~30 fps smooth dancing
        const val IDLE_FRAME_MS = 90L   // ~11 fps subtle idle breathing when paused
    }
}

package dev.folio.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.sqrt

/** Screen-relative gravity. A left lean gives negative x, a down lean positive y. */
@Composable
internal fun rememberLiquidTilt(): State<Offset> {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val result = remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(view, lifecycle) {
        val manager = view.context.getSystemService(SensorManager::class.java)
        var rotation = -1
        var initialX = 0f
        var initialY = 0f
        var initialZ = 0f
        var filtered = Offset.Zero
        var lastTime = 0L
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

            override fun onSensorChanged(event: SensorEvent) {
                val display = view.display?.rotation ?: return
                val (x, y, z) = event.values
                val length = sqrt(x*x + y*y + z*z)
                if (length !in 6f..14f) return
                val screen = when (display) {
                    Surface.ROTATION_90 -> Offset(-y, x)
                    Surface.ROTATION_180 -> Offset(-x, -y)
                    Surface.ROTATION_270 -> Offset(y, -x)
                    else -> Offset(x, y)
                } / length
                val depth = z / length
                if (display != rotation) {
                    rotation = display
                    initialX = screen.x
                    initialY = screen.y
                    initialZ = depth
                    lastTime = event.timestamp
                    filtered = Offset.Zero
                    result.value = Offset.Zero
                    return
                }

                // Project pitch onto the starting plane so it still responds when held upright.
                val lean = Offset(initialX - screen.x, screen.y * initialZ - depth * initialY)
                val dt = ((event.timestamp - lastTime) * 1e-9f).coerceIn(0f, .1f)
                lastTime = event.timestamp
                val smoothing = if (event.sensor.type == Sensor.TYPE_GRAVITY) .11f else .20f
                filtered += (lean - filtered) * (dt / (smoothing + dt))
                val magnitude = filtered.getDistance()
                // Ignore hand tremor and avoid invalidating the canvas on idle sensor noise.
                val next = if (magnitude <= .026f) Offset.Zero
                    else filtered * (((magnitude - .026f) / .38f).coerceAtMost(1f) / magnitude)
                if (next == Offset.Zero || (next - result.value).getDistance() > .012f) {
                    result.value = next
                }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    rotation = -1
                    val gravity = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
                    if (gravity == null || !manager.registerListener(listener, gravity, 33_333)) {
                        manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                            manager.registerListener(listener, it, 33_333)
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    manager.unregisterListener(listener)
                    result.value = Offset.Zero
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            manager.unregisterListener(listener)
            lifecycle.removeObserver(observer)
        }
    }
    return result
}

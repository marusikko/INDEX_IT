package dev.folio.ui

import android.hardware.*
import kotlin.math.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal fun rememberTilt(): State<Offset> {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tilt = remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(lifecycle, view) {
        val manager = view.context.getSystemService(SensorManager::class.java)
        val sensors = listOfNotNull(
            manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR),
            manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR),
            manager.getDefaultSensor(Sensor.TYPE_GRAVITY),
            manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        )
        val matrix = FloatArray(9)
        var origin: FloatArray? = null
        var gravity: Offset? = null
        var rotation = -1
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            override fun onSensorChanged(event: SensorEvent) {
                val display = view.display?.rotation ?: 0
                if (display != rotation) {
                    rotation = display
                    origin = null
                    gravity = null
                }
                fun screen(x:Float,y:Float) = when (rotation) {
                    1 -> Offset(y,-x)
                    2 -> Offset(-x,-y)
                    3 -> Offset(-y,x)
                    else -> Offset(x,y)
                }
                val vector = event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR ||
                    event.sensor.type == Sensor.TYPE_ROTATION_VECTOR
                val direction = if (vector) {
                    SensorManager.getRotationMatrixFromVector(matrix,event.values)
                    val start = origin ?: matrix.copyOf().also { origin=it }
                    // Project the current screen normal onto the initial screen axes.
                    fun dot(a:Int,b:Int) = start[a]*matrix[b] + start[a+3]*matrix[b+3] + start[a+6]*matrix[b+6]
                    val normal = screen(dot(0,2),dot(1,2))
                    // Use gravity for sideways lean when holding the phone upright.
                    val up = screen(matrix[6], matrix[7])
                    val baseline = screen(start[6], start[7])
                    val upright = abs(baseline.y).coerceIn(0f,1f)
                    Offset(normal.x*(1f-upright) - (up.x-baseline.x)*upright, -normal.y)
                } else {
                    val (x,y,z) = event.values
                    val g = screen(x,y)
                    val angles = Offset(-g.x/9.81f,atan2(g.y,z))
                    val start = gravity ?: angles.also { gravity=it }
                    Offset(angles.x-start.x,sin(angles.y-start.y))
                }
                val target = direction * (20f / max(1f, direction.getDistance()*2f))
                val next = tilt.value + (target-tilt.value)*(if (vector) .20f else .10f)
                if ((next-tilt.value).getDistance() > .012f) tilt.value = next
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                rotation = -1
                sensors.firstOrNull { manager.registerListener(listener,it,SensorManager.SENSOR_DELAY_GAME) }
            } else if (event == Lifecycle.Event.ON_PAUSE) manager.unregisterListener(listener)
        }
        lifecycle.addObserver(observer)
        onDispose { manager.unregisterListener(listener); lifecycle.removeObserver(observer) }
    }
    return tilt
}

internal fun Modifier.tilted(tilt: State<Offset>) = graphicsLayer {
    cameraDistance = size.width * 12f
    rotationX = tilt.value.y
    rotationY = tilt.value.x
    translationX = tilt.value.x * .30f * density
    translationY = tilt.value.y * .30f * density
}

package family.chaos.platform

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface

/** Gravity along the screen. Listens only between [start] and [stop]. */
class Tilt(context: Context, private val rotation: () -> Int) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? =
        manager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val available: Boolean get() = sensor != null

    /** Pull to the right and down the screen in m/s², relative to how the phone was held at the start. */
    var right = 0f
        private set
    var down = 0f
        private set

    private var restRight = 0f
    private var restDown = 0f
    private var samples = 0

    fun start() {
        level()
        sensor?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() = manager.unregisterListener(this)

    /** Takes the way the phone is held right now as "flat". */
    fun level() {
        samples = 0
        restRight = 0f
        restDown = 0f
        right = 0f
        down = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0]
        val y = event.values[1]
        val (r, d) = onScreen(x, y, rotation())
        if (samples < REST_SAMPLES) {
            samples++
            restRight += (r - restRight) / samples
            restDown += (d - restDown) / samples
            return
        }
        right = r - restRight.coerceIn(-MAX_REST, MAX_REST)
        down = d - restDown.coerceIn(-MAX_REST, MAX_REST)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val REST_SAMPLES = 15
        /** About 45 degrees. Held steeper than that, the phone could not be tilted any further. */
        private const val MAX_REST = 6.9f

        /** The sensor reports the push against gravity in the phone's own axes, with y pointing up. */
        fun onScreen(x: Float, y: Float, rotation: Int): Pair<Float, Float> = when (rotation) {
            Surface.ROTATION_90 -> y to x
            Surface.ROTATION_180 -> x to -y
            Surface.ROTATION_270 -> -y to -x
            else -> -x to y
        }
    }
}

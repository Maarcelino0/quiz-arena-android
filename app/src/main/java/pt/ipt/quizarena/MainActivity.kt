package pt.ipt.quizarena

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider

class MainActivity : ComponentActivity(), SensorEventListener {
    private lateinit var model: GameViewModel
    private lateinit var sensors: SensorManager
    private var tilt: Tilt? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model = ViewModelProvider(this)[GameViewModel::class.java]
        sensors = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        setContent { QuizArena(model, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) }
    }

    override fun onResume() {
        super.onResume()
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        sensors.unregisterListener(this)
        tilt = null
        model.updateTilt(null)
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val x = -event.values[0].toDouble()
        val y = event.values[1].toDouble()
        if (!x.isFinite() || !y.isFinite()) return
        val last = tilt
        val filtered = if (last == null) Tilt(x, y) else Tilt(
            last.x * 0.75 + x * 0.25, last.y * 0.75 + y * 0.25
        )
        tilt = filtered
        model.updateTilt(filtered)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

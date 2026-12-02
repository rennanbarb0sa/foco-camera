package com.rennan.foco.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Tremor da mão (giroscópio) e inclinação do horizonte (gravidade). */
class LeituraSensores {
    var tremor by mutableFloatStateOf(0f)   // rad/s suavizado
    var desvio by mutableFloatStateOf(0f)   // graus fora do nível
    var deitado by mutableStateOf(false)    // celular virado para cima/baixo
}

@Composable
fun rememberSensores(): LeituraSensores {
    val ctx = LocalContext.current
    val leitura = remember { LeituraSensores() }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val ouvinte = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                when (e.sensor.type) {
                    Sensor.TYPE_GYROSCOPE -> {
                        val m = sqrt(x * x + y * y + z * z)
                        leitura.tremor = leitura.tremor * 0.85f + m * 0.15f
                    }
                    Sensor.TYPE_GRAVITY -> {
                        val angulo = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
                        val alvo = (angulo / 90f).roundToInt() * 90f
                        leitura.desvio = angulo - alvo
                        leitura.deitado = abs(z) > 8.5f
                    }
                }
            }

            override fun onAccuracyChanged(s: Sensor?, precisao: Int) = Unit
        }
        listOf(Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GRAVITY).forEach { tipo ->
            sm.getDefaultSensor(tipo)?.let { sm.registerListener(ouvinte, it, SensorManager.SENSOR_DELAY_UI) }
        }
        onDispose { sm.unregisterListener(ouvinte) }
    }
    return leitura
}

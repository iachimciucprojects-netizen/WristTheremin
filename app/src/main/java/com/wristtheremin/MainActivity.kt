package com.wristtheremin

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * WristTheremin: play music by moving your arm.
 *
 * - Raise the hand (forearm tilts up): higher note. Two octaves, C4 to C6.
 * - Turn the wrist away from flat: louder and brighter. Flat is silent.
 * - Crown: change the scale. Tap: echo on or off.
 */
class MainActivity : Activity(), SensorEventListener {

    private lateinit var view: ThereminView
    private lateinit var sensors: SensorManager
    private lateinit var vibrator: Vibrator
    private val synth = Synth()

    private var scaleIndex = 1
    private var crownAcc = 0f
    private var snapped: Int? = null
    private var lastTick = 0L
    private var lastSound = SystemClock.uptimeMillis()
    private var running = false

    // smoothed sensor angles, degrees
    private var elev = 0f
    private var roll = 0f
    private var first = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = ThereminView(this)
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        setContentView(view)
        sensors = getSystemService(SensorManager::class.java)
        vibrator = getSystemService(VibratorManager::class.java).defaultVibrator
        scaleIndex = getPreferences(MODE_PRIVATE).getInt("scale", 1).coerceIn(0, Music.scales.lastIndex)
        synth.echo = getPreferences(MODE_PRIVATE).getBoolean("echo", false)
        view.scale = Music.scales[scaleIndex]
        view.echo = synth.echo
        // Remote control over adb for testing and screen recordings. Only the shell (which holds
        // DUMP) can send it, e.g. adb shell am broadcast -a com.wristtheremin.REMOTE --ef elev 20 --ef roll 40
        // Send --ez release true to hand control back to the sensor.
        registerReceiver(remote, IntentFilter("com.wristtheremin.REMOTE"), "android.permission.DUMP", null, RECEIVER_EXPORTED)
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(remote)
    }

    @Volatile private var remoteHold = false

    private val remote = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.getBooleanExtra("release", false)) { remoteHold = false; return }
            remoteHold = true
            apply(i.getFloatExtra("elev", elev), i.getFloatExtra("roll", roll), smooth = false)
        }
    }

    override fun onResume() {
        super.onResume()
        view.requestFocus()
        first = true
        val g = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        g?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        synth.targetVol = 0f
        synth.start()
        running = true
        view.postOnAnimation(frame)
    }

    override fun onPause() {
        super.onPause()
        running = false
        sensors.unregisterListener(this)
        synth.targetVol = 0f
        synth.stop()
        getPreferences(MODE_PRIVATE).edit().putInt("scale", scaleIndex).putBoolean("echo", synth.echo).apply()
    }

    private val frame = object : Runnable {
        override fun run() {
            if (!running) return
            view.level = synth.level
            val now = SystemClock.uptimeMillis()
            if (synth.level > 0.04f) lastSound = now
            view.silentFor = now - lastSound
            view.invalidate()
            view.postOnAnimation(this)
        }
    }

    // ------------------------------------------------------------------ the arm

    override fun onSensorChanged(e: SensorEvent) {
        val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
        val g = sqrt(x * x + y * y + z * z).coerceAtLeast(0.1f)
        // Gravity points up out of the screen when the watch lies flat. The watch's x axis runs
        // along the forearm towards the hand (crown side), so raising the hand tilts x upwards.
        val e1 = Math.toDegrees(asin((x / g).coerceIn(-1f, 1f).toDouble())).toFloat()
        // Rotation of the wrist around the forearm: 0 when the screen faces up.
        val r1 = Math.toDegrees(atan2(y.toDouble(), z.toDouble())).toFloat()
        if (remoteHold) return
        if (first) { elev = e1; roll = r1; first = false }
        apply(e1, r1, smooth = true)
    }

    private fun apply(e1: Float, r1: Float, smooth: Boolean) {
        if (smooth) { elev += (e1 - elev) * 0.35f; roll += (r1 - roll) * 0.35f } else { elev = e1; roll = r1 }

        // pitch: forearm from 40° down to 40° up spans the two octaves
        val pos = ((elev + 40f) / 80f).coerceIn(0f, 1f)
        val raw = Music.LOW + (Music.HIGH - Music.LOW) * pos
        val scale = Music.scales[scaleIndex]
        val s = Music.snap(raw, scale, snapped)
        val midi = s?.toFloat() ?: raw
        if (s != null && s != snapped && synth.level > 0.1f) tick()
        snapped = s

        // volume: a small dead zone around flat, full at about 55° either way
        val turn = abs(roll)
        val vol = ((turn - 10f) / 45f).coerceIn(0f, 1f)

        synth.glideMs = if (s == null) 25f else 45f
        synth.targetFreq = Music.freq(midi)
        synth.targetVol = vol * vol * (3 - 2 * vol)   // smoothstep: soft start, firm top
        view.pos = pos
        view.midi = midi
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun tick() {
        val now = SystemClock.uptimeMillis()
        if (now - lastTick < 70) return
        lastTick = now
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    }

    // ------------------------------------------------------------------ crown and touch

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL && event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            crownAcc += -event.getAxisValue(MotionEvent.AXIS_SCROLL)
            val step = 0.22f   // about a fifth of a turn per scale on the TicWatch crown
            var changed = false
            while (crownAcc >= step) { scaleIndex = (scaleIndex + 1) % Music.scales.size; crownAcc -= step; changed = true }
            while (crownAcc <= -step) { scaleIndex = (scaleIndex - 1 + Music.scales.size) % Music.scales.size; crownAcc += step; changed = true }
            if (changed) {
                view.scale = Music.scales[scaleIndex]
                snapped = null
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private var downAt = 0L
    private var downX = 0f
    private var downY = 0f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downAt = SystemClock.uptimeMillis(); downX = e.x; downY = e.y }
            MotionEvent.ACTION_UP -> {
                val short = SystemClock.uptimeMillis() - downAt < 400
                val still = abs(e.x - downX) < 30 && abs(e.y - downY) < 30
                if (short && still) {
                    synth.echo = !synth.echo
                    view.echo = synth.echo
                    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                }
            }
        }
        return true
    }
}

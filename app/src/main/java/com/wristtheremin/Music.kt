package com.wristtheremin

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Scales, note names and the snapping that keeps any movement in tune. */
object Music {
    const val LOW = 60f   // C4: the watch speaker is quiet below this
    const val HIGH = 84f  // C6

    class Scale(val name: String, val steps: IntArray?)

    val scales = listOf(
        Scale("Свободно", null),
        Scale("Пентатоника", intArrayOf(0, 2, 4, 7, 9)),
        Scale("Минорная пента", intArrayOf(0, 3, 5, 7, 10)),
        Scale("Блюз", intArrayOf(0, 3, 5, 6, 7, 10)),
        Scale("Мажор", intArrayOf(0, 2, 4, 5, 7, 9, 11)),
        Scale("Минор", intArrayOf(0, 2, 3, 5, 7, 8, 10)),
    )

    private val names = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")

    fun freq(midi: Float) = 440f * 2f.pow((midi - 69f) / 12f)

    fun name(midi: Float): String {
        val m = midi.roundToInt()
        return names[((m % 12) + 12) % 12] + (m / 12 - 1)
    }

    /** The notes of a scale inside the playable range. */
    fun notes(scale: Scale): List<Int> =
        (LOW.toInt()..HIGH.toInt()).filter { m -> scale.steps?.contains(m % 12) ?: true }

    /**
     * Snap a continuous pitch to the scale. Keeps the current note until another one is clearly
     * closer, so a hand that trembles on a boundary doesn't flutter between two notes.
     */
    fun snap(raw: Float, scale: Scale, current: Int?): Int? {
        if (scale.steps == null) return null
        val notes = notes(scale)
        val best = notes.minByOrNull { abs(it - raw) } ?: return null
        if (current != null && current in notes && abs(current - raw) < abs(best - raw) + 0.35f) return current
        return best
    }
}

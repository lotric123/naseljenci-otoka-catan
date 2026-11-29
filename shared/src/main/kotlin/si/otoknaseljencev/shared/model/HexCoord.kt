package si.otoknaseljencev.shared.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class HexCoord(val q: Int, val r: Int) {
    fun neighbors(): List<HexCoord> = listOf(
        HexCoord(q + 1, r),
        HexCoord(q + 1, r - 1),
        HexCoord(q, r - 1),
        HexCoord(q - 1, r),
        HexCoord(q - 1, r + 1),
        HexCoord(q, r + 1)
    )

    fun toPixel(hexSize: Double = 1.0): Pair<Double, Double> {
        val x = hexSize * SQRT_3 * (q + r / 2.0)
        val y = hexSize * 1.5 * r
        return x to y
    }

    fun cornerOffset(cornerIndex: Int, hexSize: Double = 1.0): Pair<Double, Double> {
        val angleRad = (60.0 * cornerIndex - 30.0) * (PI / 180.0)
        return (hexSize * cos(angleRad)) to (hexSize * sin(angleRad))
    }

    companion object {
        private val SQRT_3 = sqrt(3.0)
    }
}

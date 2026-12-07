package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class ThumbHashTest {
    private fun image(w: Int, h: Int, pixel: (Int, Int) -> Int): ByteArray {
        val rgba = ByteArray(w * h * 4)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixel(x, y)
                val i = (y * w + x) * 4
                rgba[i] = (c shr 16).toByte()
                rgba[i + 1] = (c shr 8).toByte()
                rgba[i + 2] = c.toByte()
                rgba[i + 3] = 0xFF.toByte()
            }
        }
        return rgba
    }

    @Test
    fun opaqueImageGivesAShortHash() {
        val hash = ThumbHash.encode(100, 75, image(100, 75) { x, _ -> if (x < 50) 0xD02020 else 0x2040E0 })
        assertThat(hash.size).isAtMost(25)
        assertThat(ThumbHash.approximateAspectRatio(hash)).isWithin(0.35f).of(100f / 75f)
    }

    @Test
    fun solidColorRoundTrips() {
        val hash = ThumbHash.encode(40, 40, image(40, 40) { _, _ -> 0x3080C0 })
        val decoded = ThumbHash.decode(hash)
        assertThat(decoded.width).isEqualTo(32)
        assertThat(decoded.height).isEqualTo(32)
        val center = (16 * 32 + 16) * 4
        val r = decoded.rgba[center].toInt() and 0xFF
        val g = decoded.rgba[center + 1].toInt() and 0xFF
        val b = decoded.rgba[center + 2].toInt() and 0xFF
        assertThat(abs(r - 0x30)).isLessThan(16)
        assertThat(abs(g - 0x80)).isLessThan(16)
        assertThat(abs(b - 0xC0)).isLessThan(16)
        assertThat(decoded.rgba[center + 3].toInt() and 0xFF).isEqualTo(255)
    }

    @Test
    fun leftAndRightHalvesKeepTheirColors() {
        val hash = ThumbHash.encode(60, 30, image(60, 30) { x, _ -> if (x < 30) 0xFF0000 else 0x0000FF })
        val decoded = ThumbHash.decode(hash)
        assertThat(decoded.width).isGreaterThan(decoded.height)
        val row = decoded.height / 2
        val left = (row * decoded.width + 2) * 4
        val right = (row * decoded.width + decoded.width - 3) * 4
        assertThat(decoded.rgba[left].toInt() and 0xFF).isGreaterThan(decoded.rgba[left + 2].toInt() and 0xFF)
        assertThat(decoded.rgba[right + 2].toInt() and 0xFF).isGreaterThan(decoded.rgba[right].toInt() and 0xFF)
    }
}

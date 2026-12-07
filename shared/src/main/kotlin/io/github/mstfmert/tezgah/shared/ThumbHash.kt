package io.github.mstfmert.tezgah.shared

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * ThumbHash: a ~25 byte blurred preview of an image, shown while the real image loads.
 * The server encodes it once per photo; the app decodes it into a tiny bitmap.
 *
 * Kotlin port of the reference algorithm by Evan Wallace (MIT licensed):
 * https://github.com/evanw/thumbhash
 */
object ThumbHash {
    class Image(val width: Int, val height: Int, val rgba: ByteArray)

    private fun round(value: Double): Int = floor(value + 0.5).toInt()

    /** Encodes an image of at most 100×100 pixels, given as RGBA bytes. */
    fun encode(width: Int, height: Int, rgba: ByteArray): ByteArray {
        require(width in 1..100 && height in 1..100) { "${width}x$height doesn't fit in 100x100" }
        require(rgba.size == width * height * 4)
        val pixels = width * height

        var avgR = 0.0
        var avgG = 0.0
        var avgB = 0.0
        var avgA = 0.0
        for (i in 0 until pixels) {
            val j = i * 4
            val alpha = u(rgba[j + 3]) / 255.0
            avgR += alpha / 255.0 * u(rgba[j])
            avgG += alpha / 255.0 * u(rgba[j + 1])
            avgB += alpha / 255.0 * u(rgba[j + 2])
            avgA += alpha
        }
        if (avgA > 0) {
            avgR /= avgA
            avgG /= avgA
            avgB /= avgA
        }

        val hasAlpha = avgA < pixels
        val lLimit = if (hasAlpha) 5 else 7
        val lx = max(1, round(lLimit.toDouble() * width / max(width, height)))
        val ly = max(1, round(lLimit.toDouble() * height / max(width, height)))
        val l = DoubleArray(pixels)
        val p = DoubleArray(pixels)
        val q = DoubleArray(pixels)
        val a = DoubleArray(pixels)

        for (i in 0 until pixels) {
            val j = i * 4
            val alpha = u(rgba[j + 3]) / 255.0
            val r = avgR * (1 - alpha) + alpha / 255.0 * u(rgba[j])
            val g = avgG * (1 - alpha) + alpha / 255.0 * u(rgba[j + 1])
            val b = avgB * (1 - alpha) + alpha / 255.0 * u(rgba[j + 2])
            l[i] = (r + g + b) / 3
            p[i] = (r + g) / 2 - b
            q[i] = r - g
            a[i] = alpha
        }

        class Channel(val dc: Double, val ac: DoubleArray, val scale: Double)

        fun encodeChannel(channel: DoubleArray, nx: Int, ny: Int): Channel {
            var dc = 0.0
            val ac = ArrayList<Double>()
            var scale = 0.0
            val fx = DoubleArray(width)
            for (cy in 0 until ny) {
                var cx = 0
                while (cx * ny < nx * (ny - cy)) {
                    var f = 0.0
                    for (x in 0 until width) fx[x] = cos(PI / width * cx * (x + 0.5))
                    for (y in 0 until height) {
                        val fy = cos(PI / height * cy * (y + 0.5))
                        for (x in 0 until width) f += channel[x + y * width] * fx[x] * fy
                    }
                    f /= pixels
                    if (cx > 0 || cy > 0) {
                        ac += f
                        scale = max(scale, abs(f))
                    } else {
                        dc = f
                    }
                    cx++
                }
            }
            val normalized = DoubleArray(ac.size) { if (scale > 0) 0.5 + 0.5 / scale * ac[it] else ac[it] }
            return Channel(dc, normalized, scale)
        }

        val lc = encodeChannel(l, max(3, lx), max(3, ly))
        val pc = encodeChannel(p, 3, 3)
        val qc = encodeChannel(q, 3, 3)
        val ac = if (hasAlpha) encodeChannel(a, 5, 5) else null

        val isLandscape = width > height
        val header24 = round(63 * lc.dc) or
            (round(31.5 + 31.5 * pc.dc) shl 6) or
            (round(31.5 + 31.5 * qc.dc) shl 12) or
            (round(31 * lc.scale) shl 18) or
            ((if (hasAlpha) 1 else 0) shl 23)
        val header16 = (if (isLandscape) ly else lx) or
            (round(63 * pc.scale) shl 3) or
            (round(63 * qc.scale) shl 9) or
            ((if (isLandscape) 1 else 0) shl 15)

        val channels = listOfNotNull(lc, pc, qc, ac)
        val acStart = if (hasAlpha) 6 else 5
        val acCount = channels.sumOf { it.ac.size }
        val hash = ByteArray(acStart + (acCount + 1) / 2)
        hash[0] = (header24 and 255).toByte()
        hash[1] = ((header24 shr 8) and 255).toByte()
        hash[2] = (header24 shr 16).toByte()
        hash[3] = (header16 and 255).toByte()
        hash[4] = (header16 shr 8).toByte()
        if (ac != null) hash[5] = (round(15 * ac.dc) or (round(15 * ac.scale) shl 4)).toByte()

        var acIndex = 0
        for (channel in channels) {
            for (f in channel.ac) {
                val index = acStart + (acIndex shr 1)
                hash[index] = (u(hash[index]) or (round(15 * f) shl ((acIndex and 1) shl 2))).toByte()
                acIndex++
            }
        }
        return hash
    }

    /** Width divided by height of the original image, roughly. */
    fun approximateAspectRatio(hash: ByteArray): Float {
        val header = u(hash[3])
        val hasAlpha = (u(hash[2]) and 0x80) != 0
        val isLandscape = (u(hash[4]) and 0x80) != 0
        val lx = if (isLandscape) (if (hasAlpha) 5 else 7) else header and 7
        val ly = if (isLandscape) header and 7 else (if (hasAlpha) 5 else 7)
        return lx.toFloat() / ly.toFloat()
    }

    /** Decodes a hash into a small RGBA image (at most 32 pixels on its longest side). */
    fun decode(hash: ByteArray): Image {
        require(hash.size >= 5)
        val header24 = u(hash[0]) or (u(hash[1]) shl 8) or (u(hash[2]) shl 16)
        val header16 = u(hash[3]) or (u(hash[4]) shl 8)
        val lDc = (header24 and 63) / 63.0
        val pDc = ((header24 shr 6) and 63) / 31.5 - 1
        val qDc = ((header24 shr 12) and 63) / 31.5 - 1
        val lScale = ((header24 shr 18) and 31) / 31.0
        val hasAlpha = (header24 shr 23) != 0
        val pScale = ((header16 shr 3) and 63) / 63.0
        val qScale = ((header16 shr 9) and 63) / 63.0
        val isLandscape = (header16 shr 15) != 0
        val lx = max(3, if (isLandscape) (if (hasAlpha) 5 else 7) else header16 and 7)
        val ly = max(3, if (isLandscape) header16 and 7 else (if (hasAlpha) 5 else 7))
        val aDc = if (hasAlpha) (u(hash[5]) and 15) / 15.0 else 1.0
        val aScale = if (hasAlpha) (u(hash[5]) shr 4) / 15.0 else 0.0

        val acStart = if (hasAlpha) 6 else 5
        var acIndex = 0
        fun decodeChannel(nx: Int, ny: Int, scale: Double): DoubleArray {
            val ac = ArrayList<Double>()
            for (cy in 0 until ny) {
                var cx = if (cy > 0) 0 else 1
                while (cx * ny < nx * (ny - cy)) {
                    val index = acStart + (acIndex shr 1)
                    val byte = if (index < hash.size) u(hash[index]) else 0
                    ac += (((byte shr ((acIndex and 1) shl 2)) and 15) / 7.5 - 1) * scale
                    acIndex++
                    cx++
                }
            }
            return ac.toDoubleArray()
        }
        val lAc = decodeChannel(lx, ly, lScale)
        val pAc = decodeChannel(3, 3, pScale * 1.25)
        val qAc = decodeChannel(3, 3, qScale * 1.25)
        val aAc = if (hasAlpha) decodeChannel(5, 5, aScale) else DoubleArray(0)

        val ratio = approximateAspectRatio(hash)
        val w = round(if (ratio > 1) 32.0 else 32.0 * ratio).coerceAtLeast(1)
        val h = round(if (ratio > 1) 32.0 / ratio else 32.0).coerceAtLeast(1)
        val rgba = ByteArray(w * h * 4)
        val fx = DoubleArray(max(lx, if (hasAlpha) 5 else 3))
        val fy = DoubleArray(max(ly, if (hasAlpha) 5 else 3))
        var i = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                var lum = lDc
                var p = pDc
                var q = qDc
                var alpha = aDc
                for (cx in fx.indices) fx[cx] = cos(PI / w * (x + 0.5) * cx)
                for (cy in fy.indices) fy[cy] = cos(PI / h * (y + 0.5) * cy)

                var j = 0
                for (cy in 0 until ly) {
                    var cx = if (cy > 0) 0 else 1
                    val fy2 = fy[cy] * 2
                    while (cx * ly < lx * (ly - cy)) {
                        lum += lAc[j] * fx[cx] * fy2
                        cx++
                        j++
                    }
                }
                j = 0
                for (cy in 0 until 3) {
                    var cx = if (cy > 0) 0 else 1
                    val fy2 = fy[cy] * 2
                    while (cx < 3 - cy) {
                        val f = fx[cx] * fy2
                        p += pAc[j] * f
                        q += qAc[j] * f
                        cx++
                        j++
                    }
                }
                if (hasAlpha) {
                    j = 0
                    for (cy in 0 until 5) {
                        var cx = if (cy > 0) 0 else 1
                        val fy2 = fy[cy] * 2
                        while (cx < 5 - cy) {
                            alpha += aAc[j] * fx[cx] * fy2
                            cx++
                            j++
                        }
                    }
                }

                val b = lum - 2.0 / 3.0 * p
                val r = (3 * lum - b + q) / 2
                val g = r - q
                rgba[i] = channel(r)
                rgba[i + 1] = channel(g)
                rgba[i + 2] = channel(b)
                rgba[i + 3] = channel(alpha)
                i += 4
            }
        }
        return Image(w, h, rgba)
    }

    private fun channel(value: Double): Byte = max(0.0, 255 * min(1.0, value)).toInt().toByte()

    private fun u(b: Byte): Int = b.toInt() and 0xFF
}

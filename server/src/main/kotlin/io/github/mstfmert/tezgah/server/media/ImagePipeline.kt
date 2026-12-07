package io.github.mstfmert.tezgah.server.media

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.shared.ThumbHash
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.MemoryCacheImageOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Turns an uploaded photo into the two sizes the app shows, plus a ThumbHash placeholder.
 *
 * Every photo is decoded and re-encoded, never stored as uploaded. That strips EXIF (GPS location,
 * device serials), neutralizes files crafted to exploit image decoders on other phones, and keeps
 * sizes predictable. Images over 40 megapixels are refused before decoding (decompression bombs).
 */
object ImagePipeline {
    const val MAX_UPLOAD_BYTES = 10 * 1024 * 1024
    const val MAX_PIXELS = 40_000_000L
    const val LARGE = 1600
    const val THUMB = 480
    private const val QUALITY = 0.85f

    class Processed(val large: ByteArray, val thumb: ByteArray, val width: Int, val height: Int, val thumbHash: String)

    enum class Format { JPEG, PNG, WEBP }

    fun detect(b: ByteArray): Format? = when {
        b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte() -> Format.JPEG
        b.size >= 8 && b.copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) -> Format.PNG
        b.size >= 12 && String(b, 0, 4, Charsets.US_ASCII) == "RIFF" && String(b, 8, 4, Charsets.US_ASCII) == "WEBP" -> Format.WEBP
        else -> null
    }

    fun process(bytes: ByteArray): Processed {
        if (bytes.size > MAX_UPLOAD_BYTES) throw ApiException.tooLarge()
        val format = detect(bytes) ?: throw unsupported()
        val source = decode(bytes, format)
        val large = resize(source, LARGE)
        val thumb = resize(large, THUMB)
        val tiny = resize(thumb, 100)
        return Processed(
            large = encodeJpeg(large),
            thumb = encodeJpeg(thumb),
            width = large.width,
            height = large.height,
            thumbHash = Base64.getEncoder().encodeToString(ThumbHash.encode(tiny.width, tiny.height, rgba(tiny))),
        )
    }

    private fun decode(bytes: ByteArray, format: Format): BufferedImage {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull()
                ?: throw if (format == Format.WEBP) unsupported("WebP is not supported, send JPEG or PNG") else unsupported()
            try {
                reader.input = input
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                if (width <= 0 || height <= 0) throw unsupported()
                if (width.toLong() * height > MAX_PIXELS) throw ApiException.unprocessable("image_too_large", "Image has too many pixels")
                return reader.read(0) ?: throw unsupported()
            } catch (e: ApiException) {
                throw e
            } catch (e: Exception) {
                throw unsupported()
            } finally {
                reader.dispose()
            }
        }
    }

    /** Scales so the longest side is at most [maxSide], in halving steps for quality, onto opaque RGB. */
    internal fun resize(image: BufferedImage, maxSide: Int): BufferedImage {
        val longest = max(image.width, image.height)
        val scale = if (longest > maxSide) maxSide.toDouble() / longest else 1.0
        val targetW = max(1, (image.width * scale).roundToInt())
        val targetH = max(1, (image.height * scale).roundToInt())
        var current = image
        var w = image.width
        var h = image.height
        do {
            w = if (w / 2 >= targetW) w / 2 else targetW
            h = if (h / 2 >= targetH) h / 2 else targetH
            val next = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
            val g = next.createGraphics()
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
                g.color = Color.WHITE // transparent PNG areas become white, not black
                g.fillRect(0, 0, w, h)
                g.drawImage(current, 0, 0, w, h, null)
            } finally {
                g.dispose()
            }
            current = next
        } while (w != targetW || h != targetH)
        return current
    }

    private fun encodeJpeg(image: BufferedImage): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val out = ByteArrayOutputStream()
        try {
            MemoryCacheImageOutputStream(out).use { stream ->
                writer.output = stream
                val params = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = QUALITY
                }
                writer.write(null, IIOImage(image, null, null), params)
            }
        } finally {
            writer.dispose()
        }
        return out.toByteArray()
    }

    private fun rgba(image: BufferedImage): ByteArray {
        val out = ByteArray(image.width * image.height * 4)
        var i = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val argb = image.getRGB(x, y)
                out[i++] = (argb shr 16).toByte()
                out[i++] = (argb shr 8).toByte()
                out[i++] = argb.toByte()
                out[i++] = (argb ushr 24).toByte()
            }
        }
        return out
    }

    private fun unsupported(message: String = "Only JPEG, PNG or WebP images are accepted") = ApiException.badRequest(message)
}

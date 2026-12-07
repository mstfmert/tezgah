package io.github.mstfmert.tezgah.data.work

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

interface PhotoPreparer {
    suspend fun prepare(uris: List<Uri>): List<File>
}

/**
 * Turns picked images into upload-ready JPEGs in app storage: scaled to at most [maxSide] px,
 * rotated upright, and stripped of EXIF metadata such as GPS location. Copying matters because the
 * photo picker's URI permission ends with the activity, while the upload may run much later.
 */
class ImageDecoderPhotoPreparer(
    private val context: Context,
    private val maxSide: Int = 1600,
    private val quality: Int = 85,
) : PhotoPreparer {
    private val dir get() = File(context.filesDir, "pending_uploads").apply { mkdirs() }

    override suspend fun prepare(uris: List<Uri>): List<File> = withContext(Dispatchers.IO) {
        uris.map { uri -> prepare(uri) }
    }

    private fun prepare(uri: Uri): File {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        // ImageDecoder applies the EXIF orientation while decoding; re-encoding drops the rest of EXIF.
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (w, h) = info.size.width to info.size.height
            val scale = maxSide.toFloat() / max(w, h)
            if (scale < 1f) decoder.setTargetSize((w * scale).roundToInt(), (h * scale).roundToInt())
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        bitmap.recycle()
        return file
    }
}

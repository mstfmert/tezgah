package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.Rules
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.io.path.exists

class PhotoTest {
    /** Puts an EXIF segment with a fake GPS marker right after the JPEG start marker. */
    private fun withExif(jpeg: ByteArray): ByteArray {
        val payload = "Exif\u0000\u0000GPSLatitude=41.0082;GPSLongitude=28.9784;Serial=SECRET123".toByteArray(Charsets.ISO_8859_1)
        val length = payload.size + 2
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + payload
        return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
    }

    @Test
    fun `photos are re-encoded in two sizes, without metadata, with a placeholder hash`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        val response = env.client.uploadPhoto(seller.token, listing.id, withExif(jpeg(3000, 2000)))
        assertThat(response.status).isEqualTo(HttpStatusCode.Created)
        val photo = response.body<PhotoDto>()
        assertThat(photo.width).isEqualTo(1600)
        assertThat(photo.height).isEqualTo(1067)
        assertThat(Base64.getDecoder().decode(photo.thumbHash).size).isAtMost(25)

        val large = env.client.get(photo.url)
        assertThat(large.status).isEqualTo(HttpStatusCode.OK)
        assertThat(large.headers[HttpHeaders.CacheControl]).contains("max-age=31536000")
        val bytes = large.readRawBytes()
        assertThat(String(bytes, Charsets.ISO_8859_1)).doesNotContain("GPSLatitude")
        assertThat(String(bytes, Charsets.ISO_8859_1)).doesNotContain("SECRET123")

        val thumb = ImageIO.read(ByteArrayInputStream(env.client.get(photo.thumbUrl).readRawBytes()))
        assertThat(maxOf(thumb.width, thumb.height)).isEqualTo(480)

        val detail = env.client.get("/api/v1/listings/${listing.id}").body<ListingDto>()
        assertThat(detail.photos).containsExactly(photo)
    }

    @Test
    fun `non-images, oversized files and decompression bombs are refused`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        assertThat(env.client.uploadPhoto(seller.token, listing.id, "not an image".toByteArray()).status).isEqualTo(HttpStatusCode.BadRequest)
        // Valid JPEG header, broken body.
        assertThat(env.client.uploadPhoto(seller.token, listing.id, jpeg().copyOfRange(0, 200)).status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.client.uploadPhoto(seller.token, listing.id, ByteArray(11 * 1024 * 1024) { 0xFF.toByte() }).status)
            .isEqualTo(HttpStatusCode.PayloadTooLarge)
        assertThat(env.client.uploadPhoto(seller.token, listing.id, pngHeader(60_000, 60_000)).status).isEqualTo(HttpStatusCode.UnprocessableEntity)
    }

    /** A PNG that claims to be huge: only the header is needed to refuse it before decoding. */
    private fun pngHeader(width: Int, height: Int): ByteArray {
        val ihdr = java.nio.ByteBuffer.allocate(13).putInt(width).putInt(height).put(8).put(2).put(0).put(0).put(0).array()
        val crc = java.util.zip.CRC32().apply {
            update("IHDR".toByteArray())
            update(ihdr)
        }.value.toInt()
        return byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
            java.nio.ByteBuffer.allocate(4).putInt(13).array() + "IHDR".toByteArray() + ihdr + java.nio.ByteBuffer.allocate(4).putInt(crc).array() +
            ByteArray(64)
    }

    @Test
    fun `only the owner uploads, and the photo limit holds`() = serverTest { env ->
        val seller = env.register()
        val other = env.register()
        val listing = env.createListing(seller.token)
        assertThat(env.client.uploadPhoto(other.token, listing.id, jpeg(100, 100)).status).isEqualTo(HttpStatusCode.Forbidden)
        repeat(Rules.MAX_PHOTOS) { assertThat(env.client.uploadPhoto(seller.token, listing.id, jpeg(100, 100)).status).isEqualTo(HttpStatusCode.Created) }
        assertThat(env.client.uploadPhoto(seller.token, listing.id, jpeg(100, 100)).status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun `deleted photos lose their files through the outbox`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        env.client.uploadPhoto(seller.token, listing.id, jpeg())
        val keys = env.services.db.read { env.services.listings.photoKeys(this, java.util.UUID.fromString(listing.id)) }
        val files = keys.map { env.services.media.localFile(it)!! }
        assertThat(files.all { it.exists() }).isTrue()

        env.client.delete("/api/v1/listings/${listing.id}") { bearerAuth(seller.token) }
        // Files stay until the worker runs: the deletion only happens after the transaction committed.
        assertThat(files.all { it.exists() }).isTrue()
        env.services.outbox.runOnce()
        assertThat(files.none { it.exists() }).isTrue()
    }

    @Test
    fun `media paths can't escape the media folder`() = serverTest { env ->
        for (path in listOf("/media/../../etc/passwd", "/media/p/aa/..%2F..%2Fsecret.jpg", "/media/p/xx/whatever.jpg")) {
            assertThat(env.client.get(path).status).isEqualTo(HttpStatusCode.NotFound)
        }
    }
}

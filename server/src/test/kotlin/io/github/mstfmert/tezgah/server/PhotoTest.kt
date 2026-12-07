package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.Rules
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import org.junit.Test

class PhotoTest {
    @Test
    fun uploadedPhotoIsServedBack() = serverTest { env ->
        val owner = env.client.register()
        val listing = env.client.createListing(owner.token)
        val response = env.client.uploadPhoto(owner.token, listing.id, FAKE_JPEG)
        assertThat(response.status).isEqualTo(HttpStatusCode.Created)
        val url = response.body<ListingDto>().photoUrls.single()
        assertThat(url).matches("/images/[0-9a-f-]{36}\\.jpg")

        val image = env.client.get(url)
        assertThat(image.bodyAsBytes()).isEqualTo(FAKE_JPEG)
        assertThat(image.headers[HttpHeaders.CacheControl]).contains("max-age")
    }

    @Test
    fun nonImagesAreRejectedWhateverTheyClaim() = serverTest { env ->
        val owner = env.client.register()
        val listing = env.client.createListing(owner.token)
        val response = env.client.uploadPhoto(owner.token, listing.id, "<script>alert(1)</script>".toByteArray(), "evil.jpg")
        assertThat(response.status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun onlyTheOwnerCanAddPhotos() = serverTest { env ->
        val owner = env.client.register()
        val stranger = env.client.register()
        val listing = env.client.createListing(owner.token)
        assertThat(env.client.uploadPhoto(stranger.token, listing.id, FAKE_JPEG).status).isEqualTo(HttpStatusCode.Forbidden)
    }

    @Test
    fun photoLimitIsEnforced() = serverTest { env ->
        val owner = env.client.register()
        val listing = env.client.createListing(owner.token)
        repeat(Rules.MAX_PHOTOS) {
            assertThat(env.client.uploadPhoto(owner.token, listing.id, FAKE_JPEG).status).isEqualTo(HttpStatusCode.Created)
        }
        assertThat(env.client.uploadPhoto(owner.token, listing.id, FAKE_JPEG).status).isEqualTo(HttpStatusCode.BadRequest)
        val photos = env.client.get("/api/listings/${listing.id}").body<ListingDto>().photoUrls
        assertThat(photos).hasSize(Rules.MAX_PHOTOS)
    }

    @Test
    fun oversizedPhotoIsRejected() = serverTest { env ->
        val owner = env.client.register()
        val listing = env.client.createListing(owner.token)
        val big = FAKE_JPEG + ByteArray(ImageStore.MAX_BYTES)
        assertThat(env.client.uploadPhoto(owner.token, listing.id, big).status).isEqualTo(HttpStatusCode.PayloadTooLarge)
    }

    @Test
    fun imageRouteRejectsPathTricks() = serverTest { env ->
        for (path in listOf("/images/..%2Ftest.db", "/images/test.db", "/images/abc.jpg")) {
            assertThat(env.client.get(path).status).isEqualTo(HttpStatusCode.NotFound)
        }
    }

    @Test
    fun magicNumbersAreDetected() {
        assertThat(ImageStore.detect(FAKE_JPEG)).isEqualTo(ImageStore.Type.JPEG)
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0)
        assertThat(ImageStore.detect(png)).isEqualTo(ImageStore.Type.PNG)
        val webp = "RIFF".toByteArray() + ByteArray(4) + "WEBPVP8 ".toByteArray()
        assertThat(ImageStore.detect(webp)).isEqualTo(ImageStore.Type.WEBP)
        assertThat(ImageStore.detect("GIF89a".toByteArray())).isNull()
        assertThat(ImageStore.detect(ByteArray(0))).isNull()
    }
}

package io.github.mstfmert.tezgah.ui.home

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.SortOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class QuerySavedStateTest {
    @Test
    fun `a search with every filter survives a trip through a Bundle`() {
        val query = ListingQuery(
            text = "iphone 13",
            categoryId = "electronics.phones",
            city = "İzmir",
            district = "Karşıyaka",
            minPriceKurus = 1_000_000,
            maxPriceKurus = 3_000_000,
            sort = SortOrder.PRICE_ASC,
            attributes = mapOf("storage_gb" to "128 GB"),
        )
        // What the system does with saved state when it kills the process in the background.
        val bundle = Bundle().apply { putSerializable("query", query.toSavedState()) }
        val parcel = android.os.Parcel.obtain()
        bundle.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val restored = Bundle.CREATOR.createFromParcel(parcel)
        parcel.recycle()

        @Suppress("DEPRECATION", "UNCHECKED_CAST")
        val saved = restored.getSerializable("query") as Map<String, String>
        assertThat(restoreQuery(saved)).isEqualTo(query)
    }

    @Test
    fun `nothing saved is the home page`() {
        assertThat(restoreQuery(null)).isEqualTo(ListingQuery())
    }
}

package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OfferTest {
    private var seq = 0L
    private fun offer(id: String, sender: String, amount: Long) =
        MessageDto(id, "c", ++seq, sender, MessageKind.OFFER, sentAt = seq, amountKurus = amount)
    private fun answer(offerId: String, accepted: Boolean) = MessageDto(
        "a$offerId",
        "c",
        ++seq,
        null,
        MessageKind.SYSTEM,
        systemCode = if (accepted) SystemMessageCode.OFFER_ACCEPTED else SystemMessageCode.OFFER_DECLINED,
        sentAt = seq,
        replyTo = offerId,
    )

    @Test
    fun statusFollowsFromHistory() {
        val history = listOf(
            offer("1", "buyer", 500),
            answer("1", accepted = false),
            offer("2", "buyer", 600),
            offer("3", "buyer", 650),
            MessageDto("t", "c", ++seq, "seller", text = "olur", sentAt = seq),
            offer("4", "buyer", 700),
            answer("4", accepted = true),
        )
        assertThat(offerStatuses(history)).containsExactly(
            "1",
            OfferStatus.DECLINED,
            "2",
            OfferStatus.SUPERSEDED,
            "3",
            OfferStatus.SUPERSEDED,
            "4",
            OfferStatus.ACCEPTED,
        ).inOrder()
    }

    @Test
    fun offersMustBeBelowThePriceAndNotLowballs() {
        assertThat(Rules.minOffer(100_000)).isEqualTo(20_000)
        assertThat(Rules.minOffer(1_001)).isEqualTo(201)
        assertThat(Rules.validateOffer(20_000, 100_000)).isEmpty()
        assertThat(Rules.validateOffer(99_999, 100_000)).isEmpty()
        assertThat(Rules.validateOffer(100_000, 100_000).single().rule).isEqualTo(FieldError.Rule.OUT_OF_RANGE)
        assertThat(Rules.validateOffer(19_999, 100_000).single().rule).isEqualTo(FieldError.Rule.TOO_SHORT)
        assertThat(Rules.validateOffer(0, 100_000).single().rule).isEqualTo(FieldError.Rule.REQUIRED)
    }

    @Test
    fun savedQueriesReadBack() {
        val query = ListingQuery(
            text = "iphone",
            categoryId = "electronics.phones",
            city = "İzmir",
            minPriceKurus = 5,
            sort = SortOrder.PRICE_ASC,
            attributes = mapOf("storage_gb" to "128 GB|256 GB"),
        )
        assertThat(listingQueryOf(query.toParameters())).isEqualTo(query)
        assertThat(listingQueryOf(mapOf("minPrice" to "x", "sort" to "BOGUS"))).isEqualTo(ListingQuery())
    }
}

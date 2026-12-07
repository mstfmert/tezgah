package io.github.mstfmert.tezgah.ui

import kotlinx.serialization.Serializable

// Navigation destinations. They live in the shared UI module so a feature can read its own arguments
// (with toRoute) without depending on the app module or on another feature.

@Serializable object HomeRoute

@Serializable object FavoritesRoute

@Serializable object SellRoute

@Serializable object ChatsRoute

@Serializable object ProfileRoute

@Serializable object AuthRoute

@Serializable object AccountRoute

@Serializable object SessionsRoute

@Serializable object BlockedRoute

@Serializable data class ListingRoute(val id: String)

@Serializable data class SellerRoute(val userId: String, val name: String)

/** [offer] opens the offer sheet right away, for "Make an offer" on a listing page. */
@Serializable data class ChatRoute(val conversationId: String, val offer: Boolean = false)

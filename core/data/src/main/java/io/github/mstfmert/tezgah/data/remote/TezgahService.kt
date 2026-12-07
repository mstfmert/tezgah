package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.shared.AppConfigDto
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.DeleteAccountRequest
import io.github.mstfmert.tezgah.shared.IntegrityRequest
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.PhoneCodeCheck
import io.github.mstfmert.tezgah.shared.PhoneCodeRequest
import io.github.mstfmert.tezgah.shared.PhoneCodeSent
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.PriceHintDto
import io.github.mstfmert.tezgah.shared.PushTokenRequest
import io.github.mstfmert.tezgah.shared.ReadRequest
import io.github.mstfmert.tezgah.shared.RefreshRequest
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.ReportRequest
import io.github.mstfmert.tezgah.shared.RespondOfferRequest
import io.github.mstfmert.tezgah.shared.SaveSearchRequest
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.SendOfferRequest
import io.github.mstfmert.tezgah.shared.SessionDto
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.github.mstfmert.tezgah.shared.UpdateMeRequest
import io.github.mstfmert.tezgah.shared.UserDto
import io.github.mstfmert.tezgah.shared.WsTicketDto
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

/** The call needs no session and never carries a token. */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Public

/** The call works signed out, but sends the token when there is one (favorites in the feed). */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class OptionalAuth

/**
 * The server's v1 API as Retrofit sees it, relative to `<base>/api/v1/`. Calls without
 * [Public] or [OptionalAuth] need a session: [AuthInterceptor] adds the token and
 * [TokenAuthenticator] refreshes it on a 401.
 *
 * Every call returns [Response] so [RetrofitTezgahApi] can turn error bodies into [ApiError].
 */
@Suppress("TooManyFunctions") // One function per endpoint.
interface TezgahService {
    @Public
    @GET("config")
    suspend fun config(): Response<AppConfigDto>

    @Public
    @GET("catalog")
    suspend fun catalog(@Header("If-None-Match") etag: String?): Response<CatalogDto>

    @Public
    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): Response<AuthResponse>

    @Public
    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    @Public
    @POST("auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): Response<AuthTokens>

    @Public
    @POST("auth/phone/code")
    suspend fun requestLoginCode(
        @Body request: PhoneCodeRequest,
        @Header(IntegrityRequest.HEADER) integrity: String?,
    ): Response<PhoneCodeSent>

    @Public
    @POST("auth/phone/login")
    suspend fun phoneLogin(@Body request: PhoneCodeCheck): Response<AuthResponse>

    @POST("auth/logout")
    suspend fun logout(): Response<Unit>

    @POST("auth/logout-all")
    suspend fun logoutAll(): Response<Unit>

    @GET("me")
    suspend fun me(): Response<MeDto>

    @PATCH("me")
    suspend fun updateMe(@Body request: UpdateMeRequest): Response<MeDto>

    @HTTP(method = "DELETE", path = "me", hasBody = true)
    suspend fun deleteAccount(@Body request: DeleteAccountRequest): Response<Unit>

    @POST("me/export")
    suspend fun exportData(): Response<ResponseBody>

    @GET("me/sessions")
    suspend fun sessions(): Response<List<SessionDto>>

    @DELETE("me/sessions/{id}")
    suspend fun revokeSession(@Path("id") id: String): Response<Unit>

    @POST("me/phone/code")
    suspend fun requestPhoneCode(
        @Body request: PhoneCodeRequest,
        @Header(IntegrityRequest.HEADER) integrity: String?,
    ): Response<PhoneCodeSent>

    @POST("me/phone")
    suspend fun confirmPhone(@Body request: PhoneCodeCheck): Response<MeDto>

    @DELETE("me/phone")
    suspend fun removePhone(): Response<MeDto>

    @GET("me/listings")
    suspend fun myListings(): Response<List<ListingDto>>

    @GET("me/favorites")
    suspend fun favorites(): Response<List<ListingDto>>

    @GET("me/blocks")
    suspend fun blockedUsers(): Response<List<UserDto>>

    @GET("me/saved-searches")
    suspend fun savedSearches(): Response<List<SavedSearchDto>>

    @POST("me/saved-searches")
    suspend fun saveSearch(@Body request: SaveSearchRequest): Response<SavedSearchDto>

    @POST("me/saved-searches/{id}/seen")
    suspend fun markSavedSearchSeen(@Path("id") id: String): Response<Unit>

    @DELETE("me/saved-searches/{id}")
    suspend fun deleteSavedSearch(@Path("id") id: String): Response<Unit>

    @PUT("me/push-token")
    suspend fun registerPushToken(@Body request: PushTokenRequest): Response<Unit>

    @DELETE("me/push-token")
    suspend fun unregisterPushToken(): Response<Unit>

    @OptionalAuth
    @GET("listings")
    suspend fun listings(
        @QueryMap query: Map<String, String>,
        @Query("cursor") cursor: String?,
        @Query("limit") limit: Int,
    ): Response<ListingPage>

    @OptionalAuth
    @GET("listings/{id}")
    suspend fun listing(@Path("id") id: String): Response<ListingDto>

    @POST("listings")
    suspend fun createListing(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: CreateListingRequest,
    ): Response<ListingDto>

    @PATCH("listings/{id}")
    suspend fun updateListing(@Path("id") id: String, @Body request: UpdateListingRequest): Response<ListingDto>

    @DELETE("listings/{id}")
    suspend fun deleteListing(@Path("id") id: String): Response<Unit>

    @Multipart
    @POST("listings/{id}/photos")
    suspend fun uploadPhoto(@Path("id") listingId: String, @Part photo: MultipartBody.Part): Response<PhotoDto>

    @Public
    @GET("users/{id}")
    suspend fun user(@Path("id") id: String): Response<UserDto>

    @OptionalAuth
    @GET("users/{id}/listings")
    suspend fun userListings(@Path("id") id: String): Response<List<ListingDto>>

    @Public
    @GET("price-hint")
    suspend fun priceHint(@Query("category") categoryId: String): Response<PriceHintDto>

    @PUT("favorites/{listingId}")
    suspend fun addFavorite(@Path("listingId") listingId: String): Response<Unit>

    @DELETE("favorites/{listingId}")
    suspend fun removeFavorite(@Path("listingId") listingId: String): Response<Unit>

    @GET("conversations")
    suspend fun conversations(): Response<List<ConversationDto>>

    @GET("conversations/{id}")
    suspend fun conversation(@Path("id") id: String): Response<ConversationDto>

    @POST("conversations")
    suspend fun startConversation(@Body request: StartConversationRequest): Response<ConversationDto>

    @GET("conversations/{id}/messages")
    suspend fun messages(
        @Path("id") conversationId: String,
        @Query("afterSeq") afterSeq: Long?,
        @Query("beforeSeq") beforeSeq: Long?,
        @Query("limit") limit: Int,
    ): Response<List<MessageDto>>

    @POST("conversations/{id}/messages")
    suspend fun sendMessage(@Path("id") conversationId: String, @Body request: SendMessageRequest): Response<MessageDto>

    @POST("conversations/{id}/read")
    suspend fun markRead(@Path("id") conversationId: String, @Body request: ReadRequest): Response<Unit>

    @POST("conversations/{id}/offers")
    suspend fun sendOffer(@Path("id") conversationId: String, @Body request: SendOfferRequest): Response<MessageDto>

    @POST("conversations/{id}/offers/{offerId}/respond")
    suspend fun respondOffer(
        @Path("id") conversationId: String,
        @Path("offerId") offerId: String,
        @Body request: RespondOfferRequest,
    ): Response<MessageDto>

    @POST("ws-ticket")
    suspend fun wsTicket(): Response<WsTicketDto>

    @POST("reports")
    suspend fun report(@Body request: ReportRequest): Response<Unit>

    @PUT("blocks/{userId}")
    suspend fun block(@Path("userId") userId: String): Response<Unit>

    @DELETE("blocks/{userId}")
    suspend fun unblock(@Path("userId") userId: String): Response<Unit>
}

package io.github.mstfmert.tezgah.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.ui.auth.AuthScreen
import io.github.mstfmert.tezgah.ui.chat.ChatScreen
import io.github.mstfmert.tezgah.ui.chat.ConversationsScreen
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.detail.ListingDetailScreen
import io.github.mstfmert.tezgah.ui.favorites.FavoritesScreen
import io.github.mstfmert.tezgah.ui.home.HomeScreen
import io.github.mstfmert.tezgah.ui.profile.ProfileScreen
import io.github.mstfmert.tezgah.ui.sell.SellScreen
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import javax.inject.Inject
import kotlin.reflect.KClass

@Serializable object HomeRoute
@Serializable object FavoritesRoute
@Serializable object SellRoute
@Serializable object ChatsRoute
@Serializable object ProfileRoute
@Serializable data class ListingRoute(val id: Long)
@Serializable data class ChatRoute(val conversationId: Long, val otherName: String, val listingTitle: String)

sealed interface RootState {
    data object Loading : RootState
    data object SignedOut : RootState
    data class SignedIn(val userId: Long) : RootState
}

@HiltViewModel
class RootViewModel @Inject constructor(auth: AuthRepository) : ViewModel() {
    val state: StateFlow<RootState> = auth.session
        .map { if (it == null) RootState.SignedOut else RootState.SignedIn(it.userId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RootState.Loading)
}

/** Shows sign-in when there is no session (including after a 401), otherwise the app. */
@Composable
fun TezgahRoot(viewModel: RootViewModel = hiltViewModel()) {
    when (val state = viewModel.state.collectAsStateWithLifecycle().value) {
        RootState.Loading -> FullScreenLoading()
        RootState.SignedOut -> AuthScreen()
        is RootState.SignedIn -> MainNavigation(state.userId)
    }
}

private data class Tab(val route: Any, val type: KClass<*>, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(HomeRoute, HomeRoute::class, R.string.nav_home, Icons.Outlined.Search, Icons.Filled.Search),
    Tab(FavoritesRoute, FavoritesRoute::class, R.string.nav_favorites, Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite),
    Tab(SellRoute, SellRoute::class, R.string.nav_sell, Icons.Outlined.AddCircleOutline, Icons.Filled.AddCircle),
    Tab(ChatsRoute, ChatsRoute::class, R.string.nav_chats, Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    Tab(ProfileRoute, ProfileRoute::class, R.string.nav_profile, Icons.Outlined.Person, Icons.Filled.Person),
)

@Composable
private fun MainNavigation(userId: Long) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val showBar = tabs.any { tab -> destination?.hierarchy?.any { it.hasRoute(tab.type) } == true }

    // The outer Scaffold only reserves room for the bottom bar; each screen handles its own insets.
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected = destination?.hierarchy?.any { it.hasRoute(tab.type) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        val openListing: (Long) -> Unit = { nav.navigate(ListingRoute(it)) }
        NavHost(nav, startDestination = HomeRoute, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable<HomeRoute> { HomeScreen(onOpenListing = openListing) }
            composable<FavoritesRoute> { FavoritesScreen(onOpenListing = openListing) }
            composable<SellRoute> {
                SellScreen(onPublished = { id ->
                    nav.navigate(ListingRoute(id)) { popUpTo(HomeRoute) }
                })
            }
            composable<ChatsRoute> {
                ConversationsScreen(onOpen = { nav.navigate(ChatRoute(it.id, it.otherUserName, it.listingTitle)) })
            }
            composable<ProfileRoute> { ProfileScreen(onOpenListing = openListing) }
            composable<ListingRoute> {
                ListingDetailScreen(
                    currentUserId = userId,
                    onBack = { nav.popBackStack() },
                    onOpenChat = { nav.navigate(ChatRoute(it.id, it.otherUserName, it.listingTitle)) },
                )
            }
            composable<ChatRoute> { entry ->
                val route = entry.toRoute<ChatRoute>()
                ChatScreen(
                    currentUserId = userId,
                    otherName = route.otherName,
                    listingTitle = route.listingTitle,
                    onBack = { nav.popBackStack() },
                )
            }
        }
    }
}

package io.github.mstfmert.tezgah.ui

import android.content.Intent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.repository.AppStatus
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.ui.account.AccountScreen
import io.github.mstfmert.tezgah.ui.account.BlockedUsersScreen
import io.github.mstfmert.tezgah.ui.account.SessionsScreen
import io.github.mstfmert.tezgah.ui.auth.AuthScreen
import io.github.mstfmert.tezgah.ui.auth.SignInPrompt
import io.github.mstfmert.tezgah.ui.chat.ChatScreen
import io.github.mstfmert.tezgah.ui.chat.ConversationsScreen
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.LocalCatalog
import io.github.mstfmert.tezgah.ui.components.LocalNavAnimatedVisibilityScope
import io.github.mstfmert.tezgah.ui.components.LocalSharedTransitionScope
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.detail.ListingDetailScreen
import io.github.mstfmert.tezgah.ui.detail.SellerScreen
import io.github.mstfmert.tezgah.ui.favorites.FavoritesScreen
import io.github.mstfmert.tezgah.ui.home.HomeScreen
import io.github.mstfmert.tezgah.ui.profile.ProfileScreen
import io.github.mstfmert.tezgah.ui.sell.SellScreen
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.reflect.KClass

sealed interface RootState {
    data object Loading : RootState
    data object UpdateRequired : RootState

    /** [userId] is null for guests: browsing is open to everyone, acting needs an account. */
    data class Ready(val userId: String?) : RootState
}

@HiltViewModel
class RootViewModel @Inject constructor(auth: AuthRepository, private val catalogs: CatalogRepository) : ViewModel() {
    val catalog = catalogs.catalog

    val state: StateFlow<RootState> = combine(auth.session, catalogs.status) { session, status ->
        if (status == AppStatus.UpdateRequired) RootState.UpdateRequired else RootState.Ready(session?.userId)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RootState.Loading)

    init {
        viewModelScope.launch { catalogs.refresh() }
    }
}

@Composable
fun TezgahRoot(viewModel: RootViewModel = hiltViewModel()) {
    when (val state = viewModel.state.collectAsStateWithLifecycle().value) {
        RootState.Loading -> FullScreenLoading()

        RootState.UpdateRequired -> UpdateRequiredScreen()

        is RootState.Ready -> {
            val catalog by viewModel.catalog.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalCatalog provides catalog) { MainNavigation(state.userId) }
        }
    }
}

@Composable
private fun UpdateRequiredScreen() {
    val context = LocalContext.current
    MessageState(
        icon = Icons.Outlined.SystemUpdate,
        title = stringResource(R.string.update_required_title),
        body = stringResource(R.string.update_required_body),
    ) {
        PrimaryButton(stringResource(R.string.update_now), onClick = {
            val uri = "market://details?id=${context.packageName}".toUri()
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        })
    }
}

private data class Tab(val route: Any, val type: KClass<*>, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(HomeRoute, HomeRoute::class, R.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home),
    Tab(FavoritesRoute, FavoritesRoute::class, R.string.nav_favorites, Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite),
    Tab(SellRoute, SellRoute::class, R.string.nav_sell, Icons.Filled.Add, Icons.Filled.Add),
    Tab(ChatsRoute, ChatsRoute::class, R.string.nav_chats, Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    Tab(ProfileRoute, ProfileRoute::class, R.string.nav_profile, Icons.Outlined.Person, Icons.Filled.Person),
)

private fun NavHostController.openTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
@OptIn(ExperimentalSharedTransitionApi::class)
private fun MainNavigation(userId: String?) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val onTab = tabs.any { tab -> destination?.hierarchy?.any { it.hasRoute(tab.type) } == true }
    // Listing an item is a focused full-screen flow with its own close button, so the tabs step aside.
    val selling = userId != null && destination?.hasRoute(SellRoute::class) == true
    val showBar = onTab && !selling

    // Signing out (or a session ending on the server) leaves private screens behind: start over at home.
    var lastUser by remember { mutableStateOf(userId) }
    LaunchedEffect(userId) {
        if (lastUser != null && userId == null) {
            nav.navigate(HomeRoute) { popUpTo(nav.graph.id) { inclusive = true } }
        }
        lastUser = userId
    }

    // The outer Scaffold only reserves room for the bottom bar; each screen handles its own insets.
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            AnimatedVisibility(showBar, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
                    tabs.forEach { tab ->
                        val selected = destination?.hierarchy?.any { it.hasRoute(tab.type) } == true
                        val isSell = tab.route == SellRoute
                        NavigationBarItem(
                            selected = selected,
                            onClick = { nav.openTab(tab.route) },
                            icon = {
                                if (isSell) {
                                    // The sell tab is a filled accent pill: the one action the app wants to make easy.
                                    // Measured as a normal 24 dp icon so its label lines up with the others; the pill draws past it.
                                    Box(Modifier.size(24.dp).wrapContentSize(unbounded = true)) {
                                        androidx.compose.material3.Surface(
                                            color = MaterialTheme.colorScheme.secondary,
                                            contentColor = MaterialTheme.colorScheme.onSecondary,
                                            shape = CircleShape,
                                            modifier = Modifier.size(width = 56.dp, height = 34.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) { Icon(tab.icon, contentDescription = null) }
                                        }
                                    }
                                } else {
                                    Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null)
                                }
                            },
                            label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = if (isSell) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        val openListing: (String) -> Unit = { nav.navigate(ListingRoute(it)) }
        val openChat: (String) -> Unit = { nav.navigate(ChatRoute(it)) }
        val signIn: () -> Unit = { nav.navigate(AuthRoute) }

        SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                NavHost(nav, startDestination = HomeRoute, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
                    composable<HomeRoute> {
                        Animated { HomeScreen(onOpenListing = openListing, signedIn = userId != null, currentUserId = userId, onSignIn = signIn, onSell = { nav.openTab(SellRoute) }) }
                    }
                    composable<FavoritesRoute> {
                        if (userId == null) {
                            SignInPrompt(R.string.prompt_favorites, onSignIn = signIn)
                        } else {
                            Animated { FavoritesScreen(onOpenListing = openListing) }
                        }
                    }
                    composable<SellRoute> {
                        if (userId == null) {
                            SignInPrompt(R.string.prompt_sell, onSignIn = signIn)
                        } else {
                            SellScreen(
                                onPublish = { id -> nav.navigate(ListingRoute(id)) { popUpTo(HomeRoute) } },
                                onClose = { nav.openTab(HomeRoute) },
                            )
                        }
                    }
                    composable<ChatsRoute> {
                        if (userId == null) {
                            SignInPrompt(R.string.prompt_chats, onSignIn = signIn)
                        } else {
                            ConversationsScreen(onOpen = openChat)
                        }
                    }
                    composable<ProfileRoute> {
                        if (userId == null) {
                            SignInPrompt(R.string.prompt_profile, onSignIn = signIn)
                        } else {
                            ProfileScreen(
                                onOpenListing = openListing,
                                onOpenAccount = { nav.navigate(AccountRoute) },
                                onOpenSessions = { nav.navigate(SessionsRoute) },
                                onOpenBlockedUsers = { nav.navigate(BlockedRoute) },
                                onSell = { nav.openTab(SellRoute) },
                            )
                        }
                    }
                    composable<AuthRoute> { AuthScreen(onDone = { nav.popBackStack() }) }
                    composable<ListingRoute> {
                        Animated {
                            ListingDetailScreen(
                                currentUserId = userId,
                                onBack = { nav.popBackStack() },
                                onOpenChat = { id, offer -> nav.navigate(ChatRoute(id, offer)) },
                                onOpenSeller = { id, name -> nav.navigate(SellerRoute(id, name)) },
                                onSignIn = signIn,
                                onOpenListing = openListing,
                            )
                        }
                    }
                    composable<SellerRoute> { entry ->
                        val route = entry.toRoute<SellerRoute>()
                        Animated { SellerScreen(name = route.name, onBack = { nav.popBackStack() }, onOpenListing = openListing) }
                    }
                    composable<ChatRoute> {
                        ChatScreen(
                            currentUserId = userId.orEmpty(),
                            onBack = { nav.popBackStack() },
                            onOpenListing = openListing,
                        )
                    }
                    composable<AccountRoute> { AccountScreen(onBack = { nav.popBackStack() }) }
                    composable<SessionsRoute> { SessionsScreen(onBack = { nav.popBackStack() }) }
                    composable<BlockedRoute> { BlockedUsersScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}

/** Hands the destination's enter/exit animation to shared elements (a listing photo flying to its page). */
@Composable
private fun AnimatedContentScope.Animated(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this, content = content)
}

package io.github.mstfmert.tezgah.ui

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.util.Consumer
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import com.google.android.play.core.install.model.AppUpdateType
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.privacy.DiagnosticsConsent
import io.github.mstfmert.tezgah.data.repository.AppStatus
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.firebase.Diagnostics
import io.github.mstfmert.tezgah.firebase.PushRegistration
import io.github.mstfmert.tezgah.firebase.RemoteFlags
import io.github.mstfmert.tezgah.notify.DeepLinks
import io.github.mstfmert.tezgah.notify.SavedSearchAlertScheduler
import io.github.mstfmert.tezgah.play.FlexibleUpdates
import io.github.mstfmert.tezgah.play.PlayInAppReview
import io.github.mstfmert.tezgah.play.rememberInAppUpdates
import io.github.mstfmert.tezgah.play.rememberUpdateLauncher
import io.github.mstfmert.tezgah.ui.account.AccountScreen
import io.github.mstfmert.tezgah.ui.account.BlockedUsersScreen
import io.github.mstfmert.tezgah.ui.account.SessionsScreen
import io.github.mstfmert.tezgah.ui.auth.AuthScreen
import io.github.mstfmert.tezgah.ui.auth.SignInPrompt
import io.github.mstfmert.tezgah.ui.chat.ChatScreen
import io.github.mstfmert.tezgah.ui.chat.ConversationsScreen
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.InAppReview
import io.github.mstfmert.tezgah.ui.components.LocalCatalog
import io.github.mstfmert.tezgah.ui.components.LocalInAppReview
import io.github.mstfmert.tezgah.ui.components.LocalNavAnimatedVisibilityScope
import io.github.mstfmert.tezgah.ui.components.LocalSharedTransitionScope
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.detail.ListingDetailScreen
import io.github.mstfmert.tezgah.ui.detail.SellerScreen
import io.github.mstfmert.tezgah.ui.favorites.FavoritesScreen
import io.github.mstfmert.tezgah.ui.home.ARG_SAVED_SEARCH
import io.github.mstfmert.tezgah.ui.home.HomeScreen
import io.github.mstfmert.tezgah.ui.profile.ProfileScreen
import io.github.mstfmert.tezgah.ui.sell.SellScreen
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
class RootViewModel @Inject constructor(
    auth: AuthRepository,
    private val catalogs: CatalogRepository,
    alerts: SavedSearchAlertScheduler,
    push: PushRegistration,
    private val consent: DiagnosticsConsent,
    private val diagnostics: Diagnostics,
    flags: RemoteFlags,
) : ViewModel() {
    val catalog = catalogs.catalog

    /** Whether a Play rating may be asked for (Remote Config can pause it). */
    val reviewEnabled = flags.inAppReviewEnabled

    /** The one-time question about usage statistics and crash reports is still unanswered. */
    val askDiagnostics: StateFlow<Boolean> = consent.choices
        .map { consent.available && !it.answered }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun answerDiagnostics(allow: Boolean) {
        viewModelScope.launch { consent.answer(allow) }
    }

    fun screenShown(name: String) = diagnostics.screen(name)

    val state: StateFlow<RootState> = combine(auth.session, catalogs.status) { session, status ->
        if (status == AppStatus.UpdateRequired) RootState.UpdateRequired else RootState.Ready(session?.userId)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RootState.Loading)

    init {
        viewModelScope.launch { catalogs.refresh() }
        // Saved-search alerts belong to an account: they run while someone is signed in.
        viewModelScope.launch {
            auth.session.map { it != null }.distinctUntilChanged().collect { signedIn ->
                if (signedIn) {
                    alerts.start()
                    // New-message pushes are tied to the session, so each sign-in registers this device again.
                    launch { push.register() }
                } else {
                    alerts.stop()
                }
            }
        }
    }
}

@Composable
fun TezgahRoot(viewModel: RootViewModel = hiltViewModel()) {
    when (val state = viewModel.state.collectAsStateWithLifecycle().value) {
        RootState.Loading -> FullScreenLoading()

        RootState.UpdateRequired -> UpdateRequiredScreen()

        is RootState.Ready -> {
            val catalog by viewModel.catalog.collectAsStateWithLifecycle()
            val activity = LocalActivity.current
            val scope = rememberCoroutineScope()
            val review = remember(activity) { activity?.takeIf { viewModel.reviewEnabled }?.let { PlayInAppReview(it, scope) } ?: InAppReview {} }
            CompositionLocalProvider(LocalCatalog provides catalog, LocalInAppReview provides review) {
                MainNavigation(state.userId, onScreen = viewModel::screenShown)
            }
            if (viewModel.askDiagnostics.collectAsStateWithLifecycle().value) DiagnosticsQuestion(onAnswer = viewModel::answerDiagnostics)
        }
    }
}

/** Asked once: usage statistics and crash reports stay off unless the person allows them. Both answers weigh the same. */
@Composable
private fun DiagnosticsQuestion(onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        // Dismissing is not an answer: the question comes back next time.
        onDismissRequest = {},
        title = { Text(stringResource(R.string.diagnostics_title)) },
        text = { Text(stringResource(R.string.diagnostics_body)) },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text(stringResource(R.string.diagnostics_allow)) } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.diagnostics_decline)) } },
    )
}

@Composable
private fun UpdateRequiredScreen() {
    val context = LocalContext.current
    val updates = rememberInAppUpdates()
    val launcher = rememberUpdateLauncher()
    val scope = rememberCoroutineScope()

    // Installed from Play: its full-screen update starts right away. Otherwise the button opens the store.
    suspend fun update(): Boolean = updates.available()?.let { updates.start(it, AppUpdateType.IMMEDIATE, launcher) } == true
    LaunchedEffect(Unit) { update() }
    MessageState(
        icon = Icons.Outlined.SystemUpdate,
        title = stringResource(R.string.update_required_title),
        body = stringResource(R.string.update_required_body),
    ) {
        PrimaryButton(stringResource(R.string.update_now), onClick = {
            scope.launch {
                if (!update()) {
                    val uri = "market://details?id=${context.packageName}".toUri()
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                }
            }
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
private fun MainNavigation(userId: String?, onScreen: (String) -> Unit) {
    val nav = rememberNavController()

    // Screen views for usage statistics (dropped unless the person allowed them): the route's class name.
    val currentOnScreen by rememberUpdatedState(onScreen)
    DisposableEffect(nav) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            destination.route?.substringBefore('/')?.substringBefore('?')?.substringAfterLast('.')?.let { currentOnScreen(it) }
        }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val onTab = tabs.any { tab -> destination?.hierarchy?.any { it.hasRoute(tab.type) } == true }
    // Listing an item is a focused full-screen flow with its own close button, so the tabs step aside.
    val selling = userId != null && destination?.hasRoute(SellRoute::class) == true
    val showBar = onTab && !selling

    // Links that arrive while the app is open (a notification, a shared listing) go to the same graph.
    val activity = LocalActivity.current as? ComponentActivity
    DisposableEffect(nav, activity) {
        val listener = Consumer<Intent> { nav.handleDeepLink(it) }
        activity?.addOnNewIntentListener(listener)
        onDispose { activity?.removeOnNewIntentListener(listener) }
    }

    // Signing out (or a session ending on the server) leaves private screens behind: start over at home.
    var lastUser by remember { mutableStateOf(userId) }
    LaunchedEffect(userId) {
        if (lastUser != null && userId == null) {
            nav.navigate(HomeRoute) { popUpTo(nav.graph.id) { inclusive = true } }
        }
        lastUser = userId
    }

    // The outer Scaffold only reserves room for the bottom bar; each screen handles its own insets.
    val snackbar = remember { SnackbarHostState() }
    FlexibleUpdates(snackbar)

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) },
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
                    composable<HomeRoute>(
                        deepLinks = listOf(
                            navDeepLink { uriPattern = DeepLinks.HOME },
                            navDeepLink { uriPattern = "${DeepLinks.SAVED_SEARCH_BASE}/{$ARG_SAVED_SEARCH}" },
                        ),
                    ) {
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
                    composable<ListingRoute>(deepLinks = DeepLinks.listingBases.map { navDeepLink<ListingRoute>(basePath = it) }) {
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
                    composable<ChatRoute>(deepLinks = listOf(navDeepLink<ChatRoute>(basePath = DeepLinks.CHAT_BASE))) {
                        // A notification can open a chat after its account signed out.
                        if (userId == null) {
                            SignInPrompt(R.string.prompt_chats, onSignIn = signIn)
                        } else {
                            ChatScreen(currentUserId = userId, onBack = { nav.popBackStack() }, onOpenListing = openListing)
                        }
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

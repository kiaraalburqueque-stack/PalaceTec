package com.tecsup.palacetec.ui.navigation

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tecsup.palacetec.R
import com.tecsup.palacetec.data.local.Session
import com.tecsup.palacetec.data.repository.AuthRepository
import com.tecsup.palacetec.ui.appViewModel
import com.tecsup.palacetec.ui.auth.LoginScreen
import com.tecsup.palacetec.ui.auth.RegisterScreen
import com.tecsup.palacetec.ui.auth.SplashScreen
import com.tecsup.palacetec.ui.bets.BetsScreen
import com.tecsup.palacetec.ui.components.PalaceTecLogo
import com.tecsup.palacetec.ui.components.PalaceTecWordmark
import com.tecsup.palacetec.ui.home.HomeScreen
import com.tecsup.palacetec.ui.notifications.NotificationsScreen
import com.tecsup.palacetec.ui.notifications.UnreadViewModel
import com.tecsup.palacetec.ui.profile.ProfileLink
import com.tecsup.palacetec.ui.profile.ProfileScreen
import com.tecsup.palacetec.ui.responsible.ResponsibleScreen
import com.tecsup.palacetec.ui.roulette.RouletteScreen
import com.tecsup.palacetec.ui.assistant.AssistantScreen
import com.tecsup.palacetec.ui.blackjack.BlackjackScreen
import com.tecsup.palacetec.ui.settings.PushPermissionRequest
import com.tecsup.palacetec.ui.sports.SportsScreen
import com.tecsup.palacetec.ui.settings.SettingsScreen
import com.tecsup.palacetec.ui.stats.StatsScreen
import com.tecsup.palacetec.ui.wallet.WalletScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val SPLASH_MILLIS = 1_200L

object Routes {
    const val LOGIN = "login"
    const val REGISTER = "register"
}

enum class Tab(val route: String, val label: String, val title: String, @param:DrawableRes val icon: Int) {
    HOME("home", "Inicio", "PalaceTec", R.drawable.ic_home),
    ROULETTE("roulette", "Ruleta", "Ruleta", R.drawable.ic_roulette),
    BETS("bets", "Historial", "Historial de apuestas", R.drawable.ic_history),
    WALLET("wallet", "Billetera", "Billetera", R.drawable.ic_wallet),
    PROFILE("profile", "Perfil", "Mi perfil", R.drawable.ic_person),
}

/** Pantallas que se abren encima de una pestaña, con flecha para volver. */
enum class Section(val route: String, val title: String) {
    NOTIFICATIONS("notifications", "Notificaciones"),
    STATS("stats", "Estadísticas"),
    RESPONSIBLE("responsible", "Juego responsable"),
    SETTINGS("settings", "Ajustes"),
    BLACKJACK("blackjack", "Blackjack"),
    SPORTS("sports", "Deportes virtuales"),
    ASSISTANT("assistant", "Asistente PalaceTec"),
}

class SessionViewModel(private val auth: AuthRepository) : ViewModel() {
    val session: StateFlow<Session> = auth.session

    fun logout() {
        viewModelScope.launch { auth.logout() }
    }
}

/** La sesión decide el flujo: al guardarse o perderse el token se cambia de navegación completa. */
@Composable
fun PalaceTecRoot(viewModel: SessionViewModel = appViewModel { SessionViewModel(it.authRepository) }) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    // La marca se ve un momento al abrir la app aunque la sesión se lea al instante.
    var splashShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SPLASH_MILLIS)
        splashShown = true
    }
    if (!splashShown) {
        SplashScreen()
        return
    }
    when (val current = session) {
        Session.Loading -> SplashScreen()
        Session.LoggedOut -> AuthFlow()
        // Otra sesión parte de cero: no hereda pestañas ni datos del jugador anterior.
        is Session.LoggedIn -> key(current.token) { PlayerFlow(viewModel::logout) }
    }
}

@Composable
private fun AuthFlow() {
    val nav = rememberNavController()
    // Cada pantalla de acceso pinta su fondo detrás de las barras del sistema y se aparta de ellas.
    Scaffold(contentWindowInsets = WindowInsets(0)) { padding ->
        NavHost(nav, startDestination = Routes.LOGIN, modifier = Modifier.padding(padding)) {
            composable(Routes.LOGIN) { LoginScreen(onRegister = { nav.navigate(Routes.REGISTER) }) }
            composable(Routes.REGISTER) { RegisterScreen(onBackToLogin = { nav.popBackStack() }) }
        }
    }
}

@Composable
private fun PlayerFlow(
    onLogout: () -> Unit,
    unreadViewModel: UnreadViewModel = appViewModel { UnreadViewModel(it.notificationRepository) },
) {
    val nav = rememberNavController()
    val currentRoute = nav.currentBackStackEntryAsState().value?.destination?.route
    val currentTab = Tab.entries.find { it.route == currentRoute } ?: Tab.HOME
    val section = Section.entries.find { it.route == currentRoute }
    val unread by unreadViewModel.unread.collectAsStateWithLifecycle()
    PushPermissionRequest()
    // La campana se actualiza al entrar, al volver a la app y al cambiar de pantalla.
    LifecycleStartEffect(currentRoute) {
        if (section != Section.NOTIFICATIONS) unreadViewModel.refresh()
        onStopOrDispose { }
    }
    Scaffold(
        topBar = {
            if (section != null) SectionTopBar(section.title, onBack = { nav.popBackStack() })
            else PlayerTopBar(currentTab, unread, onNotifications = { nav.openSection(Section.NOTIFICATIONS) }, onLogout)
        },
        bottomBar = { if (section == null) PlayerNavigationBar(currentTab) { nav.openTab(it) } },
        floatingActionButton = {
            // En la ruleta el botón taparía la barra de apuestas.
            if (section == null && currentTab != Tab.ROULETTE) {
                FloatingActionButton(
                    onClick = { nav.openSection(Section.ASSISTANT) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) { Icon(painterResource(R.drawable.ic_chat), contentDescription = "Abrir el asistente") }
            }
        },
    ) { padding ->
        NavHost(
            nav, startDestination = Tab.HOME.route, modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) {
            composable(Tab.HOME.route) {
                HomeScreen(
                    onPlayRoulette = { nav.openTab(Tab.ROULETTE) },
                    onPlayGame = { game ->
                        when (game.playPath) {
                            "/blackjack" -> nav.openSection(Section.BLACKJACK)
                            "/deportes" -> nav.openSection(Section.SPORTS)
                            else -> nav.openTab(Tab.ROULETTE)
                        }
                    },
                    onResponsible = { nav.openSection(Section.RESPONSIBLE) },
                )
            }
            composable(Tab.ROULETTE.route) { RouletteScreen() }
            composable(Tab.BETS.route) { BetsScreen() }
            composable(Tab.WALLET.route) { WalletScreen() }
            composable(Section.NOTIFICATIONS.route) { NotificationsScreen() }
            composable(Tab.PROFILE.route) {
                ProfileScreen(
                    links = listOf(
                        ProfileLink("Estadísticas", R.drawable.ic_stats) { nav.openSection(Section.STATS) },
                        ProfileLink("Juego responsable", R.drawable.ic_shield) {
                            nav.openSection(Section.RESPONSIBLE)
                        },
                        ProfileLink("Ajustes", R.drawable.ic_settings) { nav.openSection(Section.SETTINGS) },
                    ),
                )
            }
            composable(Section.STATS.route) { StatsScreen() }
            composable(Section.RESPONSIBLE.route) { ResponsibleScreen() }
            composable(Section.SETTINGS.route) { SettingsScreen() }
            composable(Section.BLACKJACK.route) { BlackjackScreen() }
            composable(Section.SPORTS.route) { SportsScreen() }
            composable(Section.ASSISTANT.route) { AssistantScreen() }
        }
    }
}

/** Inicio queda siempre debajo y cada pestaña conserva su estado (por ejemplo, la sala elegida). */
private fun NavHostController.openTab(tab: Tab) {
    if (currentDestination?.route == tab.route) return
    if (tab == Tab.HOME) {
        popBackStack(Tab.HOME.route, inclusive = false, saveState = true)
        return
    }
    navigate(tab.route) {
        popUpTo(Tab.HOME.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun NavHostController.openSection(section: Section) {
    navigate(section.route) { launchSingleTop = true }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun topBarColors() = TopAppBarDefaults.topAppBarColors(
    containerColor = MaterialTheme.colorScheme.background,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        colors = topBarColors(),
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = "Volver")
            }
        },
    )
}

/** En Inicio va la marca; en las demás pestañas, el nombre de la pestaña. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerTopBar(tab: Tab, unread: Long, onNotifications: () -> Unit, onLogout: () -> Unit) {
    TopAppBar(
        title = {
            if (tab == Tab.HOME) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PalaceTecLogo(30.dp)
                    PalaceTecWordmark(style = MaterialTheme.typography.titleLarge)
                }
            } else {
                Text(tab.title, style = MaterialTheme.typography.titleLarge)
            }
        },
        colors = topBarColors(),
        actions = {
            IconButton(onClick = onNotifications) {
                BadgedBox(
                    badge = {
                        if (unread > 0) {
                            Badge(containerColor = MaterialTheme.colorScheme.tertiary) {
                                Text(if (unread > 99) "99+" else "$unread")
                            }
                        }
                    },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_notifications),
                        contentDescription = if (unread > 0) "Notificaciones: $unread sin leer" else "Notificaciones",
                    )
                }
            }
            IconButton(onClick = onLogout) {
                Icon(painterResource(R.drawable.ic_logout), contentDescription = "Cerrar sesión")
            }
        },
    )
}

@Composable
private fun PlayerNavigationBar(current: Tab, onSelect: (Tab) -> Unit) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
            Tab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = tab == current,
                    onClick = { onSelect(tab) },
                    icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                    label = { Text(tab.label, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

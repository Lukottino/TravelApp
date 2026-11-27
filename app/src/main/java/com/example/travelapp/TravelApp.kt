package com.example.travelapp

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.*
import com.example.travelapp.data.GamificationRules
import com.example.travelapp.data.model.Badge
import com.example.travelapp.viewmodel.AppViewModel
import androidx.navigation.NavController
import kotlinx.coroutines.delay

@Composable
fun TravelApp(viewModel: AppViewModel) {
    val navController = rememberNavController()
    val currentUser by viewModel.currentUser.collectAsState()

    // coda dei badge appena sbloccati: li mostriamo uno alla volta
    val badgeQueue = remember { mutableStateListOf<Badge>() }
    LaunchedEffect(Unit) {
        viewModel.badgeUnlocked.collect { badge -> badgeQueue.add(badge) }
    }

    // Controlla la route corrente per decidere se mostrare la BottomBar
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute !in listOf("login", "register", "addTrip", "leaderboard") &&
        currentRoute?.startsWith("tripDetail/") == false &&
        currentRoute?.startsWith("editTrip/") == false

    Scaffold(
        bottomBar = { if (showBottomBar) BottomBar(navController, viewModel) }
    ) { padding ->
      Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = if (currentUser != null) "home" else "login",
            modifier = Modifier.padding(padding)
        ) {
            // Login
            composable("login") {
                LoginScreen(
                    viewModel,
                    onLoginSuccess = {
                        navController.navigate("home") {
                            popUpTo("login") { inclusive = true }
                        }
                    },
                    onNavigateToRegister = { navController.navigate("register") }
                )
            }

            // Register
            composable("register") {
                RegisterScreen(
                    viewModel,
                    onRegisterSuccess = {
                        navController.navigate("home") {
                            popUpTo("register") { inclusive = true }
                        }
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // Home / Tabs
            composable("home") { HomeScreen(viewModel, navController) }
            composable("trips") { TripsScreen(viewModel = viewModel, navController = navController) }
            composable("addTrip") {
                AddTripScreen(
                    viewModel = viewModel,
                    onTripAdded = { navController.popBackStack() },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("tripDetail/{tripId}") { backStackEntry ->
                val tripId = backStackEntry.arguments?.getString("tripId")?.toInt() ?: 0
                TripDetailScreen(
                    viewModel = viewModel,
                    tripId = tripId,
                    onEdit = { navController.navigate("editTrip/$tripId") },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("editTrip/{tripId}") { backStackEntry ->
                val tripId = backStackEntry.arguments?.getString("tripId")?.toInt() ?: 0
                EditTripScreen(
                    viewModel = viewModel,
                    tripId = tripId,
                    onTripUpdated = { navController.popBackStack() },
                    onBack = { navController.popBackStack() }
                )
            }


            composable("map") { MapScreen(viewModel, navController) }

            composable("friends") {
                FriendsScreen(viewModel = viewModel, navController = navController)
            }

            // Profile
            composable("profile") {
                ProfileScreen(
                    viewModel = viewModel,
                    onLogout = {
                        viewModel.clearCurrentUser()
                        navController.navigate("login") {
                            popUpTo(navController.graph.startDestinationId) { inclusive = true }
                        }
                    },
                    onTripClick = { tripId -> navController.navigate("tripDetail/$tripId") },
                    onLeaderboardClick = { navController.navigate("leaderboard") }
                )
            }

            // Classifica (gamification)
            composable("leaderboard") {
                LeaderboardScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        // popup "obiettivo sbloccato": card animata dall'alto, mostra il primo badge in coda
        BadgeUnlockedPopup(
            badge = badgeQueue.firstOrNull(),
            onDismiss = { if (badgeQueue.isNotEmpty()) badgeQueue.removeAt(0) },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(padding)
        )
      }
    }
}

@Composable
private fun BadgeUnlockedPopup(badge: Badge?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // tiene l'ultimo badge mostrato, cosi' il contenuto resta visibile durante l'animazione di uscita
    val shown = remember { mutableStateOf<Badge?>(null) }

    LaunchedEffect(badge) {
        if (badge != null) {
            shown.value = badge
            vibrate(context)
            delay(3500)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = badge != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        shown.value?.let { b ->
            Card(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(b.iconName, style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            "Obiettivo sbloccato!",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            b.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        val reward = GamificationRules.rewardPoints(b.id)
                        if (reward > 0) {
                            Text(
                                "+$reward punti",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun vibrate(context: Context) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    } else {
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }
    vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
}

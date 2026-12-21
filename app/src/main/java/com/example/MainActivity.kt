package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.MainViewModel
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.CameraVisionScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.VoiceScreen
import com.example.ui.theme.AayushAiTheme

const val ROUTE_CHAT = "chat"
const val ROUTE_CAMERA = "camera"
const val ROUTE_VOICE = "voice"
const val ROUTE_ABOUT = "about"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val TopDestinations = listOf(
    NavDestination(
        route = ROUTE_CHAT,
        labelRes = R.string.nav_chat,
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_chat",
    ),
    NavDestination(
        route = ROUTE_CAMERA,
        labelRes = R.string.nav_camera,
        selectedIcon = Icons.Rounded.CameraAlt,
        unselectedIcon = Icons.Outlined.CameraAlt,
        testTag = "nav_camera",
    ),
    NavDestination(
        route = ROUTE_VOICE,
        labelRes = R.string.nav_voice,
        selectedIcon = Icons.Rounded.Mic,
        unselectedIcon = Icons.Outlined.Mic,
        testTag = "nav_voice",
    ),
    NavDestination(
        route = ROUTE_ABOUT,
        labelRes = R.string.nav_about,
        selectedIcon = Icons.Rounded.Info,
        unselectedIcon = Icons.Outlined.Info,
        testTag = "nav_about",
    ),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val prefs by viewModel.userPreferences.collectAsStateWithLifecycle()

            AayushAiTheme(themeMode = prefs.themeMode) {
                AayushAiApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun AayushAiApp(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_CHAT

    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val visionState by viewModel.visionState.collectAsStateWithLifecycle()
    val voiceScreenState by viewModel.voiceState.collectAsStateWithLifecycle()
    val voiceHardwareState by viewModel.voiceHardwareState.collectAsStateWithLifecycle()
    val prefs by viewModel.userPreferences.collectAsStateWithLifecycle()

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        TopDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        TopDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_CHAT,
                        enterTransition = { fadeIn() },
                        exitTransition = { fadeOut() },
                    ) {
                        composable(ROUTE_CHAT) {
                            ChatScreen(
                                chatState = chatState,
                                messages = messages,
                                conversations = conversations,
                                voiceState = voiceHardwareState,
                                isLiveGeminiEnabled = viewModel.isAiConfigured,
                                onSendMessage = viewModel::sendChatMessage,
                                onAttachImage = viewModel::attachChatImageFromPicker,
                                onClearPendingImage = viewModel::clearPendingChatImage,
                                onNewChat = viewModel::startNewChat,
                                onSelectConversation = viewModel::openConversation,
                                onDeleteConversation = viewModel::deleteConversation,
                                onSpeakToggle = viewModel::speakText,
                                onOpenCameraTab = { navigateToTab(ROUTE_CAMERA) },
                                onOpenVoiceTab = { navigateToTab(ROUTE_VOICE) },
                            )
                        }
                        composable(ROUTE_CAMERA) {
                            CameraVisionScreen(
                                visionState = visionState,
                                voiceState = voiceHardwareState,
                                isLiveGeminiEnabled = viewModel.isAiConfigured,
                                createCaptureFile = viewModel::createCaptureFile,
                                onImageCaptured = viewModel::setVisionImageFromFile,
                                onImagePicked = viewModel::setVisionImageFromPicker,
                                onClearImage = viewModel::clearVisionImage,
                                onPromptChange = viewModel::updateVisionPrompt,
                                onAnalyze = viewModel::analyzeVisionImage,
                                onContinueInChat = {
                                    viewModel.continueVisionInChat()
                                    navigateToTab(ROUTE_CHAT)
                                },
                                onSpeakToggle = viewModel::speakText,
                            )
                        }
                        composable(ROUTE_VOICE) {
                            VoiceScreen(
                                voiceScreenState = voiceScreenState,
                                hardwareState = voiceHardwareState,
                                autoSpeakReplies = prefs.autoSpeakReplies,
                                isLiveGeminiEnabled = viewModel.isAiConfigured,
                                onStartListening = viewModel::startVoiceListening,
                                onStopListening = viewModel::stopVoiceListening,
                                onClearError = viewModel::clearVoiceError,
                                onSubmitQuickPrompt = viewModel::submitVoicePrompt,
                                onToggleAutoSpeak = viewModel::setAutoSpeakReplies,
                                onSpeakToggle = viewModel::speakText,
                                onStopSpeaking = viewModel::stopSpeaking,
                                onOpenInChat = {
                                    viewModel.openLastVoiceInChat()
                                    navigateToTab(ROUTE_CHAT)
                                },
                            )
                        }
                        composable(ROUTE_ABOUT) {
                            AboutScreen(
                                preferences = prefs,
                                isLiveGeminiEnabled = viewModel.isAiConfigured,
                                conversationCount = conversations.size,
                                onThemeModeChange = viewModel::setThemeMode,
                                onAutoSpeakChange = viewModel::setAutoSpeakReplies,
                                onSpeechRateChange = viewModel::setSpeechRate,
                                onClearAllHistory = viewModel::clearAllHistory,
                            )
                        }
                    }
                }
            }
        }
    }
}

package com.bbs.ai

import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbs.ai.ui.ChatViewModel
import com.bbs.ai.ui.screens.AgentsScreen
import com.bbs.ai.ui.screens.ChatScreen
import com.bbs.ai.ui.screens.FilesScreen
import com.bbs.ai.ui.screens.JudicialScreen
import com.bbs.ai.domain.missions.ExecutionContext
import com.bbs.ai.ui.screens.ConversationsScreen
import com.bbs.ai.ui.screens.MissionsScreen
import com.bbs.ai.ui.screens.RideScreen
import com.bbs.ai.ui.screens.PermissionsScreen
import com.bbs.ai.ui.screens.SettingsScreen
import com.bbs.ai.ui.screens.TasksScreen
import com.bbs.ai.ui.theme.BbsAiTheme

private enum class Screen {
    CHAT, CONVERSATIONS, TASKS, MISSIONS, AGENTS, JUDICIAL, FILES,
    RIDE, PERMISSIONS, SETTINGS
}

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* resultado visível na tela de Permissões */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ExecutionContext.registerActivity(this)
        // Notificações das missões (Android 13+ pede na hora).
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val app = application as BbsAiApp
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(
                    appContext = app.applicationContext,
                    chatRepository = app.chatRepository,
                    taskRepository = app.taskRepository,
                    missionRepository = app.missionRepository,
                    judicialRepository = app.judicialRepository,
                    learningRepository = app.learningRepository,
                    memoryProvider = app.memoryProvider,
                    settingsRepository = app.settingsRepository,
                    apiClient = app.apiClient,
                    agentEngine = app.agentEngine,
                    voiceManager = app.voiceManager,
                    accessibilityEnabled = { app.isAccessibilityEnabled() }
                ) as T
            }
        }
        setContent {
            BbsAiTheme {
                val viewModel: ChatViewModel = viewModel(factory = factory)
                var screen by remember { mutableStateOf(Screen.CHAT) }
                BackHandler(enabled = screen != Screen.CHAT) {
                    screen = Screen.CHAT
                }
                val conversations by viewModel.conversations.collectAsState()
                val settings by viewModel.settings.collectAsState()

                Scaffold(
                    modifier = Modifier.imePadding(),
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = screen == Screen.CHAT,
                                onClick = { screen = Screen.CHAT },
                                icon = {
                                    Icon(Icons.Default.Chat, contentDescription = "Chat")
                                },
                                label = { Text("Chat", maxLines = 1, softWrap = false) }
                            )
                            NavigationBarItem(
                                selected = screen == Screen.MISSIONS,
                                onClick = { screen = Screen.MISSIONS },
                                icon = {
                                    Icon(
                                        Icons.Default.RocketLaunch,
                                        contentDescription = "Missões"
                                    )
                                },
                                label = { Text("Missões", maxLines = 1, softWrap = false) }
                            )
                            NavigationBarItem(
                                selected = screen == Screen.AGENTS,
                                onClick = { screen = Screen.AGENTS },
                                icon = {
                                    Icon(Icons.Default.Groups, contentDescription = "Agentes")
                                },
                                label = { Text("Agentes", maxLines = 1, softWrap = false) }
                            )
                            NavigationBarItem(
                                selected = screen == Screen.JUDICIAL,
                                onClick = { screen = Screen.JUDICIAL },
                                icon = {
                                    Icon(Icons.Default.Gavel, contentDescription = "Judicial")
                                },
                                label = { Text("Judicial", maxLines = 1, softWrap = false) }
                            )
                            NavigationBarItem(
                                selected = screen == Screen.FILES,
                                onClick = { screen = Screen.FILES },
                                icon = {
                                    Icon(Icons.Default.Folder, contentDescription = "Arquivos")
                                },
                                label = { Text("Arquivos", maxLines = 1, softWrap = false) }
                            )
                        }
                    },
                    topBar = {
                        TopAppBar(
                            title = { Text("BBS IA", maxLines = 1, softWrap = false) },
                            actions = {
                                IconButton(onClick = {
                                    viewModel.newChat()
                                    screen = Screen.CHAT
                                }) {
                                    Icon(Icons.Default.Add, contentDescription = "Nova conversa")
                                }
                                IconButton(onClick = { screen = Screen.CONVERSATIONS }) {
                                    Icon(Icons.Default.Forum, contentDescription = "Conversas")
                                }
                                IconButton(onClick = { screen = Screen.TASKS }) {
                                    Icon(Icons.Default.Checklist, contentDescription = "Tarefas")
                                }
                                IconButton(onClick = { screen = Screen.MISSIONS }) {
                                    Icon(
                                        Icons.Default.RocketLaunch,
                                        contentDescription = "Missões em segundo plano"
                                    )
                                }
                                IconButton(onClick = { screen = Screen.RIDE }) {
                                    Icon(
                                        Icons.Default.DirectionsCar,
                                        contentDescription = "Analisar corrida"
                                    )
                                }
                                IconButton(onClick = { screen = Screen.PERMISSIONS }) {
                                    Icon(
                                        Icons.Default.AdminPanelSettings,
                                        contentDescription = "Permissões"
                                    )
                                }
                                IconButton(onClick = { screen = Screen.SETTINGS }) {
                                    Icon(Icons.Default.Settings, contentDescription = "Configurações")
                                }
                            }
                        )
                    }
                ) { padding ->
                    Surface(modifier = Modifier.padding(padding)) {
                        when (screen) {
                            Screen.CHAT -> ChatScreen(viewModel)
                            Screen.CONVERSATIONS -> ConversationsScreen(
                                conversations = conversations,
                                onSelect = { id ->
                                    viewModel.selectConversation(id)
                                    screen = Screen.CHAT
                                },
                                onDelete = { viewModel.deleteConversation(it) },
                                onNewChat = {
                                    viewModel.newChat()
                                    screen = Screen.CHAT
                                }
                            )
                            Screen.TASKS -> TasksScreen(viewModel)
                            Screen.MISSIONS -> MissionsScreen(viewModel)
                            Screen.AGENTS -> AgentsScreen()
                            Screen.JUDICIAL -> JudicialScreen(viewModel)
                            Screen.FILES -> FilesScreen(viewModel)
                            Screen.RIDE -> RideScreen()
                            Screen.PERMISSIONS -> PermissionsScreen(
                                onOpenSettings = { screen = Screen.SETTINGS }
                            )
                            Screen.SETTINGS -> SettingsScreen(
                                settings = settings,
                                onSave = { viewModel.saveSettings(it) },
                                onTest = { viewModel.testConnection(it) }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ExecutionContext.registerActivity(this)
    }

    override fun onDestroy() {
        ExecutionContext.unregisterActivity(this)
        super.onDestroy()
    }
}

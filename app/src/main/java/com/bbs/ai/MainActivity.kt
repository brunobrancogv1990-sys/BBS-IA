package com.bbs.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.bbs.ai.ui.screens.ChatScreen
import com.bbs.ai.ui.screens.ConversationsScreen
import com.bbs.ai.ui.screens.PermissionsScreen
import com.bbs.ai.ui.screens.SettingsScreen
import com.bbs.ai.ui.screens.TasksScreen
import com.bbs.ai.ui.theme.BbsAiTheme

private enum class Screen { CHAT, CONVERSATIONS, TASKS, PERMISSIONS, SETTINGS }

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BbsAiApp
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(
                    chatRepository = app.chatRepository,
                    taskRepository = app.taskRepository,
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
                val conversations by viewModel.conversations.collectAsState()
                val settings by viewModel.settings.collectAsState()

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("BBS IA") },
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
}

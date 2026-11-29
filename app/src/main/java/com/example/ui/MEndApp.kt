package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.MEndContainer
import com.example.core.model.GlassThemeMode
import com.example.designsystem.AmbientGlassBackdrop
import com.example.designsystem.SplashSmokeOverlay
import com.example.designsystem.StatusChip
import com.example.ui.navigation.MEndDestination
import com.example.ui.screens.AiChatScreen
import com.example.ui.screens.AiProvidersScreen
import com.example.ui.screens.DeveloperProfileScreen
import com.example.ui.screens.FileWorkspaceScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.McpConnectionsScreen
import com.example.ui.screens.SecurityLabScreen
import com.example.ui.screens.SessionsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SkillsHubScreen
import com.example.ui.screens.UserGuideScreen
import com.example.ui.screens.VoiceAssistantScreen
import com.example.ui.state.ChatViewModel
import com.example.ui.state.IntegrationsViewModel
import com.example.ui.state.WorkspaceSecurityViewModel
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import com.example.ui.theme.MEndTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MEndApp(container: MEndContainer) {
    val chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.Factory(container))
    val wsSecViewModel: WorkspaceSecurityViewModel = viewModel(factory = WorkspaceSecurityViewModel.Factory(container))
    val intViewModel: IntegrationsViewModel = viewModel(factory = IntegrationsViewModel.Factory(container))

    val preferences by intViewModel.preferences.collectAsStateWithLifecycle()
    val splashState by intViewModel.splashState.collectAsStateWithLifecycle()

    val isDarkTheme = preferences.themeMode == GlassThemeMode.DARK

    MEndTheme(darkTheme = isDarkTheme) {
        val tokens = LocalGlassTokens.current
        val context = LocalContext.current
        val navController = rememberNavController()
        val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
        val scope = rememberCoroutineScope()

        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: MEndDestination.HOME.route
        val currentDest = MEndDestination.entries.firstOrNull { it.route == currentRoute } ?: MEndDestination.HOME

        val chatUi by chatViewModel.uiState.collectAsStateWithLifecycle()
        val messages by chatViewModel.messages.collectAsStateWithLifecycle()
        val sessions by chatViewModel.sessions.collectAsStateWithLifecycle()
        val providers by intViewModel.providers.collectAsStateWithLifecycle()
        val skills by intViewModel.skills.collectAsStateWithLifecycle()
        val skillLogs by intViewModel.skillLogs.collectAsStateWithLifecycle()
        val skillsUi by intViewModel.skillsUi.collectAsStateWithLifecycle()
        val providersUi by intViewModel.providersUi.collectAsStateWithLifecycle()
        val mcpServers by intViewModel.mcpServers.collectAsStateWithLifecycle()
        val mcpHistory by intViewModel.mcpHistory.collectAsStateWithLifecycle()
        val mcpUi by intViewModel.mcpUi.collectAsStateWithLifecycle()

        val workspaceUi by wsSecViewModel.workspaceState.collectAsStateWithLifecycle()
        val securityUi by wsSecViewModel.securityState.collectAsStateWithLifecycle()
        val savedReports by wsSecViewModel.savedReports.collectAsStateWithLifecycle()

        val isListening by intViewModel.isListening.collectAsStateWithLifecycle()
        val isSpeaking by intViewModel.isSpeaking.collectAsStateWithLifecycle()
        val partialTranscript by intViewModel.partialTranscript.collectAsStateWithLifecycle()
        val rmsDb by intViewModel.rmsDb.collectAsStateWithLifecycle()
        val voiceError by intViewModel.voiceError.collectAsStateWithLifecycle()
        val voiceActionMessage by intViewModel.voiceActionMessage.collectAsStateWithLifecycle()
        val installedApps by intViewModel.installedApps.collectAsStateWithLifecycle()
        val voiceHistory by intViewModel.voiceHistory.collectAsStateWithLifecycle()

        fun navigateTo(dest: MEndDestination) {
            navController.navigate(dest.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            AmbientGlassBackdrop {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = tokens.glassElevated,
                            drawerContentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 16.dp, horizontal = 12.dp)
                            ) {
                                Text(
                                    text = "M-END",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = tokens.accentCyan,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )
                                Text(
                                    text = "Hackerwibes AI Workstation",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )
                                Spacer(Modifier.height(12.dp))
                                HorizontalDivider(color = tokens.glassBorder)
                                Spacer(Modifier.height(8.dp))

                                MEndDestination.entries.forEach { dest ->
                                    val selected = dest == currentDest
                                    NavigationDrawerItem(
                                        selected = selected,
                                        onClick = {
                                            scope.launch { drawerState.close() }
                                            navigateTo(dest)
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.title
                                            )
                                        },
                                        label = { Text(dest.title) },
                                        colors = NavigationDrawerItemDefaults.colors(
                                            selectedContainerColor = tokens.accentCyan.copy(alpha = 0.16f),
                                            selectedIconColor = tokens.accentCyan,
                                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                            unselectedContainerColor = Color.Transparent
                                        ),
                                        modifier = Modifier.testTag("drawer_item_${dest.route}")
                                    )
                                }
                            }
                        }
                    }
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isWideScreen = maxWidth >= 700.dp

                        Row(modifier = Modifier.fillMaxSize()) {
                            if (isWideScreen) {
                                NavigationRail(
                                    containerColor = tokens.glassSurface
                                ) {
                                    Spacer(Modifier.height(12.dp))
                                    MEndDestination.entries.filter { it.isPrimaryBar }.forEach { dest ->
                                        val selected = dest == currentDest
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { navigateTo(dest) },
                                            icon = {
                                                Icon(
                                                    if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.title
                                                )
                                            },
                                            label = { Text(dest.shortLabel) }
                                        )
                                    }
                                }
                            }

                            Scaffold(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                                topBar = {
                                    TopAppBar(
                                        colors = TopAppBarDefaults.topAppBarColors(
                                            containerColor = tokens.glassSurface.copy(alpha = 0.78f),
                                            titleContentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        navigationIcon = {
                                            IconButton(
                                                onClick = { scope.launch { drawerState.open() } },
                                                modifier = Modifier.testTag("top_menu_button")
                                            ) {
                                                Icon(Icons.Outlined.Menu, contentDescription = "Open navigation menu")
                                            }
                                        },
                                        title = {
                                            Column {
                                                Text(
                                                    text = currentDest.title,
                                                    style = MaterialTheme.typography.titleLarge
                                                )
                                            }
                                        },
                                        actions = {
                                            val online = splashState.networkStatus.hasTransport
                                            StatusChip(
                                                label = if (online) splashState.networkStatus.transportLabel else "Offline",
                                                color = if (online) MEndColors.EmeraldOk else MEndColors.AmberWarn,
                                                icon = if (online) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                                modifier = Modifier.padding(end = 12.dp)
                                            )
                                        }
                                    )
                                },
                                bottomBar = {
                                    if (!isWideScreen) {
                                        NavigationBar(
                                            containerColor = tokens.glassSurface.copy(alpha = 0.92f),
                                            modifier = Modifier.navigationBarsPadding()
                                        ) {
                                            MEndDestination.entries.filter { it.isPrimaryBar }.forEach { dest ->
                                                val selected = dest == currentDest
                                                NavigationBarItem(
                                                    selected = selected,
                                                    onClick = { navigateTo(dest) },
                                                    icon = {
                                                        Icon(
                                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                            contentDescription = dest.title
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            text = dest.shortLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1
                                                        )
                                                    },
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = tokens.accentCyan,
                                                        selectedTextColor = tokens.accentCyan,
                                                        indicatorColor = tokens.accentCyan.copy(alpha = 0.16f)
                                                    ),
                                                    modifier = Modifier.testTag("bottom_nav_${dest.route}")
                                                )
                                            }
                                        }
                                    }
                                }
                            ) { innerPadding ->
                                NavHost(
                                    navController = navController,
                                    startDestination = MEndDestination.HOME.route,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(innerPadding)
                                ) {
                                    composable(MEndDestination.HOME.route) {
                                        HomeScreen(
                                            currentSession = chatUi.currentSession,
                                            networkStatus = splashState.networkStatus,
                                            providers = providers,
                                            skills = skills,
                                            mcpServers = mcpServers,
                                            projectCount = workspaceUi.projects.size,
                                            reportCount = savedReports.size,
                                            onNavigate = ::navigateTo,
                                            onQuickPrompt = { prompt ->
                                                navigateTo(MEndDestination.AI_CHAT)
                                                chatViewModel.sendPrompt(prompt)
                                            }
                                        )
                                    }

                                    composable(MEndDestination.AI_CHAT.route) {
                                        AiChatScreen(
                                            uiState = chatUi,
                                            messages = messages,
                                            providers = providers,
                                            skills = skills,
                                            isVoiceListening = isListening,
                                            partialTranscript = partialTranscript,
                                            onSendPrompt = chatViewModel::sendPrompt,
                                            onStopGeneration = chatViewModel::stopGeneration,
                                            onRegenerate = chatViewModel::regenerateLastResponse,
                                            onEditPrompt = chatViewModel::editAndResendPrompt,
                                            onNewConversation = chatViewModel::createNewSession,
                                            onSelectModel = chatViewModel::selectProviderAndModel,
                                            onSelectSkill = chatViewModel::requestSkillSwitch,
                                            onConfirmSkillSwitch = chatViewModel::confirmSkillSwitchWithRestart,
                                            onDismissSkillSwitch = chatViewModel::dismissSkillSwitchWarning,
                                            onApproveTool = chatViewModel::approvePendingTool,
                                            onDenyTool = chatViewModel::denyPendingTool,
                                            onAttachFile = { uri, isImg -> chatViewModel.attachFileFromUri(context, uri, isImg) },
                                            onRemoveAttachment = chatViewModel::removeAttachment,
                                            onUpdateSearch = chatViewModel::updateSearchQuery,
                                            onExportMarkdown = chatViewModel::exportCurrentSessionMarkdown,
                                            onSpeakText = intViewModel::speakText,
                                            onStartVoiceInput = { onTranscript ->
                                                intViewModel.startVoiceListening { _, transcript ->
                                                    onTranscript(transcript)
                                                }
                                            },
                                            onStopVoiceInput = intViewModel::stopVoiceListening,
                                            onClearBanners = chatViewModel::clearBanners
                                        )
                                    }

                                    composable(MEndDestination.SKILLS_HUB.route) {
                                        SkillsHubScreen(
                                            uiState = skillsUi,
                                            installedSkills = skills,
                                            logs = skillLogs,
                                            onSearchGitHub = intViewModel::searchGitHubSkills,
                                            onImportGitHub = intViewModel::importSkillFromGitHub,
                                            onToggleEnabled = intViewModel::toggleSkillEnabled,
                                            onUpdatePermissions = intViewModel::updateSkillPermissions,
                                            onUpdateSkill = intViewModel::updateSkillFromGitHub,
                                            onUninstallSkill = intViewModel::uninstallSkill
                                        )
                                    }

                                    composable(MEndDestination.FILE_WORKSPACE.route) {
                                        FileWorkspaceScreen(
                                            uiState = workspaceUi,
                                            onSwitchProject = wsSecViewModel::switchProject,
                                            onBindSafFolder = wsSecViewModel::bindSafFolder,
                                            onClearSafBinding = wsSecViewModel::clearSafBinding,
                                            onNavigateInto = wsSecViewModel::navigateInto,
                                            onNavigateUp = wsSecViewModel::navigateUp,
                                            onCreateFolder = wsSecViewModel::createFolder,
                                            onCreateFile = wsSecViewModel::createFile,
                                            onRenameNode = wsSecViewModel::renameNode,
                                            onDeleteNode = wsSecViewModel::deleteNode,
                                            onUpdateEditor = wsSecViewModel::updateEditorContent,
                                            onSaveEditor = wsSecViewModel::saveCurrentFile,
                                            onSearch = wsSecViewModel::searchWorkspace,
                                            onRunDiagnostics = wsSecViewModel::runDiagnostics,
                                            onRunAiCommand = wsSecViewModel::runAiWorkspaceCommand,
                                            onExportZip = wsSecViewModel::exportCurrentProjectZip
                                        )
                                    }

                                    composable(MEndDestination.SECURITY_LAB.route) {
                                        SecurityLabScreen(
                                            uiState = securityUi,
                                            savedReports = savedReports,
                                            onSetAuthorization = wsSecViewModel::setAuthorizationConfirmed,
                                            onAnalyzeApkUri = { uri -> wsSecViewModel.analyzeSelectedApk(context, uri) },
                                            onAnalyzeSelfApk = { wsSecViewModel.analyzeSelfAppApk(context) },
                                            onSelectReport = wsSecViewModel::selectSavedReport,
                                            onDeleteReport = wsSecViewModel::deleteSavedReport,
                                            onExplainWithAi = wsSecViewModel::explainReportWithAi,
                                            buildReportMarkdown = wsSecViewModel::buildReportMarkdown
                                        )
                                    }

                                    composable(MEndDestination.VOICE_ASSISTANT.route) {
                                        VoiceAssistantScreen(
                                            isListening = isListening,
                                            isSpeaking = isSpeaking,
                                            partialTranscript = partialTranscript,
                                            rmsDb = rmsDb,
                                            voiceError = voiceError,
                                            actionMessage = voiceActionMessage,
                                            installedApps = installedApps,
                                            history = voiceHistory,
                                            onStartListening = {
                                                intViewModel.startVoiceListening { parsed, transcript ->
                                                    intViewModel.executeVoiceIntent(
                                                        transcript = transcript,
                                                        parsed = parsed,
                                                        onNavigateToChatWithPrompt = { p ->
                                                            navigateTo(MEndDestination.AI_CHAT)
                                                            chatViewModel.sendPrompt(p)
                                                        },
                                                        onOpenWorkspace = { navigateTo(MEndDestination.FILE_WORKSPACE) },
                                                        onSwitchSkill = chatViewModel::requestSkillSwitch
                                                    )
                                                }
                                            },
                                            onStopListening = intViewModel::stopVoiceListening,
                                            onRunTextCommand = { cmd ->
                                                val parsed = container.voiceController.parseVoiceCommand(cmd)
                                                intViewModel.executeVoiceIntent(
                                                    transcript = cmd,
                                                    parsed = parsed,
                                                    onNavigateToChatWithPrompt = { p ->
                                                        navigateTo(MEndDestination.AI_CHAT)
                                                        chatViewModel.sendPrompt(p)
                                                    },
                                                    onOpenWorkspace = { navigateTo(MEndDestination.FILE_WORKSPACE) },
                                                    onSwitchSkill = chatViewModel::requestSkillSwitch
                                                )
                                            },
                                            onLaunchApp = intViewModel::launchAppDirectly,
                                            onSearchYouTube = intViewModel::searchYouTubeDirectly,
                                            onSpeakSample = intViewModel::speakText,
                                            onStopSpeaking = intViewModel::stopSpeaking,
                                            onClearHistory = intViewModel::clearVoiceHistory
                                        )
                                    }

                                    composable(MEndDestination.AI_PROVIDERS.route) {
                                        AiProvidersScreen(
                                            uiState = providersUi,
                                            providers = providers,
                                            getMaskedKey = intViewModel::getMaskedKey,
                                            onSaveProvider = intViewModel::saveProvider,
                                            onTestConnection = intViewModel::testProviderConnection,
                                            onFetchModels = intViewModel::fetchModels,
                                            onSelectModel = { pId, mId, setDef ->
                                                intViewModel.selectProviderModel(pId, mId, setDef)
                                                if (setDef) {
                                                    chatViewModel.selectProviderAndModel(pId, mId)
                                                }
                                            },
                                            onDeleteProvider = { pId ->
                                                intViewModel.deleteProvider(pId)
                                                chatViewModel.onProviderDeleted(pId)
                                            }
                                        )
                                    }

                                    composable(MEndDestination.MCP_CONNECTIONS.route) {
                                        McpConnectionsScreen(
                                            uiState = mcpUi,
                                            servers = mcpServers,
                                            history = mcpHistory,
                                            onSaveServer = intViewModel::saveMcpServer,
                                            onConnect = intViewModel::connectMcpServer,
                                            onDisconnect = intViewModel::disconnectMcpServer,
                                            onToggleTool = intViewModel::toggleMcpTool,
                                            onCallTool = intViewModel::callMcpTool,
                                            onRemoveServer = intViewModel::removeMcpServer
                                        )
                                    }

                                    composable(MEndDestination.SESSIONS.route) {
                                        SessionsScreen(
                                            sessions = sessions,
                                            activeSessionId = chatUi.currentSession?.id,
                                            onSelectSession = { sid ->
                                                chatViewModel.selectSessionById(sid)
                                                navigateTo(MEndDestination.AI_CHAT)
                                            },
                                            onCreateSession = {
                                                chatViewModel.createNewSession()
                                                navigateTo(MEndDestination.AI_CHAT)
                                            },
                                            onRenameSession = chatViewModel::renameSession,
                                            onDeleteSession = chatViewModel::deleteSession,
                                            onExportSanitizedJson = intViewModel::exportSanitizedBackupJson
                                        )
                                    }

                                    composable(MEndDestination.USER_GUIDE.route) {
                                        UserGuideScreen()
                                    }

                                    composable(MEndDestination.SETTINGS.route) {
                                        SettingsScreen(
                                            preferences = preferences,
                                            providers = providers,
                                            skills = skills,
                                            storedKeyCount = intViewModel.storedKeyCount(),
                                            hardwareKeystoreReady = intViewModel.isHardwareKeystoreAvailable(),
                                            activeSessionId = chatUi.currentSession?.id,
                                            onSetThemeMode = intViewModel::setThemeMode,
                                            onSetAnimationsEnabled = intViewModel::setAnimationsEnabled,
                                            onSetDefaultModel = { pId, mId ->
                                                intViewModel.selectProviderModel(pId, mId, true)
                                                chatViewModel.selectProviderAndModel(pId, mId)
                                            },
                                            onSetDefaultSkill = intViewModel::setDefaultSkill,
                                            onSetVoiceSettings = intViewModel::setVoiceSettings,
                                            onSetSecurityAndNetwork = intViewModel::setSecurityAndNetworkSettings,
                                            onClearSafWorkspace = wsSecViewModel::clearSafBinding,
                                            onClearCache = intViewModel::clearAppCache,
                                            onClearCredentials = intViewModel::clearAllStoredCredentials,
                                            onExportSanitizedBackup = intViewModel::exportSanitizedBackupJson
                                        )
                                    }

                                    composable(MEndDestination.DEVELOPER_PROFILE.route) {
                                        DeveloperProfileScreen()
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (splashState.isVisible) {
                SplashSmokeOverlay(
                    networkStatus = splashState.networkStatus,
                    isDissolving = splashState.isDissolving,
                    animationsEnabled = preferences.animationsEnabled,
                    onContinueOffline = intViewModel::triggerSplashDissolve,
                    onDissolveComplete = intViewModel::completeSplashDismissal
                )
            }
        }
    }
}

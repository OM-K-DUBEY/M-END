package com.example.core

import android.content.Context
import com.example.aiengine.AiExecutionEngine
import com.example.aiengine.ToolExecutionEngine
import com.example.aiprovider.ProviderRepository
import com.example.core.network.ConnectivityObserver
import com.example.core.security.CryptoVault
import com.example.data.PreferencesRepository
import com.example.data.SessionRepository
import com.example.data.db.MEndDatabase
import com.example.github.GitHubApiClient
import com.example.mcp.McpClientManager
import com.example.securitylab.ApkAnalyzer
import com.example.skills.SkillRepository
import com.example.voice.VoiceController
import com.example.workspace.WorkspaceManager

class MEndContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: MEndDatabase by lazy { MEndDatabase.getInstance(appContext) }
    val cryptoVault: CryptoVault by lazy { CryptoVault(appContext) }
    val connectivityObserver: ConnectivityObserver by lazy { ConnectivityObserver(appContext) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(appContext) }
    val sessionRepository: SessionRepository by lazy { SessionRepository(database.sessionDao()) }
    val providerRepository: ProviderRepository by lazy {
        ProviderRepository(database.providerDao(), cryptoVault, context = appContext)
    }
    val gitHubApiClient: GitHubApiClient by lazy { GitHubApiClient() }
    val skillRepository: SkillRepository by lazy {
        SkillRepository(database.skillDao(), gitHubApiClient)
    }
    val workspaceManager: WorkspaceManager by lazy { WorkspaceManager(appContext) }
    val apkAnalyzer: ApkAnalyzer by lazy { ApkAnalyzer(appContext) }
    val mcpClientManager: McpClientManager by lazy {
        McpClientManager(database.mcpDao(), cryptoVault)
    }
    val voiceController: VoiceController by lazy {
        VoiceController(appContext, database.voiceHistoryDao())
    }
    val aiExecutionEngine: AiExecutionEngine by lazy {
        AiExecutionEngine(appContext, providerRepository)
    }
    val toolExecutionEngine: ToolExecutionEngine by lazy {
        ToolExecutionEngine(workspaceManager, skillRepository, mcpClientManager, voiceController)
    }

    suspend fun initializeDefaults() {
        workspaceManager.ensureDefaultProject()
        providerRepository.ensureBuiltInProvider()
        skillRepository.ensureBuiltInSkills()
    }
}

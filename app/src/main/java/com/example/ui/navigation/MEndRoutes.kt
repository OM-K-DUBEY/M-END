package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

enum class MEndDestination(
    val route: String,
    val title: String,
    val shortLabel: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val isPrimaryBar: Boolean = false
) {
    HOME("home", "Home", "Home", Icons.Filled.Home, Icons.Outlined.Home, isPrimaryBar = true),
    AI_CHAT("ai_chat", "AI Chat", "Chat", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, isPrimaryBar = true),
    SKILLS_HUB("skills_hub", "Skills Hub", "Skills", Icons.Filled.Extension, Icons.Outlined.Extension, isPrimaryBar = false),
    FILE_WORKSPACE("file_workspace", "File Workspace", "Files", Icons.Filled.FolderOpen, Icons.Outlined.FolderOpen, isPrimaryBar = true),
    SECURITY_LAB("security_lab", "Security Lab", "Security", Icons.Filled.Security, Icons.Outlined.Security, isPrimaryBar = true),
    VOICE_ASSISTANT("voice_assistant", "Voice Assistant", "Voice", Icons.Filled.Mic, Icons.Outlined.Mic, isPrimaryBar = true),
    AI_PROVIDERS("ai_providers", "AI Providers", "Providers", Icons.Filled.Code, Icons.Outlined.Code, isPrimaryBar = false),
    MCP_CONNECTIONS("mcp_connections", "MCP Connections", "MCP", Icons.Filled.Hub, Icons.Outlined.Hub, isPrimaryBar = false),
    SESSIONS("sessions", "Sessions", "Sessions", Icons.Filled.History, Icons.Outlined.History, isPrimaryBar = false),
    USER_GUIDE("user_guide", "User Guide", "Guide", Icons.Filled.MenuBook, Icons.Outlined.MenuBook, isPrimaryBar = false),
    SETTINGS("settings", "Settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, isPrimaryBar = false),
    DEVELOPER_PROFILE("developer_profile", "Developer Profile", "Hackerwibes", Icons.Filled.Person, Icons.Outlined.Person, isPrimaryBar = false)
}

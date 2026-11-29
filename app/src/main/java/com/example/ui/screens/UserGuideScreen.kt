package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.designsystem.GlassCard
import com.example.designsystem.MarkdownText
import com.example.designsystem.StatePlaceholderCard
import com.example.ui.theme.LocalGlassTokens

private data class GuideChapter(
    val number: Int,
    val title: String,
    val bodyMarkdown: String
)

private val USER_GUIDE_CHAPTERS = listOf(
    GuideChapter(
        1,
        "Getting Started",
        "M-END launches with a network & service probe. If your device is offline, tap **Continue Offline** to use File Workspace, Security Lab, and saved sessions immediately. Built-in Gemini models work out of the box via Firebase App Check without needing an API key."
    ),
    GuideChapter(
        2,
        "AI Chat Tutorial",
        "- Tap the **Model Selector** at the top of AI Chat to switch between built-in Gemini models (`gemini-3.8-flash`, `gemini-3.5-flash-lite`, `gemini-4-argon`) or custom providers.\n- Attach images via the Android Photo Picker or code/text files via document picker.\n- Use **Stop** during streaming, **Regenerate** on the last answer, or **Edit** on any previous user prompt."
    ),
    GuideChapter(
        3,
        "Adding AI Providers",
        "Open **AI Providers** and tap **Add**. Enter a Provider Name, select an API Format (`OpenAI-Compatible`, `Anthropic Messages`, or `Gemini REST`), enter the Base URL, and paste your API key. Keys are encrypted via Android Keystore (`AES/GCM/NoPadding`). External API calls may incur provider billing charges."
    ),
    GuideChapter(
        4,
        "Fetching & Selecting Models",
        "On any custom provider card, tap **Test** or **Models** to query the discovery endpoint (such as `/models`). Discovered models appear as selectable chips; tap any model chip to set it as active and default."
    ),
    GuideChapter(
        5,
        "Installing GitHub Skills",
        "Open **Skills Hub -> Discover GitHub** to search GitHub or paste a repository URL (`https://github.com/owner/repo`). M-END inspects the repository root for `mend-skill.json`, `skill.json`, or `SKILL.md` with YAML frontmatter. Repositories without a valid skill manifest are safely rejected."
    ),
    GuideChapter(
        6,
        "Managing Skill Permissions",
        "Third-party skill instructions are treated as untrusted input. Newly imported skills start with zero elevated permissions. Tap **Permissions** on any skill card to review and grant `Workspace Read`, `Workspace Write`, `External Network`, `Android App Intents`, or `Security Lab Access`."
    ),
    GuideChapter(
        7,
        "File & Folder Management",
        "M-END uses an internal sandbox project (`DefaultProject`) and supports binding any external folder through Android's **Storage Access Framework (SAF)** with persistent permissions. Android blocks direct access to `/data/data` and other apps' private storage."
    ),
    GuideChapter(
        8,
        "Creating Projects Using AI",
        "Switch to **File Workspace -> AI & Diagnostics** or ask AI Chat directly:\n- `Create a folder named MyProject.`\n- `Inside MyProject, create app.py, requirements.txt, and README.md.`\n- `Read all source files and identify errors.`\nYou can export any project as a `.zip` archive."
    ),
    GuideChapter(
        9,
        "Security Lab Tutorial",
        "Security Lab performs static APK analysis (binary AXML `AndroidManifest.xml`, permissions, exported IPC components, DEX headers, X.509 signing certs, and insecure patterns). Confirm the authorization checkbox before selecting an `.apk` file or auditing M-END's own APK. Only inspect apps you own or are authorized to test."
    ),
    GuideChapter(
        10,
        "Voice Assistant Setup",
        "Open **Voice Assistant** and tap the microphone orb. Grant `RECORD_AUDIO` when prompted. Configure recognition language, speech rate, and pitch in **Settings**. Example commands: `Open YouTube`, `Create a folder named Projects`, `Switch to the coding skill`, `Ask AI to write a Python script`."
    ),
    GuideChapter(
        11,
        "Android Application Launching",
        "M-END resolves launchable apps via Android `PackageManager` using standard `MAIN/LAUNCHER` `<queries>` intent filters. Say or type `Open <AppName>`, or use the Installed App Launcher list. For YouTube (`Search Honey Singh songs on YouTube`), M-END opens the YouTube app or browser search URL."
    ),
    GuideChapter(
        12,
        "Adding MCP Servers",
        "Open **MCP Connections** and tap **Add**. Provide a name, Streamable HTTP or SSE endpoint URL, and optional encrypted auth token. Tap **Connect** to run the JSON-RPC `initialize` handshake and discover tools, resources, and prompts. Sensitive MCP tools require confirmation before execution."
    ),
    GuideChapter(
        13,
        "Managing Sessions",
        "All conversations, model selections, active skills, and workspace references auto-save to Room Database and recover automatically if the app closes. Use **Sessions** to search, continue, rename, delete, or export sanitized JSON backups (without API keys)."
    ),
    GuideChapter(
        14,
        "Troubleshooting",
        "- **Network/AI Error**: Check connectivity or provider endpoint URL & API key.\n- **GitHub Import Rejected**: Ensure the repo root contains `mend-skill.json`, `skill.json`, or `SKILL.md`.\n- **MCP Error**: Verify the endpoint speaks JSON-RPC 2.0 over HTTP/SSE and check required schema arguments."
    ),
    GuideChapter(
        15,
        "API Key Security",
        "Custom AI provider API keys and MCP auth tokens are encrypted using `AndroidKeyStore` AES-256-GCM before being persisted. Keys are never written to session exports, project ZIPs, or error logs. You can wipe all stored credentials anytime in **Settings**."
    ),
    GuideChapter(
        16,
        "Android Permission Explanations",
        "- **INTERNET & ACCESS_NETWORK_STATE**: Used for AI inference, GitHub skill discovery, and MCP servers.\n- **RECORD_AUDIO**: Requested only when you tap Voice Input.\n- **SAF Document Tree / OpenDocument**: Zero-permission system file pickers replacing broad storage permissions.\n- **Photo Picker**: Zero-permission image selection for multimodal chat."
    )
)

@Composable
fun UserGuideScreen() {
    val tokens = LocalGlassTokens.current
    var query by remember { mutableStateOf("") }

    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isBlank()) USER_GUIDE_CHAPTERS
        else USER_GUIDE_CHAPTERS.filter {
            it.title.lowercase().contains(q) || it.bodyMarkdown.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("user_guide_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(highlighted = true) {
                Text("M-END Workstation User Guide", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Searchable reference across all 16 M-END subsystems, workflows, and security practices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    placeholder = { Text("Search documentation (e.g. MCP, SAF, Keystore, APK)...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("guide_search_input")
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                StatePlaceholderCard(
                    title = "No Matching Chapters",
                    message = "Try a different keyword like 'GitHub', 'Voice', 'Provider', or 'Permissions'.",
                    icon = Icons.Outlined.MenuBook
                )
            }
        } else {
            items(filtered, key = { it.number }) { chapter ->
                GlassCard {
                    Text(
                        text = "${chapter.number}. ${chapter.title}",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.accentCyan
                    )
                    Spacer(Modifier.height(6.dp))
                    MarkdownText(markdown = chapter.bodyMarkdown)
                }
            }
        }
    }
}

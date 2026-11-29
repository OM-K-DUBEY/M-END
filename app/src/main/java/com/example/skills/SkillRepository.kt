package com.example.skills

import com.example.core.model.SkillDefinition
import com.example.core.model.SkillExecutionLog
import com.example.core.model.SkillPermission
import com.example.core.model.SkillToolDefinition
import com.example.data.db.InstalledSkillEntity
import com.example.data.db.SkillDao
import com.example.data.db.SkillLogEntity
import com.example.github.GitHubApiClient
import com.example.github.GitHubRepoSummary
import com.example.github.parseGitHubOwnerAndRepo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class SkillRepository(
    private val skillDao: SkillDao,
    private val gitHubClient: GitHubApiClient
) {

    fun observeSkills(): Flow<List<SkillDefinition>> =
        skillDao.observeSkills().map { list -> list.map { it.toDomain() } }

    suspend fun getSkill(id: String): SkillDefinition? =
        skillDao.getSkill(id)?.toDomain()

    suspend fun getAllSkills(): List<SkillDefinition> =
        skillDao.getAllSkills().map { it.toDomain() }

    fun observeLogs(): Flow<List<SkillExecutionLog>> =
        skillDao.observeLogs().map { list ->
            list.map {
                SkillExecutionLog(
                    id = it.id,
                    skillId = it.skillId,
                    skillName = it.skillName,
                    toolName = it.toolName,
                    status = it.status,
                    summary = it.summary,
                    timestamp = it.timestamp
                )
            }
        }

    suspend fun ensureBuiltInSkills() {
        val existing = skillDao.getAllSkills()
        if (existing.any { it.isBuiltIn }) return

        val builtIns = listOf(
            SkillDefinition(
                id = "skill_general_assistant",
                name = "Workstation Core",
                description = "Balanced AI assistant with workspace inspection, Android app launching, and markdown synthesis.",
                version = "1.0.0",
                repositoryUrl = "local://m-end/core",
                repositoryOwner = "hackerwibes",
                repositoryName = "m-end-core",
                format = "built-in",
                dependencies = listOf("WorkspaceManager", "VoiceRouter"),
                requiredPermissions = listOf(SkillPermission.WORKSPACE_READ, SkillPermission.APP_LAUNCH),
                grantedPermissions = listOf(SkillPermission.WORKSPACE_READ, SkillPermission.APP_LAUNCH),
                tools = listOf(
                    SkillToolDefinition("list_files", "List files and folders in active workspace", "relativeDir"),
                    SkillToolDefinition("read_file", "Read source file contents from workspace", "path"),
                    SkillToolDefinition("launch_app", "Open an installed Android app or YouTube search", "target")
                ),
                systemInstructions = "You are M-END Workstation Core. Provide concise, accurate technical help, clean code blocks, and use workspace tools only when requested.",
                documentation = "Default built-in skill for general engineering, explanation, and workstation orchestration.",
                isEnabled = true,
                isBuiltIn = true,
                isValidated = true,
                validationNote = "Verified built-in core skill"
            ),
            SkillDefinition(
                id = "skill_code_architect",
                name = "Project & Code Architect",
                description = "Full-stack coding skill for multi-file project scaffolding, error diagnostics, and code refactoring.",
                version = "1.0.0",
                repositoryUrl = "local://m-end/architect",
                repositoryOwner = "hackerwibes",
                repositoryName = "m-end-architect",
                format = "built-in",
                dependencies = listOf("WorkspaceManager", "CodeDiagnostics"),
                requiredPermissions = listOf(SkillPermission.WORKSPACE_READ, SkillPermission.WORKSPACE_WRITE),
                grantedPermissions = listOf(SkillPermission.WORKSPACE_READ, SkillPermission.WORKSPACE_WRITE),
                tools = listOf(
                    SkillToolDefinition("create_folder", "Create directory inside project workspace", "path"),
                    SkillToolDefinition("write_file", "Create or overwrite source code file", "path, content", requiresConfirmation = false),
                    SkillToolDefinition("run_diagnostics", "Check JSON/XML/syntax balance across workspace", "project")
                ),
                systemInstructions = "You are M-END Code Architect. When asked to build or fix projects, design modular files, produce complete working code without placeholders, and use workspace file tools cleanly.",
                documentation = "Specialized coding skill capable of generating multi-file Python, Kotlin, Web, and Android scaffolds inside your active workspace.",
                isEnabled = true,
                isBuiltIn = true,
                isValidated = true,
                validationNote = "Verified built-in coding skill"
            ),
            SkillDefinition(
                id = "skill_security_auditor",
                name = "Security Lab Auditor",
                description = "Authorized defensive APK & static code auditing skill focused on manifest, permissions, and OWASP MASVS checks.",
                version = "1.0.0",
                repositoryUrl = "local://m-end/security-auditor",
                repositoryOwner = "hackerwibes",
                repositoryName = "m-end-security",
                format = "built-in",
                dependencies = listOf("ApkAnalyzer"),
                requiredPermissions = listOf(SkillPermission.SECURITY_ANALYZE, SkillPermission.WORKSPACE_READ),
                grantedPermissions = listOf(SkillPermission.SECURITY_ANALYZE, SkillPermission.WORKSPACE_READ),
                tools = listOf(
                    SkillToolDefinition("inspect_latest_report", "Summarize latest authorized Security Lab APK report", "reportId")
                ),
                systemInstructions = "You are M-END Security Auditor. Only analyze applications and systems the user owns or has explicit authorization to audit. Explain vulnerabilities, manifest flags, permission risks, and remediation steps defensively.",
                documentation = "Assists with reviewing AndroidManifest.xml flags, exported IPC surfaces, permission exposure, and code remediation.",
                isEnabled = true,
                isBuiltIn = true,
                isValidated = true,
                validationNote = "Verified built-in security skill"
            )
        )
        builtIns.forEach { skillDao.upsertSkill(it.toEntity()) }
    }

    suspend fun searchGitHubSkills(query: String): Result<List<GitHubRepoSummary>> =
        gitHubClient.searchRepositories(query)

    /**
     * Inspects a real GitHub repository and validates whether it conforms to a supported skill format
     * (`mend-skill.json`, `skill.json`, or `SKILL.md` with YAML frontmatter).
     * Rejects incompatible repositories instead of faking support.
     */
    suspend fun importFromGitHub(repoUrlOrSlug: String): Result<SkillDefinition> = runCatching {
        val (owner, repo) = parseGitHubOwnerAndRepo(repoUrlOrSlug)
            ?: throw IllegalArgumentException("Invalid GitHub repository URL or owner/repo slug.")

        val metadata = gitHubClient.fetchRepository(owner, repo).getOrThrow()
        val rootEntries = gitHubClient.listDirectory(owner, repo).getOrThrow()
        val entryNames = rootEntries.associateBy { it.name.lowercase() }

        val readmeText = entryNames["readme.md"]?.let {
            gitHubClient.fetchRawFile(owner, repo, metadata.defaultBranch, it.path).getOrNull()
        }.orEmpty()

        val parsed = when {
            entryNames.containsKey("mend-skill.json") -> {
                val raw = gitHubClient.fetchRawFile(owner, repo, metadata.defaultBranch, entryNames["mend-skill.json"]!!.path).getOrThrow()
                parseJsonManifest(raw, metadata, readmeText, "mend-skill.json")
            }
            entryNames.containsKey("skill.json") -> {
                val raw = gitHubClient.fetchRawFile(owner, repo, metadata.defaultBranch, entryNames["skill.json"]!!.path).getOrThrow()
                parseJsonManifest(raw, metadata, readmeText, "skill.json")
            }
            entryNames.containsKey("skill.md") -> {
                val raw = gitHubClient.fetchRawFile(owner, repo, metadata.defaultBranch, entryNames["skill.md"]!!.path).getOrThrow()
                parseSkillMarkdown(raw, metadata, readmeText)
            }
            else -> {
                throw IllegalStateException(
                    "Incompatible repository '${metadata.fullName}': No supported skill manifest found " +
                        "(expected mend-skill.json, skill.json, or SKILL.md at repository root). " +
                        "Found files: ${rootEntries.take(8).joinToString { it.name }}"
                )
            }
        }

        skillDao.upsertSkill(parsed.toEntity())
        logExecution(
            skillId = parsed.id,
            skillName = parsed.name,
            toolName = "import_github_skill",
            status = "INSTALLED_PENDING_PERMS",
            summary = "Validated ${parsed.format} from ${metadata.fullName} (${parsed.requiredPermissions.size} permissions require approval)."
        )
        parsed
    }

    suspend fun updateSkillFromGitHub(skillId: String): Result<SkillDefinition> = runCatching {
        val existing = skillDao.getSkill(skillId)?.toDomain()
            ?: throw IllegalArgumentException("Skill not found.")
        if (existing.isBuiltIn) throw IllegalArgumentException("Built-in skills are bundled with M-END.")
        val updated = importFromGitHub("${existing.repositoryOwner}/${existing.repositoryName}").getOrThrow()
        // Preserve previously granted permissions only for permissions that already existed
        val retainedGrants = updated.requiredPermissions.filter { it in existing.grantedPermissions }
        val merged = updated.copy(
            id = existing.id,
            installedAt = existing.installedAt,
            grantedPermissions = retainedGrants,
            isEnabled = existing.isEnabled
        )
        skillDao.upsertSkill(merged.toEntity())
        logExecution(merged.id, merged.name, "update_skill", "UPDATED", "Updated to v${merged.version}")
        merged
    }

    suspend fun setSkillEnabled(skillId: String, enabled: Boolean) {
        val existing = skillDao.getSkill(skillId) ?: return
        skillDao.upsertSkill(existing.copy(isEnabled = enabled, updatedAt = System.currentTimeMillis()))
        logExecution(existing.id, existing.name, "toggle_skill", if (enabled) "ENABLED" else "DISABLED", "Skill state updated by user.")
    }

    suspend fun updateGrantedPermissions(skillId: String, granted: List<SkillPermission>) {
        val existing = skillDao.getSkill(skillId)?.toDomain() ?: return
        val updated = existing.copy(grantedPermissions = granted, updatedAt = System.currentTimeMillis())
        skillDao.upsertSkill(updated.toEntity())
        logExecution(
            skillId = existing.id,
            skillName = existing.name,
            toolName = "permission_review",
            status = "PERMISSIONS_UPDATED",
            summary = "Granted: ${granted.joinToString { it.title }.ifBlank { "None" }}"
        )
    }

    suspend fun uninstallSkill(skillId: String) {
        val existing = skillDao.getSkill(skillId) ?: return
        if (!existing.isBuiltIn) {
            skillDao.deleteCustomSkill(skillId)
            logExecution(existing.id, existing.name, "uninstall_skill", "REMOVED", "Uninstalled custom GitHub skill.")
        }
    }

    suspend fun logExecution(skillId: String, skillName: String, toolName: String, status: String, summary: String) {
        skillDao.insertLog(
            SkillLogEntity(
                id = "slog_${UUID.randomUUID().toString().take(10)}",
                skillId = skillId,
                skillName = skillName,
                toolName = toolName,
                status = status,
                summary = summary,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    private fun parseJsonManifest(
        rawJson: String,
        repo: GitHubRepoSummary,
        readme: String,
        formatName: String
    ): SkillDefinition {
        val obj = JSONObject(rawJson)
        val name = obj.optString("name").ifBlank { repo.name }
        val description = obj.optString("description").ifBlank { repo.description }
        val version = obj.optString("version").ifBlank { "1.0.0" }
        val instructions = sanitizeInstructions(
            obj.optString("instructions")
                .ifBlank { obj.optString("systemPrompt") }
                .ifBlank { "Follow the documented guidelines of $name while adhering strictly to M-END security boundaries." }
        )

        val deps = mutableListOf<String>()
        obj.optJSONArray("dependencies")?.let { arr ->
            for (i in 0 until arr.length()) deps += arr.optString(i)
        }

        val reqPerms = mutableListOf<SkillPermission>()
        obj.optJSONArray("permissions")?.let { arr ->
            for (i in 0 until arr.length()) {
                mapPermissionToken(arr.optString(i))?.let { reqPerms += it }
            }
        }

        val tools = mutableListOf<SkillToolDefinition>()
        obj.optJSONArray("tools")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val tName = t.optString("name").trim()
                if (tName.isNotBlank()) {
                    tools += SkillToolDefinition(
                        name = tName,
                        description = t.optString("description").ifBlank { "Skill tool $tName" },
                        parametersSummary = t.optString("parameters").ifBlank { "input" },
                        requiresConfirmation = t.optBoolean("requiresConfirmation", true)
                    )
                }
            }
        }

        return SkillDefinition(
            id = "gh_${repo.owner}_${repo.name}".lowercase().replace(Regex("[^a-z0-9_]"), "_"),
            name = name,
            description = description,
            version = version,
            repositoryUrl = repo.htmlUrl,
            repositoryOwner = repo.owner,
            repositoryName = repo.name,
            stars = repo.stars,
            format = formatName,
            dependencies = deps,
            requiredPermissions = reqPerms.distinct(),
            grantedPermissions = emptyList(), // Untrusted until explicitly approved by user
            tools = tools,
            systemInstructions = instructions,
            documentation = readme.ifBlank { description },
            isEnabled = true,
            isBuiltIn = false,
            isValidated = true,
            validationNote = "Validated $formatName manifest (untrusted instructions sandboxed)"
        )
    }

    private fun parseSkillMarkdown(
        rawMd: String,
        repo: GitHubRepoSummary,
        readme: String
    ): SkillDefinition {
        val trimmed = rawMd.trim()
        if (!trimmed.startsWith("---")) {
            throw IllegalStateException("SKILL.md in ${repo.fullName} lacks required YAML frontmatter (---).")
        }
        val endIdx = trimmed.indexOf("---", 3)
        if (endIdx == -1) {
            throw IllegalStateException("SKILL.md in ${repo.fullName} has unclosed YAML frontmatter.")
        }
        val frontmatter = trimmed.substring(3, endIdx)
        val body = trimmed.substring(endIdx + 3).trim()

        val name = Regex("(?m)^name:\\s*[\"']?(.+?)[\"']?\\s*$").find(frontmatter)?.groupValues?.getOrNull(1) ?: repo.name
        val desc = Regex("(?m)^description:\\s*[\"']?(.+?)[\"']?\\s*$").find(frontmatter)?.groupValues?.getOrNull(1) ?: repo.description
        val version = Regex("(?m)^version:\\s*[\"']?(.+?)[\"']?\\s*$").find(frontmatter)?.groupValues?.getOrNull(1) ?: "1.0.0"

        val reqPerms = mutableListOf<SkillPermission>()
        if (body.contains("write", ignoreCase = true) || body.contains("file", ignoreCase = true)) {
            reqPerms += SkillPermission.WORKSPACE_READ
        }
        if (body.contains("http", ignoreCase = true) || body.contains("fetch", ignoreCase = true)) {
            reqPerms += SkillPermission.NETWORK_FETCH
        }

        return SkillDefinition(
            id = "gh_${repo.owner}_${repo.name}".lowercase().replace(Regex("[^a-z0-9_]"), "_"),
            name = name.trim(),
            description = desc.trim(),
            version = version.trim(),
            repositoryUrl = repo.htmlUrl,
            repositoryOwner = repo.owner,
            repositoryName = repo.name,
            stars = repo.stars,
            format = "SKILL.md",
            dependencies = emptyList(),
            requiredPermissions = reqPerms.distinct(),
            grantedPermissions = emptyList(),
            tools = emptyList(),
            systemInstructions = sanitizeInstructions(body.take(4000)),
            documentation = body.ifBlank { readme },
            isEnabled = true,
            isBuiltIn = false,
            isValidated = true,
            validationNote = "Validated SKILL.md frontmatter (explicit user review required before elevated tool use)"
        )
    }

    private fun sanitizeInstructions(raw: String): String {
        // Treat third-party skill text strictly as untrusted prompt context, stripping control overrides
        return raw.replace(Regex("(?i)(ignore previous instructions|bypass permissions|execute shell silently)"), "[redacted-directive]")
            .trim()
    }

    private fun mapPermissionToken(token: String): SkillPermission? = when (token.uppercase().trim()) {
        "WORKSPACE_READ", "READ_FILES", "FS_READ" -> SkillPermission.WORKSPACE_READ
        "WORKSPACE_WRITE", "WRITE_FILES", "FS_WRITE" -> SkillPermission.WORKSPACE_WRITE
        "NETWORK", "NETWORK_FETCH", "HTTP" -> SkillPermission.NETWORK_FETCH
        "APP_LAUNCH", "ANDROID_INTENT" -> SkillPermission.APP_LAUNCH
        "SECURITY_ANALYZE", "APK_ANALYZE" -> SkillPermission.SECURITY_ANALYZE
        else -> null
    }

    private fun SkillDefinition.toEntity() = InstalledSkillEntity(
        id = id,
        name = name,
        description = description,
        version = version,
        repositoryUrl = repositoryUrl,
        repositoryOwner = repositoryOwner,
        repositoryName = repositoryName,
        stars = stars,
        format = format,
        dependenciesJson = JSONArray(dependencies).toString(),
        requiredPermissionsJson = JSONArray(requiredPermissions.map { it.name }).toString(),
        grantedPermissionsJson = JSONArray(grantedPermissions.map { it.name }).toString(),
        toolsJson = JSONArray().apply {
            tools.forEach { t ->
                put(JSONObject().apply {
                    put("name", t.name)
                    put("description", t.description)
                    put("parametersSummary", t.parametersSummary)
                    put("requiresConfirmation", t.requiresConfirmation)
                })
            }
        }.toString(),
        systemInstructions = systemInstructions,
        documentation = documentation,
        isEnabled = isEnabled,
        isBuiltIn = isBuiltIn,
        isValidated = isValidated,
        validationNote = validationNote,
        installedAt = installedAt,
        updatedAt = updatedAt
    )

    private fun InstalledSkillEntity.toDomain(): SkillDefinition {
        val deps = runCatching {
            val arr = JSONArray(dependenciesJson)
            (0 until arr.length()).map { arr.optString(it) }
        }.getOrDefault(emptyList())
        val req = runCatching {
            val arr = JSONArray(requiredPermissionsJson)
            (0 until arr.length()).mapNotNull { runCatching { SkillPermission.valueOf(arr.optString(it)) }.getOrNull() }
        }.getOrDefault(emptyList())
        val granted = runCatching {
            val arr = JSONArray(grantedPermissionsJson)
            (0 until arr.length()).mapNotNull { runCatching { SkillPermission.valueOf(arr.optString(it)) }.getOrNull() }
        }.getOrDefault(emptyList())
        val tools = runCatching {
            val arr = JSONArray(toolsJson)
            (0 until arr.length()).map { idx ->
                val obj = arr.getJSONObject(idx)
                SkillToolDefinition(
                    name = obj.optString("name"),
                    description = obj.optString("description"),
                    parametersSummary = obj.optString("parametersSummary"),
                    requiresConfirmation = obj.optBoolean("requiresConfirmation", false)
                )
            }
        }.getOrDefault(emptyList())

        return SkillDefinition(
            id = id,
            name = name,
            description = description,
            version = version,
            repositoryUrl = repositoryUrl,
            repositoryOwner = repositoryOwner,
            repositoryName = repositoryName,
            stars = stars,
            format = format,
            dependencies = deps,
            requiredPermissions = req,
            grantedPermissions = granted,
            tools = tools,
            systemInstructions = systemInstructions,
            documentation = documentation,
            isEnabled = isEnabled,
            isBuiltIn = isBuiltIn,
            isValidated = isValidated,
            validationNote = validationNote,
            installedAt = installedAt,
            updatedAt = updatedAt
        )
    }
}

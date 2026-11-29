package com.example.github

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GitHubRepoSummary(
    val fullName: String,
    val owner: String,
    val name: String,
    val description: String,
    val stars: Int,
    val defaultBranch: String,
    val htmlUrl: String,
    val language: String,
    val updatedAt: String
)

data class GitHubFileEntry(
    val name: String,
    val path: String,
    val type: String,
    val downloadUrl: String?
)

class GitHubApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    suspend fun searchRepositories(query: String): Result<List<GitHubRepoSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = query.trim().ifBlank { "mcp skill agent" }
                val url = "https://api.github.com/search/repositories".toHttpUrl().newBuilder()
                    .addQueryParameter("q", trimmed)
                    .addQueryParameter("sort", "stars")
                    .addQueryParameter("order", "desc")
                    .addQueryParameter("per_page", "15")
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "M-END-Android-Workstation")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                        throw IllegalStateException("GitHub API ${resp.code}: ${msg.ifBlank { resp.message }}")
                    }
                    val items = JSONObject(body).optJSONArray("items") ?: JSONArray()
                    (0 until items.length()).map { idx ->
                        parseRepoJson(items.getJSONObject(idx))
                    }
                }
            }
        }

    suspend fun fetchRepository(owner: String, repo: String): Result<GitHubRepoSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$owner/$repo")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "M-END-Android-Workstation")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                        throw IllegalStateException("GitHub API ${resp.code}: ${msg.ifBlank { resp.message }}")
                    }
                    parseRepoJson(JSONObject(body))
                }
            }
        }

    suspend fun listDirectory(owner: String, repo: String, path: String = ""): Result<List<GitHubFileEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanPath = path.trim('/')
                val url = if (cleanPath.isEmpty()) {
                    "https://api.github.com/repos/$owner/$repo/contents"
                } else {
                    "https://api.github.com/repos/$owner/$repo/contents/$cleanPath"
                }
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "M-END-Android-Workstation")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("GitHub contents ${resp.code}: ${resp.message}")
                    }
                    val arr = JSONArray(body)
                    (0 until arr.length()).map { i ->
                        val item = arr.getJSONObject(i)
                        GitHubFileEntry(
                            name = item.optString("name"),
                            path = item.optString("path"),
                            type = item.optString("type"),
                            downloadUrl = item.optString("download_url").ifBlank { null }
                        )
                    }
                }
            }
        }

    suspend fun fetchRawFile(owner: String, repo: String, branch: String, path: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://raw.githubusercontent.com/$owner/$repo/$branch/${path.trimStart('/')}"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "M-END-Android-Workstation")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Raw fetch ${resp.code} for $path")
                    }
                    body
                }
            }
        }

    private fun parseRepoJson(obj: JSONObject): GitHubRepoSummary {
        val fullName = obj.optString("full_name")
        val ownerObj = obj.optJSONObject("owner")
        val owner = ownerObj?.optString("login") ?: fullName.substringBefore('/')
        val name = obj.optString("name").ifBlank { fullName.substringAfter('/') }
        return GitHubRepoSummary(
            fullName = fullName,
            owner = owner,
            name = name,
            description = obj.optString("description").ifBlank { "No description provided." },
            stars = obj.optInt("stargazers_count", 0),
            defaultBranch = obj.optString("default_branch").ifBlank { "main" },
            htmlUrl = obj.optString("html_url"),
            language = obj.optString("language").ifBlank { "Markdown" },
            updatedAt = obj.optString("updated_at")
        )
    }
}

fun parseGitHubOwnerAndRepo(input: String): Pair<String, String>? {
    val clean = input.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("github.com/")
        .removeSuffix(".git")
        .trim('/')
    val parts = clean.split('/').filter { it.isNotBlank() }
    if (parts.size < 2) return null
    val owner = parts[0]
    val repo = parts[1]
    if (!owner.matches(Regex("[A-Za-z0-9_.-]+")) || !repo.matches(Regex("[A-Za-z0-9_.-]+"))) {
        return null
    }
    return owner to repo
}

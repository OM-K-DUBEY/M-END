package com.example.workspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.core.model.WorkspaceNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class WorkspaceDiagnostics(
    val fileCount: Int,
    val issues: List<String>,
    val gitBranch: String?,
    val gitCommitNote: String?
)

class WorkspaceManager(private val context: Context) {

    private val internalRoot: File
        get() = File(context.filesDir, "workspaces").apply {
            if (!exists()) mkdirs()
        }

    fun ensureDefaultProject(): File {
        val defaultDir = File(internalRoot, "DefaultProject")
        if (!defaultDir.exists()) {
            defaultDir.mkdirs()
            File(defaultDir, "README.md").writeText(
                "# M-END Default Workspace\n\n" +
                    "Use the File Workspace or AI Chat to create projects, inspect files, or bind an external folder via Storage Access Framework.\n"
            )
        }
        return defaultDir
    }

    fun listProjects(): List<String> {
        ensureDefaultProject()
        return internalRoot.listFiles()
            ?.filter { it.isDirectory }
            ?.map { it.name }
            ?.sorted()
            ?: listOf("DefaultProject")
    }

    fun resolveProjectRoot(projectName: String): File {
        val safeName = sanitizeSegment(projectName).ifBlank { "DefaultProject" }
        return File(internalRoot, safeName).apply { if (!exists()) mkdirs() }
    }

    suspend fun listNodes(
        projectName: String,
        relativeDir: String = "",
        safTreeUri: String? = null
    ): Result<List<WorkspaceNode>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!safTreeUri.isNullOrBlank()) {
                val treeUri = Uri.parse(safTreeUri)
                listSafChildren(treeUri, relativeDir)
            } else {
                val root = resolveProjectRoot(projectName)
                val target = safeResolve(root, relativeDir)
                if (!target.exists() || !target.isDirectory) {
                    throw IllegalArgumentException("Folder does not exist: $relativeDir")
                }
                (target.listFiles() ?: emptyArray())
                    .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                    .map { file ->
                        val rel = file.relativeTo(root).path.replace(File.separatorChar, '/')
                        WorkspaceNode(
                            id = file.absolutePath,
                            name = file.name,
                            relativePath = rel,
                            isDirectory = file.isDirectory,
                            sizeBytes = if (file.isFile) file.length() else 0L,
                            lastModified = file.lastModified(),
                            uriString = Uri.fromFile(file).toString(),
                            isSafUri = false,
                            extension = file.extension.lowercase()
                        )
                    }
            }
        }
    }

    private fun listSafChildren(treeUri: Uri, relativeDocId: String): List<WorkspaceNode> {
        val parentDocId = relativeDocId.ifBlank { DocumentsContract.getTreeDocumentId(treeUri) }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val result = mutableListOf<WorkspaceNode>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
            val modCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (cursor.moveToNext()) {
                val docId = cursor.getString(idCol)
                val name = cursor.getString(nameCol) ?: "untitled"
                val mime = cursor.getString(mimeCol) ?: ""
                val size = if (!cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                val modified = if (!cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                result += WorkspaceNode(
                    id = docId,
                    name = name,
                    relativePath = docId,
                    isDirectory = isDir,
                    sizeBytes = size,
                    lastModified = modified,
                    uriString = docUri.toString(),
                    isSafUri = true,
                    extension = name.substringAfterLast('.', "").lowercase()
                )
            }
        }
        return result.sortedWith(compareByDescending<WorkspaceNode> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    suspend fun createFolder(
        projectName: String,
        relativePath: String,
        safTreeUri: String? = null,
        safParentDocId: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!safTreeUri.isNullOrBlank()) {
                val treeUri = Uri.parse(safTreeUri)
                val parentDocId = safParentDocId?.takeIf { it.isNotBlank() } ?: DocumentsContract.getTreeDocumentId(treeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val parts = relativePath.split('/').map { sanitizeSegment(it) }.filter { it.isNotBlank() }
                var currentParentUri = parentUri
                for (part in parts) {
                    val existing = findSafChildUri(treeUri, DocumentsContract.getDocumentId(currentParentUri), part)
                    currentParentUri = existing ?: DocumentsContract.createDocument(
                        context.contentResolver,
                        currentParentUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        part
                    ) ?: throw IllegalStateException("Failed to create SAF folder: $part")
                }
                "Created folder '$relativePath' in SAF workspace."
            } else {
                val root = resolveProjectRoot(projectName)
                val dir = safeResolve(root, relativePath)
                if (!dir.exists() && !dir.mkdirs()) {
                    throw IllegalStateException("Could not create folder: $relativePath")
                }
                "Created folder '${dir.relativeTo(root).path}'."
            }
        }
    }

    suspend fun writeFile(
        projectName: String,
        relativePath: String,
        content: String,
        safTreeUri: String? = null,
        safParentDocId: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!safTreeUri.isNullOrBlank()) {
                val treeUri = Uri.parse(safTreeUri)
                val fileName = relativePath.substringAfterLast('/')
                val parentDir = relativePath.substringBeforeLast('/', "")
                var parentDocId = safParentDocId?.takeIf { it.isNotBlank() } ?: DocumentsContract.getTreeDocumentId(treeUri)
                if (parentDir.isNotBlank() && !parentDir.contains(':')) {
                    for (seg in parentDir.split('/').filter { it.isNotBlank() }) {
                        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                        val child = findSafChildUri(treeUri, parentDocId, seg)
                            ?: DocumentsContract.createDocument(
                                context.contentResolver,
                                parentUri,
                                DocumentsContract.Document.MIME_TYPE_DIR,
                                seg
                            )
                            ?: throw IllegalStateException("Unable to create parent folder $seg")
                        parentDocId = DocumentsContract.getDocumentId(child)
                    }
                }
                val existingDoc = findSafChildUri(treeUri, parentDocId, fileName)
                val targetUri = existingDoc ?: DocumentsContract.createDocument(
                    context.contentResolver,
                    DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId),
                    guessMimeType(fileName),
                    fileName
                ) ?: throw IllegalStateException("Unable to create SAF document $fileName")

                context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Could not open SAF output stream.")
                "Saved '$fileName' (${content.length} chars) to SAF workspace."
            } else {
                val root = resolveProjectRoot(projectName)
                val file = safeResolve(root, relativePath)
                file.parentFile?.let { if (!it.exists()) it.mkdirs() }
                file.writeText(content, Charsets.UTF_8)
                "Saved '${file.relativeTo(root).path}' (${content.length} chars)."
            }
        }
    }

    suspend fun writeSafDocumentUri(
        uriString: String,
        content: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val targetUri = Uri.parse(uriString)
            context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Could not open SAF output stream.")
            "Saved (${content.length} chars) to SAF workspace."
        }
    }

    suspend fun readFile(
        projectName: String,
        nodeOrPath: String,
        isSafUri: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (isSafUri || nodeOrPath.startsWith("content://")) {
                val uri = Uri.parse(nodeOrPath)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readBytes()
                    if (bytes.size > 512 * 1024) {
                        String(bytes, 0, 512 * 1024, Charsets.UTF_8) + "\n\n... [Truncated at 512 KB for editor safety]"
                    } else {
                        String(bytes, Charsets.UTF_8)
                    }
                } ?: throw IllegalStateException("Unable to read SAF URI.")
            } else {
                val root = resolveProjectRoot(projectName)
                val file = safeResolve(root, nodeOrPath)
                if (!file.exists() || !file.isFile) {
                    throw IllegalArgumentException("File not found: $nodeOrPath")
                }
                val bytes = file.readBytes()
                if (bytes.size > 512 * 1024) {
                    String(bytes, 0, 512 * 1024, Charsets.UTF_8) + "\n\n... [Truncated at 512 KB for editor safety]"
                } else {
                    String(bytes, Charsets.UTF_8)
                }
            }
        }
    }

    suspend fun renameNode(
        projectName: String,
        relativePath: String,
        newName: String,
        isSafUri: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanNew = sanitizeSegment(newName)
            if (cleanNew.isBlank()) throw IllegalArgumentException("Invalid target name.")
            if (isSafUri || relativePath.startsWith("content://")) {
                val uri = Uri.parse(relativePath)
                DocumentsContract.renameDocument(context.contentResolver, uri, cleanNew)
                    ?: throw IllegalStateException("SAF provider refused rename.")
                "Renamed to '$cleanNew'."
            } else {
                val root = resolveProjectRoot(projectName)
                val source = safeResolve(root, relativePath)
                if (!source.exists()) throw IllegalArgumentException("Item does not exist.")
                val dest = File(source.parentFile ?: root, cleanNew)
                if (!source.renameTo(dest)) throw IllegalStateException("Rename failed.")
                "Renamed '${source.name}' to '$cleanNew'."
            }
        }
    }

    suspend fun copyOrMoveNode(
        projectName: String,
        sourcePath: String,
        destPath: String,
        move: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val root = resolveProjectRoot(projectName)
            val src = safeResolve(root, sourcePath)
            val dst = safeResolve(root, destPath)
            if (!src.exists()) throw IllegalArgumentException("Source not found: $sourcePath")
            dst.parentFile?.let { if (!it.exists()) it.mkdirs() }
            if (src.isDirectory) {
                src.copyRecursively(dst, overwrite = true)
                if (move) src.deleteRecursively()
            } else {
                src.copyTo(dst, overwrite = true)
                if (move) src.delete()
            }
            if (move) "Moved '$sourcePath' to '$destPath'." else "Copied '$sourcePath' to '$destPath'."
        }
    }

    suspend fun deleteNode(
        projectName: String,
        pathOrUri: String,
        isSafUri: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (isSafUri || pathOrUri.startsWith("content://")) {
                val uri = Uri.parse(pathOrUri)
                if (!DocumentsContract.deleteDocument(context.contentResolver, uri)) {
                    throw IllegalStateException("Could not delete SAF document.")
                }
                "Deleted SAF document."
            } else {
                val root = resolveProjectRoot(projectName)
                val target = safeResolve(root, pathOrUri)
                if (!target.exists()) throw IllegalArgumentException("Item not found: $pathOrUri")
                val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
                if (!ok) throw IllegalStateException("Failed to delete '$pathOrUri'.")
                "Deleted '$pathOrUri'."
            }
        }
    }

    suspend fun searchFiles(projectName: String, query: String): List<WorkspaceNode> =
        withContext(Dispatchers.IO) {
            val q = query.trim().lowercase()
            if (q.isBlank()) return@withContext emptyList()
            val root = resolveProjectRoot(projectName)
            root.walkTopDown()
                .filter { it != root }
                .filter { file ->
                    val nameMatch = file.name.lowercase().contains(q)
                    val contentMatch = file.isFile && file.length() < 128_000 &&
                        runCatching { file.readText().lowercase().contains(q) }.getOrDefault(false)
                    nameMatch || contentMatch
                }
                .take(60)
                .map { file ->
                    WorkspaceNode(
                        id = file.absolutePath,
                        name = file.name,
                        relativePath = file.relativeTo(root).path.replace(File.separatorChar, '/'),
                        isDirectory = file.isDirectory,
                        sizeBytes = if (file.isFile) file.length() else 0L,
                        lastModified = file.lastModified(),
                        uriString = Uri.fromFile(file).toString(),
                        isSafUri = false,
                        extension = file.extension.lowercase()
                    )
                }
                .toList()
        }

    suspend fun buildTreeSummary(projectName: String, maxEntries: Int = 80): String =
        withContext(Dispatchers.IO) {
            val root = resolveProjectRoot(projectName)
            val lines = root.walkTopDown()
                .filter { it != root && !it.path.contains("${File.separator}.git${File.separator}") }
                .take(maxEntries)
                .map { f ->
                    val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
                    if (f.isDirectory) "$rel/" else "$rel (${f.length()} B)"
                }
                .toList()
            if (lines.isEmpty()) "(Empty workspace)" else lines.joinToString("\n")
        }

    suspend fun runDiagnostics(projectName: String): WorkspaceDiagnostics =
        withContext(Dispatchers.IO) {
            val root = resolveProjectRoot(projectName)
            val issues = mutableListOf<String>()
            var count = 0

            root.walkTopDown()
                .filter { it.isFile && !it.path.contains("${File.separator}.git${File.separator}") }
                .take(120)
                .forEach { file ->
                    count++
                    val rel = file.relativeTo(root).path
                    val text = runCatching { file.readText() }.getOrNull() ?: return@forEach
                    when (file.extension.lowercase()) {
                        "json" -> {
                            runCatching {
                                val trimmed = text.trim()
                                if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
                            }.onFailure { err ->
                                issues += "$rel: Invalid JSON — ${err.message}"
                            }
                        }
                        "xml" -> {
                            runCatching {
                                val parser = XmlPullParserFactory.newInstance().newPullParser()
                                parser.setInput(StringReader(text))
                                while (parser.next() != XmlPullParser.END_DOCUMENT) { /* validate */ }
                            }.onFailure { err ->
                                issues += "$rel: Malformed XML — ${err.message}"
                            }
                        }
                        "kt", "java", "js", "ts" -> {
                            checkBalancedDelimiters(rel, text)?.let { issues += it }
                        }
                        "py" -> {
                            checkBalancedDelimiters(rel, text)?.let { issues += it }
                        }
                    }
                }

            val gitHead = File(root, ".git/HEAD")
            val branch = if (gitHead.exists()) {
                gitHead.readText().trim().removePrefix("ref: refs/heads/")
            } else {
                null
            }
            val gitLog = File(root, ".git/logs/HEAD")
            val commitNote = if (gitLog.exists()) {
                gitLog.readLines().lastOrNull()?.take(96)
            } else {
                null
            }

            WorkspaceDiagnostics(
                fileCount = count,
                issues = issues,
                gitBranch = branch,
                gitCommitNote = commitNote
            )
        }

    suspend fun exportProjectZip(projectName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val root = resolveProjectRoot(projectName)
            val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val zipFile = File(exportDir, "${sanitizeSegment(projectName)}.zip")
            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                root.walkTopDown().filter { it.isFile }.forEach { file ->
                    val entryName = file.relativeTo(root).path.replace(File.separatorChar, '/')
                    zos.putNextEntry(ZipEntry(entryName))
                    BufferedInputStream(FileInputStream(file)).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            zipFile
        }
    }

    fun persistSafPermission(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
    }

    private fun findSafChildUri(treeUri: Uri, parentDocId: String, targetName: String): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                if (cursor.getString(nameCol) == targetName) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(idCol))
                }
            }
        }
        return null
    }

    private fun safeResolve(root: File, relativePath: String): File {
        val clean = relativePath.trim().trimStart('/')
        val candidate = if (clean.isBlank()) root else File(root, clean)
        val canonicalRoot = root.canonicalPath
        val canonicalCandidate = candidate.canonicalPath
        if (canonicalCandidate != canonicalRoot && !canonicalCandidate.startsWith("$canonicalRoot${File.separator}")) {
            throw SecurityException("Path traversal blocked outside workspace: $relativePath")
        }
        return candidate
    }

    private fun sanitizeSegment(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()

    private fun checkBalancedDelimiters(relPath: String, content: String): String? {
        var parens = 0
        var braces = 0
        var brackets = 0
        var inString: Char? = null
        var escaped = false
        for (c in content) {
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inString != null) {
                escaped = true
                continue
            }
            if (inString != null) {
                if (c == inString) inString = null
                continue
            }
            when (c) {
                '"', '\'' -> inString = c
                '(' -> parens++
                ')' -> parens--
                '{' -> braces++
                '}' -> braces--
                '[' -> brackets++
                ']' -> brackets--
            }
        }
        return when {
            parens != 0 -> "$relPath: Unbalanced parentheses ($parens)."
            braces != 0 -> "$relPath: Unbalanced curly braces ($braces)."
            brackets != 0 -> "$relPath: Unbalanced square brackets ($brackets)."
            else -> null
        }
    }

    private fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "kt", "java", "py", "js", "ts", "md", "txt", "gradle", "kts", "sh" -> "text/plain"
        "json" -> "application/json"
        "xml" -> "application/xml"
        "html" -> "text/html"
        else -> "application/octet-stream"
    }
}

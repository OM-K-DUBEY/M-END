package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.ChatMessage
import com.example.core.model.MessageRole
import com.example.core.model.SeverityLevel
import com.example.core.security.CryptoVault
import com.example.data.SessionRepository
import com.example.data.db.MEndDatabase
import com.example.securitylab.ApkAnalyzer
import com.example.voice.ParsedVoiceIntent
import com.example.voice.VoiceController
import com.example.workspace.WorkspaceManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreAndSecurityTests {

    private lateinit var context: Context
    private lateinit var db: MEndDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MEndDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `crypto vault encrypts decrypts masks and clears secrets`() {
        val vault = CryptoVault(context)
        val secret = "sk-test-1234567890abcdef"
        val encrypted = vault.encrypt(secret)

        assertTrue(encrypted.startsWith("v1:"))
        assertNotEquals(secret, encrypted)
        assertEquals(secret, vault.decrypt(encrypted))

        vault.saveSecret("slot_1", secret)
        assertTrue(vault.hasSecret("slot_1"))
        assertEquals(secret, vault.readSecret("slot_1"))
        assertEquals("sk-t••••cdef", vault.maskSecret(secret))

        vault.clearAllSecrets()
        assertFalse(vault.hasSecret("slot_1"))
        assertEquals("", vault.readSecret("slot_1"))
    }

    @Test
    fun `session repository persists recovers and exports sanitized backups without secrets`() = runBlocking {
        val repo = SessionRepository(db.sessionDao())
        val session = repo.createSession(
            title = "Workstation Session",
            providerId = "prov_custom",
            modelId = "gpt-4o",
            activeSkillId = "skill_code_architect",
            workspaceName = "MyProject",
            workspaceUri = null
        )

        repo.saveMessage(
            ChatMessage(
                id = "m1",
                sessionId = session.id,
                role = MessageRole.USER,
                content = "Build a calculator in Python"
            )
        )
        repo.saveMessage(
            ChatMessage(
                id = "m2",
                sessionId = session.id,
                role = MessageRole.ASSISTANT,
                content = "Created calc.py",
                providerName = "OpenAI",
                modelId = "gpt-4o",
                skillName = "Project & Code Architect"
            )
        )

        val recovered = repo.getOrRecoverSession(
            preferredSessionId = "",
            defaultProviderId = "builtin_firebase_gemini",
            defaultModelId = "gemini-3.8-flash",
            defaultSkillId = "skill_general_assistant",
            workspaceName = "DefaultProject",
            workspaceUri = null
        )
        assertEquals(session.id, recovered.id)
        assertEquals("Build a calculator in Python", recovered.title)
        assertEquals(2, recovered.messageCount)

        val exportedJson = repo.exportSanitizedSessionJson(session.id)
        assertTrue(exportedJson.contains("Build a calculator in Python"))
        assertTrue(exportedJson.contains("API keys and credentials are never included"))
        assertFalse(exportedJson.contains("sk-"))

        repo.renameSession(session.id, "Python Calculator")
        assertEquals("Python Calculator", db.sessionDao().getSessionById(session.id)?.title)

        repo.deleteSession(session.id)
        assertEquals(0, repo.getMessages(session.id).size)
    }

    @Test
    fun `workspace manager performs CRUD search diagnostics and blocks path traversal`() = runBlocking {
        val ws = WorkspaceManager(context)
        val project = "TestWorkspace_${System.currentTimeMillis()}"

        val folderRes = ws.createFolder(project, "src/utils")
        assertTrue(folderRes.isSuccess)

        val pyCode = "def add(a, b):\n    return a + b\n"
        val writeRes = ws.writeFile(project, "src/utils/calc.py", pyCode)
        assertTrue(writeRes.isSuccess)

        val badJsonRes = ws.writeFile(project, "broken.json", "{invalid_json")
        assertTrue(badJsonRes.isSuccess)

        val readRes = ws.readFile(project, "src/utils/calc.py")
        assertEquals(pyCode, readRes.getOrNull())

        val searchMatches = ws.searchFiles(project, "def add")
        assertEquals(1, searchMatches.size)
        assertEquals("src/utils/calc.py", searchMatches.first().relativePath)

        val diagnostics = ws.runDiagnostics(project)
        assertTrue(diagnostics.issues.any { it.contains("broken.json") && it.contains("Invalid JSON") })

        val zipRes = ws.exportProjectZip(project)
        assertTrue(zipRes.isSuccess)
        assertTrue(zipRes.getOrThrow().length() > 0)

        // Path traversal must be rejected
        val traversalRes = ws.readFile(project, "../../etc/passwd")
        assertTrue(traversalRes.isFailure)
        assertTrue(traversalRes.exceptionOrNull() is SecurityException)

        ws.deleteNode(project, "src")
        val remaining = ws.listNodes(project).getOrThrow()
        assertFalse(remaining.any { it.name == "src" })
    }

    @Test
    fun `apk analyzer inspects zip dex manifest flags and exports markdown report`() = runBlocking {
        val apkFile = File(context.cacheDir, "sample_test.apk")
        ZipOutputStream(FileOutputStream(apkFile)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.hackerwibes.testapp"
                    android:versionName="2.1"
                    android:versionCode="21">
                    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
                    <uses-permission android:name="android.permission.INTERNET" />
                    <uses-permission android:name="android.permission.RECORD_AUDIO" />
                    <application android:debuggable="true" android:usesCleartextTraffic="true" />
                </manifest>
                """.trimIndent().toByteArray()
            )
            zos.closeEntry()

            // Minimal valid DEX header ("dex\n035\0" + 112 bytes with method_ids_size = 42 at offset 88)
            val dexBytes = ByteArray(112)
            "dex\n035\u0000".toByteArray(Charsets.US_ASCII).copyInto(dexBytes, 0)
            dexBytes[88] = 42
            val marker = "http://insecure.example.com/api".toByteArray(Charsets.ISO_8859_1)
            val combinedDex = dexBytes + marker
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write(combinedDex)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("lib/arm64-v8a/libnative.so"))
            zos.write(byteArrayOf(0x7F, 0x45, 0x4C, 0x46))
            zos.closeEntry()
        }

        try {
            val analyzer = ApkAnalyzer(context)
            val result = analyzer.analyzeApkFile(apkFile, "sample_test.apk")
            assertTrue(result.isSuccess)
            val report = result.getOrThrow()

            assertEquals("com.hackerwibes.testapp", report.packageName)
            assertEquals("2.1", report.versionName)
            assertTrue(report.debuggable)
            assertTrue(report.usesCleartextTraffic)
            assertEquals(1, report.dexCount)
            assertEquals(42, report.dexTotalMethodsEstimate)
            assertTrue(report.nativeAbis.contains("arm64-v8a"))
            assertTrue(report.permissions.any { it.name.endsWith("RECORD_AUDIO") })
            assertTrue(report.findings.any { it.severity == SeverityLevel.HIGH && it.title.contains("debuggable") })
            assertTrue(report.detectedEndpoints.any { it.contains("http://insecure.example.com/api") })

            val md = analyzer.exportReportMarkdown(report)
            assertTrue(md.contains("# M-END Security Lab Audit Report"))
            assertTrue(md.contains("com.hackerwibes.testapp"))

            val jsonRoundTrip = analyzer.reportFromJson(analyzer.reportToJson(report))
            assertEquals(report.packageName, jsonRoundTrip?.packageName)
            assertEquals(report.sha256, jsonRoundTrip?.sha256)
        } finally {
            apkFile.delete()
        }
    }

    @Test
    fun `voice controller parses natural language commands accurately`() {
        val voice = VoiceController(context, db.voiceHistoryDao())

        assertEquals(ParsedVoiceIntent.OpenApp("YouTube"), voice.parseVoiceCommand("Open YouTube"))
        assertEquals(
            ParsedVoiceIntent.YouTubeSearch("Honey Singh songs"),
            voice.parseVoiceCommand("Search Honey Singh songs on YouTube")
        )
        assertEquals(
            ParsedVoiceIntent.CreateFolder("Projects"),
            voice.parseVoiceCommand("Create a folder named Projects")
        )
        assertEquals(ParsedVoiceIntent.OpenLastProject, voice.parseVoiceCommand("Open my last project"))
        assertEquals(
            ParsedVoiceIntent.SwitchSkill("coding"),
            voice.parseVoiceCommand("Switch to the coding skill")
        )
        assertEquals(ParsedVoiceIntent.ReadFile("README.md"), voice.parseVoiceCommand("Read README.md"))
        assertEquals(
            ParsedVoiceIntent.AskAi("write a Python script"),
            voice.parseVoiceCommand("Ask AI to write a Python script")
        )
        voice.release()
    }
}

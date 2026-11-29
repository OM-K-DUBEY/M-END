package com.example.securitylab

import android.content.Context
import android.net.Uri
import com.example.core.model.ApkAnalysisReport
import com.example.core.model.ApkPermissionFinding
import com.example.core.model.ApkVulnerabilityFinding
import com.example.core.model.SeverityLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Authorized static APK analyzer using standard Java/Android archive, binary AXML,
 * DEX header, and X.509 certificate inspection. Designed strictly for apps the user
 * owns or has explicit authorization to analyze.
 */
class ApkAnalyzer(private val context: Context) {

    suspend fun analyzeFromUri(
        uri: Uri,
        displayName: String,
        onProgress: (String) -> Unit = {}
    ): Result<ApkAnalysisReport> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress("Copying APK stream for hash & ZIP inspection...")
            val tempFile = File(context.cacheDir, "inspect_${System.currentTimeMillis()}.apk")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("Unable to read selected APK.")
                analyzeFileInternal(tempFile, displayName, onProgress)
            } finally {
                tempFile.delete()
            }
        }
    }

    suspend fun analyzeApkFile(
        apkFile: File,
        displayName: String = apkFile.name,
        onProgress: (String) -> Unit = {}
    ): Result<ApkAnalysisReport> = withContext(Dispatchers.IO) {
        runCatching {
            analyzeFileInternal(apkFile, displayName, onProgress)
        }
    }

    private fun analyzeFileInternal(
        apkFile: File,
        displayName: String,
        onProgress: (String) -> Unit
    ): ApkAnalysisReport {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            throw IllegalArgumentException("APK file is missing or empty.")
        }

        onProgress("Computing SHA-256 digest...")
        val sha256 = computeSha256(apkFile)

        var manifestBytes: ByteArray? = null
        var dexCount = 0
        var dexMethodsEstimate = 0
        val nativeAbis = linkedSetOf<String>()
        val fileEntries = mutableListOf<String>()
        val certSummaries = mutableListOf<String>()
        val detectedEndpoints = linkedSetOf<String>()
        val staticFindings = mutableListOf<ApkVulnerabilityFinding>()
        var networkConfigXml: String? = null

        onProgress("Scanning APK archive entries, DEX headers, and signing certificates...")
        ZipInputStream(apkFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                if (!entry.isDirectory) {
                    if (fileEntries.size < 120) {
                        fileEntries += "$name (${entry.size.coerceAtLeast(0)} B)"
                    }
                    when {
                        name == "AndroidManifest.xml" -> {
                            manifestBytes = zis.readBytes()
                        }
                        name.startsWith("classes") && name.endsWith(".dex") -> {
                            dexCount++
                            val dexBytes = zis.readBytes()
                            dexMethodsEstimate += parseDexMethodCount(dexBytes)
                            scanBytesForPatterns(dexBytes, name, detectedEndpoints, staticFindings)
                        }
                        name.startsWith("lib/") && name.endsWith(".so") -> {
                            val parts = name.split('/')
                            if (parts.size >= 2) nativeAbis += parts[1]
                        }
                        name.startsWith("META-INF/") && (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC")) -> {
                            val certBytes = zis.readBytes()
                            parseCertificateInfo(certBytes)?.let { certSummaries += it }
                        }
                        name == "res/xml/network_security_config.xml" -> {
                            val cfgBytes = zis.readBytes()
                            networkConfigXml = runCatching { String(cfgBytes, Charsets.UTF_8) }.getOrNull()
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        onProgress("Decoding binary AndroidManifest.xml...")
        val parsedManifest = manifestBytes?.let { parseBinaryManifest(it) } ?: ParsedManifest()

        val permissionFindings = parsedManifest.permissions.map { perm ->
            classifyPermission(perm)
        }

        if (parsedManifest.debuggable) {
            staticFindings += ApkVulnerabilityFinding(
                title = "Application is debuggable (android:debuggable=true)",
                category = "Build Configuration",
                severity = SeverityLevel.HIGH,
                evidence = "AndroidManifest.xml application flag debuggable=true",
                recommendation = "Disable android:debuggable in release builds to prevent runtime debugger attachment."
            )
        }
        if (parsedManifest.allowBackup) {
            staticFindings += ApkVulnerabilityFinding(
                title = "Application backup enabled (android:allowBackup=true)",
                category = "Data Protection",
                severity = SeverityLevel.MEDIUM,
                evidence = "AndroidManifest.xml allowBackup=true",
                recommendation = "Set android:allowBackup=\"false\" or define explicit dataExtractionRules if handling sensitive data."
            )
        }
        if (parsedManifest.usesCleartextTraffic) {
            staticFindings += ApkVulnerabilityFinding(
                title = "Cleartext HTTP traffic permitted",
                category = "Network Security",
                severity = SeverityLevel.HIGH,
                evidence = "AndroidManifest.xml usesCleartextTraffic=true",
                recommendation = "Enforce HTTPS by setting usesCleartextTraffic=\"false\" and configuring network_security_config.xml."
            )
        }
        if (parsedManifest.exportedComponents.size > 4) {
            staticFindings += ApkVulnerabilityFinding(
                title = "Multiple exported IPC components (${parsedManifest.exportedComponents.size})",
                category = "Attack Surface",
                severity = SeverityLevel.LOW,
                evidence = parsedManifest.exportedComponents.take(5).joinToString(", "),
                recommendation = "Verify each exported Activity/Service/Receiver/Provider enforces input validation and caller permissions."
            )
        }
        networkConfigXml?.let { xml ->
            if (xml.contains("cleartextTrafficPermitted=\"true\"", ignoreCase = true)) {
                staticFindings += ApkVulnerabilityFinding(
                    title = "Network Security Config permits cleartext domains",
                    category = "Network Security",
                    severity = SeverityLevel.MEDIUM,
                    evidence = "res/xml/network_security_config.xml contains cleartextTrafficPermitted=\"true\"",
                    recommendation = "Restrict cleartext traffic strictly to local test domains or remove completely."
                )
            }
        }
        if (certSummaries.isEmpty()) {
            staticFindings += ApkVulnerabilityFinding(
                title = "No v1 JAR signing certificate found in META-INF",
                category = "Signing",
                severity = SeverityLevel.INFO,
                evidence = "APK may use APK Signature Scheme v2/v3 only, or is unsigned.",
                recommendation = "Verify APK signing scheme via apksigner if preparing for distribution."
            )
        }

        return ApkAnalysisReport(
            id = "rep_${UUID.randomUUID().toString().take(10)}",
            fileName = displayName,
            fileSizeBytes = apkFile.length(),
            sha256 = sha256,
            packageName = parsedManifest.packageName.ifBlank { "Unknown (manifest binary parse fallback)" },
            versionName = parsedManifest.versionName.ifBlank { "Unknown" },
            versionCode = parsedManifest.versionCode.ifBlank { "Unknown" },
            minSdk = parsedManifest.minSdk.ifBlank { "Unknown" },
            targetSdk = parsedManifest.targetSdk.ifBlank { "Unknown" },
            debuggable = parsedManifest.debuggable,
            allowBackup = parsedManifest.allowBackup,
            usesCleartextTraffic = parsedManifest.usesCleartextTraffic,
            dexCount = dexCount,
            dexTotalMethodsEstimate = dexMethodsEstimate,
            nativeAbis = nativeAbis.sorted(),
            certificateSummary = if (certSummaries.isNotEmpty()) certSummaries.joinToString("\n") else "APK v2/v3 or unsigned (no META-INF/*.RSA cert)",
            permissions = permissionFindings,
            exportedComponents = parsedManifest.exportedComponents,
            detectedEndpoints = detectedEndpoints.take(40),
            findings = staticFindings.distinctBy { it.title }.sortedBy { it.severity.ordinal },
            fileTreeSummary = fileEntries
        )
    }

    fun exportReportMarkdown(report: ApkAnalysisReport): String = buildString {
        appendLine("# M-END Security Lab Audit Report")
        appendLine("- **File**: `${report.fileName}` (${report.fileSizeBytes} bytes)")
        appendLine("- **SHA-256**: `${report.sha256}`")
        appendLine("- **Package**: `${report.packageName}`")
        appendLine("- **Version**: `${report.versionName}` (${report.versionCode})")
        appendLine("- **SDK**: minSdk `${report.minSdk}` / targetSdk `${report.targetSdk}`")
        appendLine("- **DEX Files**: ${report.dexCount} (est. ${report.dexTotalMethodsEstimate} method refs)")
        appendLine("- **Native ABIs**: ${report.nativeAbis.ifEmpty { listOf("Pure JVM/DEX") }.joinToString(", ")}")
        appendLine("- **Signing**: ${report.certificateSummary}")
        appendLine()
        appendLine("## Findings (${report.findings.size})")
        report.findings.forEach { f ->
            appendLine("### [${f.severity.label}] ${f.title}")
            appendLine("- Category: ${f.category}")
            appendLine("- Evidence: `${f.evidence}`")
            appendLine("- Recommendation: ${f.recommendation}")
            appendLine()
        }
        appendLine("## Permissions (${report.permissions.size})")
        report.permissions.forEach { p ->
            appendLine("- `${p.name}` [${p.riskLevel.label}] — ${p.explanation}")
        }
        if (report.detectedEndpoints.isNotEmpty()) {
            appendLine()
            appendLine("## Observed URLs / Endpoints")
            report.detectedEndpoints.forEach { appendLine("- `$it`") }
        }
    }

    fun reportToJson(report: ApkAnalysisReport): String {
        return JSONObject().apply {
            put("id", report.id)
            put("fileName", report.fileName)
            put("fileSizeBytes", report.fileSizeBytes)
            put("sha256", report.sha256)
            put("packageName", report.packageName)
            put("versionName", report.versionName)
            put("versionCode", report.versionCode)
            put("minSdk", report.minSdk)
            put("targetSdk", report.targetSdk)
            put("debuggable", report.debuggable)
            put("allowBackup", report.allowBackup)
            put("usesCleartextTraffic", report.usesCleartextTraffic)
            put("dexCount", report.dexCount)
            put("dexTotalMethodsEstimate", report.dexTotalMethodsEstimate)
            put("nativeAbis", JSONArray(report.nativeAbis))
            put("certificateSummary", report.certificateSummary)
            put("exportedComponents", JSONArray(report.exportedComponents))
            put("detectedEndpoints", JSONArray(report.detectedEndpoints))
            put("fileTreeSummary", JSONArray(report.fileTreeSummary))
            put("analyzedAt", report.analyzedAt)
            put("aiSummary", report.aiSummary ?: "")
            val permArr = JSONArray()
            report.permissions.forEach { p ->
                permArr.put(JSONObject().apply {
                    put("name", p.name)
                    put("protectionHint", p.protectionHint)
                    put("riskLevel", p.riskLevel.name)
                    put("explanation", p.explanation)
                })
            }
            put("permissions", permArr)
            val findArr = JSONArray()
            report.findings.forEach { f ->
                findArr.put(JSONObject().apply {
                    put("title", f.title)
                    put("category", f.category)
                    put("severity", f.severity.name)
                    put("evidence", f.evidence)
                    put("recommendation", f.recommendation)
                })
            }
            put("findings", findArr)
        }.toString()
    }

    fun reportFromJson(jsonText: String): ApkAnalysisReport? = runCatching {
        val obj = JSONObject(jsonText)
        val perms = mutableListOf<ApkPermissionFinding>()
        val pArr = obj.optJSONArray("permissions") ?: JSONArray()
        for (i in 0 until pArr.length()) {
            val p = pArr.getJSONObject(i)
            perms += ApkPermissionFinding(
                name = p.optString("name"),
                protectionHint = p.optString("protectionHint"),
                riskLevel = runCatching { SeverityLevel.valueOf(p.optString("riskLevel")) }.getOrDefault(SeverityLevel.INFO),
                explanation = p.optString("explanation")
            )
        }
        val findings = mutableListOf<ApkVulnerabilityFinding>()
        val fArr = obj.optJSONArray("findings") ?: JSONArray()
        for (i in 0 until fArr.length()) {
            val f = fArr.getJSONObject(i)
            findings += ApkVulnerabilityFinding(
                title = f.optString("title"),
                category = f.optString("category"),
                severity = runCatching { SeverityLevel.valueOf(f.optString("severity")) }.getOrDefault(SeverityLevel.INFO),
                evidence = f.optString("evidence"),
                recommendation = f.optString("recommendation")
            )
        }
        ApkAnalysisReport(
            id = obj.getString("id"),
            fileName = obj.getString("fileName"),
            fileSizeBytes = obj.optLong("fileSizeBytes"),
            sha256 = obj.optString("sha256"),
            packageName = obj.optString("packageName"),
            versionName = obj.optString("versionName"),
            versionCode = obj.optString("versionCode"),
            minSdk = obj.optString("minSdk"),
            targetSdk = obj.optString("targetSdk"),
            debuggable = obj.optBoolean("debuggable"),
            allowBackup = obj.optBoolean("allowBackup"),
            usesCleartextTraffic = obj.optBoolean("usesCleartextTraffic"),
            dexCount = obj.optInt("dexCount"),
            dexTotalMethodsEstimate = obj.optInt("dexTotalMethodsEstimate"),
            nativeAbis = obj.optJSONArray("nativeAbis").toStringList(),
            certificateSummary = obj.optString("certificateSummary"),
            permissions = perms,
            exportedComponents = obj.optJSONArray("exportedComponents").toStringList(),
            detectedEndpoints = obj.optJSONArray("detectedEndpoints").toStringList(),
            findings = findings,
            fileTreeSummary = obj.optJSONArray("fileTreeSummary").toStringList(),
            analyzedAt = obj.optLong("analyzedAt"),
            aiSummary = obj.optString("aiSummary").ifBlank { null }
        )
    }.getOrNull()

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).map { optString(it) }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            var read = input.read(buf)
            while (read > 0) {
                digest.update(buf, 0, read)
                read = input.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun parseDexMethodCount(bytes: ByteArray): Int {
        if (bytes.size < 96) return 0
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        if (magic != "dex\n") return 0
        // method_ids_size is at offset 88 (uint32 LE) in standard DEX header
        val buf = ByteBuffer.wrap(bytes, 88, 4).order(ByteOrder.LITTLE_ENDIAN)
        return buf.int.coerceAtLeast(0)
    }

    private fun scanBytesForPatterns(
        bytes: ByteArray,
        entryName: String,
        endpoints: MutableSet<String>,
        findings: MutableList<ApkVulnerabilityFinding>
    ) {
        val ascii = String(bytes, Charsets.ISO_8859_1)
        val urlRegex = Regex("https?://[A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=-]{6,120}")
        urlRegex.findAll(ascii).take(25).forEach { match ->
            val url = match.value
            if (!url.contains("schemas.android.com") && !url.contains("www.w3.org")) {
                endpoints += url
                if (url.startsWith("http://") && !url.contains("localhost") && !url.contains("127.0.0.1")) {
                    findings += ApkVulnerabilityFinding(
                        title = "Hardcoded HTTP URL detected in $entryName",
                        category = "Network Security",
                        severity = SeverityLevel.MEDIUM,
                        evidence = url.take(80),
                        recommendation = "Migrate hardcoded HTTP endpoints to HTTPS with certificate validation."
                    )
                }
            }
        }
        if (ascii.contains("-----BEGIN PRIVATE KEY-----") || ascii.contains("-----BEGIN RSA PRIVATE KEY-----")) {
            findings += ApkVulnerabilityFinding(
                title = "Embedded private key header detected in $entryName",
                category = "Secrets Exposure",
                severity = SeverityLevel.CRITICAL,
                evidence = "Found PEM private key marker inside $entryName",
                recommendation = "Remove embedded private keys from the client APK immediately and rotate credentials."
            )
        }
        if (ascii.contains("setJavaScriptEnabled") && ascii.contains("addJavascriptInterface")) {
            findings += ApkVulnerabilityFinding(
                title = "WebView JavaScript bridge usage detected",
                category = "WebView Security",
                severity = SeverityLevel.LOW,
                evidence = "$entryName references setJavaScriptEnabled & addJavascriptInterface",
                recommendation = "Ensure @JavascriptInterface methods are strictly scoped and only load trusted HTTPS origins."
            )
        }
    }

    private fun parseCertificateInfo(bytes: ByteArray): String? = runCatching {
        val cf = CertificateFactory.getInstance("X.509")
        val certs = cf.generateCertificates(ByteArrayInputStream(bytes))
        val cert = certs.firstOrNull() as? X509Certificate ?: return null
        val sha = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            .joinToString(":") { "%02X".format(it) }
        "Subject: ${cert.subjectX500Principal.name} | SHA-256: ${sha.take(47)}..."
    }.getOrNull()

    private fun classifyPermission(perm: String): ApkPermissionFinding {
        val short = perm.substringAfterLast('.')
        return when (short) {
            "REQUEST_INSTALL_PACKAGES", "SYSTEM_ALERT_WINDOW", "BIND_ACCESSIBILITY_SERVICE" ->
                ApkPermissionFinding(perm, "Special / High-Risk", SeverityLevel.HIGH, "Sensitive system capability requiring strict Play justification.")
            "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE" ->
                ApkPermissionFinding(perm, "Broad Storage", SeverityLevel.HIGH, "Broad storage access; modern apps should prefer SAF or Photo Picker.")
            "RECORD_AUDIO", "CAMERA", "ACCESS_FINE_LOCATION", "READ_CONTACTS", "READ_SMS" ->
                ApkPermissionFinding(perm, "Dangerous (Runtime)", SeverityLevel.MEDIUM, "Privacy-sensitive runtime permission requiring user consent.")
            "INTERNET", "ACCESS_NETWORK_STATE", "VIBRATE" ->
                ApkPermissionFinding(perm, "Normal (Install-time)", SeverityLevel.INFO, "Standard non-privileged capability.")
            else ->
                ApkPermissionFinding(perm, "Declared", SeverityLevel.LOW, "Verify least-privilege necessity for $short.")
        }
    }

    private data class ParsedManifest(
        val packageName: String = "",
        val versionName: String = "",
        val versionCode: String = "",
        val minSdk: String = "",
        val targetSdk: String = "",
        val debuggable: Boolean = false,
        val allowBackup: Boolean = true,
        val usesCleartextTraffic: Boolean = false,
        val permissions: List<String> = emptyList(),
        val exportedComponents: List<String> = emptyList()
    )

    /**
     * Lightweight Android Binary XML (AXML) decoder supporting ResXMLTree string pool & start tags.
     */
    private fun parseBinaryManifest(data: ByteArray): ParsedManifest {
        if (data.size < 8) return ParsedManifest()
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.short.toInt() and 0xFFFF
        if (fileType != 0x0003) {
            // Plaintext XML fallback (useful in tests or uncompressed manifests)
            val text = String(data, Charsets.UTF_8)
            if (text.contains("<manifest")) {
                return parsePlaintextManifestFallback(text)
            }
            return ParsedManifest()
        }
        buf.short // headerSize
        buf.int   // fileSize

        val strings = mutableListOf<String>()
        var packageName = ""
        var versionName = ""
        var versionCode = ""
        var minSdk = ""
        var targetSdk = ""
        var debuggable = false
        var allowBackup = true
        var usesCleartextTraffic = false
        val permissions = linkedSetOf<String>()
        val exported = mutableListOf<String>()

        while (buf.remaining() >= 8) {
            val chunkStart = buf.position()
            val chunkType = buf.short.toInt() and 0xFFFF
            val headerSize = buf.short.toInt() and 0xFFFF
            val chunkSize = buf.int
            if (chunkSize < 8 || chunkStart + chunkSize > data.size) break

            when (chunkType) {
                0x0001 -> {
                    // ResStringPool_header
                    val stringCount = buf.int
                    if (stringCount < 0 || stringCount > 100_000 || buf.remaining() < stringCount * 4) break
                    buf.int // styleCount
                    val flags = buf.int
                    val stringsStart = buf.int
                    buf.int // stylesStart
                    val isUtf8 = (flags and (1 shl 8)) != 0
                    val offsets = IntArray(stringCount) { buf.int }
                    val poolBase = chunkStart + stringsStart
                    for (offset in offsets) {
                        val pos = poolBase + offset
                        if (pos >= 0 && pos < chunkStart + chunkSize) {
                            strings += readStringFromPool(data, pos, isUtf8)
                        } else {
                            strings += ""
                        }
                    }
                }
                0x0102 -> {
                    // ResXMLTree_node + ResXMLTree_attrExt
                    buf.position(chunkStart + headerSize)
                    if (buf.remaining() >= 20) {
                        buf.int // ns
                        val nameIdx = buf.int
                        buf.short // attributeStart
                        val attrSize = buf.short.toInt() and 0xFFFF
                        val attrCount = buf.short.toInt() and 0xFFFF
                        buf.short // idIndex
                        buf.short // classIndex
                        buf.short // styleIndex

                        val tagName = strings.getOrNull(nameIdx).orEmpty()
                        var compName = ""
                        var compExported: Boolean? = null

                        for (i in 0 until attrCount) {
                            if (buf.remaining() < 20) break
                            val attrPos = buf.position()
                            buf.int // attrNs
                            val attrNameIdx = buf.int
                            val rawValueIdx = buf.int
                            buf.short // typedValueSize
                            buf.get() // res0
                            val dataType = buf.get().toInt() and 0xFF
                            val attrData = buf.int

                            val attrName = strings.getOrNull(attrNameIdx).orEmpty()
                            val strVal = if (rawValueIdx >= 0) strings.getOrNull(rawValueIdx) else null
                            val intVal = attrData

                            when (tagName) {
                                "manifest" -> when (attrName) {
                                    "package" -> packageName = strVal ?: packageName
                                    "versionName" -> versionName = strVal ?: versionName
                                    "versionCode" -> versionCode = strVal ?: intVal.toString()
                                }
                                "uses-sdk" -> when (attrName) {
                                    "minSdkVersion" -> minSdk = strVal ?: intVal.toString()
                                    "targetSdkVersion" -> targetSdk = strVal ?: intVal.toString()
                                }
                                "uses-permission", "uses-permission-sdk-23" -> {
                                    if (attrName == "name" && !strVal.isNullOrBlank()) {
                                        permissions += strVal
                                    }
                                }
                                "application" -> when (attrName) {
                                    "debuggable" -> if (dataType == 0x12) debuggable = intVal != 0
                                    "allowBackup" -> if (dataType == 0x12) allowBackup = intVal != 0
                                    "usesCleartextTraffic" -> if (dataType == 0x12) usesCleartextTraffic = intVal != 0
                                }
                                "activity", "activity-alias", "service", "receiver", "provider" -> when (attrName) {
                                    "name" -> compName = strVal ?: compName
                                    "exported" -> if (dataType == 0x12) compExported = intVal != 0
                                }
                            }
                            if (attrSize > 20) {
                                buf.position(attrPos + attrSize)
                            }
                        }

                        if (compName.isNotBlank() && compExported == true) {
                            exported += "$tagName: $compName"
                        }
                    }
                }
            }
            buf.position(chunkStart + chunkSize)
        }

        return ParsedManifest(
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            debuggable = debuggable,
            allowBackup = allowBackup,
            usesCleartextTraffic = usesCleartextTraffic,
            permissions = permissions.toList(),
            exportedComponents = exported
        )
    }

    private fun readStringFromPool(data: ByteArray, offset: Int, isUtf8: Boolean): String {
        var pos = offset
        if (pos >= data.size) return ""
        return if (isUtf8) {
            if ((data[pos].toInt() and 0x80) != 0) pos += 2 else pos += 1
            if (pos >= data.size) return ""
            val byteLen = if ((data[pos].toInt() and 0x80) != 0) {
                val hi = data[pos].toInt() and 0x7F
                val lo = data.getOrElse(pos + 1) { 0 }.toInt() and 0xFF
                pos += 2
                (hi shl 8) or lo
            } else {
                val len = data[pos].toInt() and 0x7F
                pos += 1
                len
            }
            val safeLen = byteLen.coerceIn(0, (data.size - pos).coerceAtLeast(0))
            String(data, pos, safeLen, Charsets.UTF_8)
        } else {
            if (pos + 2 > data.size) return ""
            val len = ((data[pos + 1].toInt() and 0xFF) shl 8) or (data[pos].toInt() and 0xFF)
            pos += 2
            val byteLen = (len * 2).coerceIn(0, (data.size - pos).coerceAtLeast(0))
            String(data, pos, byteLen, Charsets.UTF_16LE)
        }
    }

    private fun parsePlaintextManifestFallback(xml: String): ParsedManifest {
        val pkg = Regex("package=\"([^\"]+)\"").find(xml)?.groupValues?.getOrNull(1).orEmpty()
        val vName = Regex("android:versionName=\"([^\"]+)\"").find(xml)?.groupValues?.getOrNull(1).orEmpty()
        val vCode = Regex("android:versionCode=\"([^\"]+)\"").find(xml)?.groupValues?.getOrNull(1).orEmpty()
        val minSdk = Regex("android:minSdkVersion=\"([^\"]+)\"").find(xml)?.groupValues?.getOrNull(1).orEmpty()
        val targetSdk = Regex("android:targetSdkVersion=\"([^\"]+)\"").find(xml)?.groupValues?.getOrNull(1).orEmpty()
        val perms = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toList()
        return ParsedManifest(
            packageName = pkg,
            versionName = vName,
            versionCode = vCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            debuggable = xml.contains("android:debuggable=\"true\""),
            allowBackup = !xml.contains("android:allowBackup=\"false\""),
            usesCleartextTraffic = xml.contains("android:usesCleartextTraffic=\"true\""),
            permissions = perms
        )
    }
}

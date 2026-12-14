package com.smartvpn.universal.core.extraction

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Base64
import com.smartvpn.universal.domain.model.ProtocolType
import com.smartvpn.universal.domain.model.VpnConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.regex.Pattern

class ExtractionEngineImpl(
    private val context: Context,
    private val shizukuExtractor: ShizukuExtractor,
    private val pantegnosDecryptor: PantegnosDecryptor
) : ExtractionEngine {

    override suspend fun extractAllConfigs(packageName: String): ExtractedConfigResult = withContext(Dispatchers.IO) {
        // Layer 1: Official Intent export support check (non-destructive query only)
        val exportIntent = Intent("com.smartvpn.universal.ACTION_EXPORT_CONFIG").apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val receivers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryIntentActivities(
                exportIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(exportIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        if (receivers.isNotEmpty()) {
            return@withContext ExtractedConfigResult.RequiresUserAction(
                intentAction = exportIntent.action ?: "ACTION_EXPORT_CONFIG",
                message = "Target app supports direct configuration export."
            )
        }

        // Layer 2: Shizuku ADB Backup + Pantegnos tar decompression (No Root, never stops external VPN)
        try {
            if (verifyWithShizuku()) {
                val backupBytes = shizukuExtractor.executeAdbBackup(packageName)
                if (backupBytes != null && backupBytes.isNotEmpty()) {
                    val decrypted = decryptWithPantegnos(backupBytes)
                    val configs = parseAllConfigs(decrypted, packageName)
                    if (configs.isNotEmpty()) {
                        return@withContext ExtractedConfigResult.Success(configs, ExtractionLayer.SHIZUKU)
                    }
                }
            }
        } catch (_: Exception) {
        }

        // Layer 3: Shared Downloads / WireGuard / OpenVPN storage scan
        try {
            val storageConfigs = scanAllSharedStorageConfigs()
            if (storageConfigs.isNotEmpty()) {
                return@withContext ExtractedConfigResult.Success(storageConfigs, ExtractionLayer.STORAGE_ACCESS_FRAMEWORK)
            }
        } catch (_: Exception) {
        }

        ExtractedConfigResult.Error(
            "Automated layers could not read configs from $packageName. Use Manual Import or select a .conf/.ovpn/URL."
        )
    }

    override suspend fun scanAllSharedStorageConfigs(): List<VpnConfig> = withContext(Dispatchers.IO) {
        val collected = mutableListOf<VpnConfig>()
        @Suppress("DEPRECATION")
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val candidateDirs = listOfNotNull(
            downloadsDir,
            downloadsDir?.let { File(it, "WireGuard") },
            downloadsDir?.let { File(it, "OpenVPN") }
        )

        for (dir in candidateDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            val files = dir.listFiles() ?: continue
            for (file in files) {
                if (file.isFile && (
                            file.extension.equals("conf", ignoreCase = true) ||
                                    file.extension.equals("ovpn", ignoreCase = true) ||
                                    file.extension.equals("json", ignoreCase = true) ||
                                    file.extension.equals("txt", ignoreCase = true)
                            )
                ) {
                    try {
                        collected.addAll(parseAllConfigs(file.readText(), file.nameWithoutExtension))
                    } catch (_: Exception) {
                    }
                }
            }
        }
        collected.distinctBy { "${it.protocol}:${it.serverAddress}:${it.port}:${it.publicKey ?: it.name}" }
    }

    override suspend fun verifyWithShizuku(): Boolean = withContext(Dispatchers.IO) {
        shizukuExtractor.isShizukuAvailable()
    }

    override suspend fun requestShizukuPermission(): Boolean = withContext(Dispatchers.IO) {
        shizukuExtractor.requestShizukuPermission()
    }

    override suspend fun decryptWithPantegnos(encryptedPayload: ByteArray): String = withContext(Dispatchers.IO) {
        pantegnosDecryptor.decryptPayload(encryptedPayload)
    }

    override suspend fun parseAllFromStorageAccessFramework(uriString: String): List<VpnConfig> = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                val content = inputStream.bufferedReader().readText()
                val label = uri.lastPathSegment?.substringAfterLast('/') ?: "SAF Import"
                return@withContext parseAllConfigs(content, label)
            }
        } catch (_: Exception) {
        }
        emptyList()
    }

    override fun parseRawConfigString(raw: String, source: String): VpnConfig? {
        return parseAllConfigs(raw, source).firstOrNull()
    }

    override fun parseAllConfigs(raw: String, source: String): List<VpnConfig> {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return emptyList()

        val expandedText = tryDecodeSubscriptionBase64(cleaned)
        val results = mutableListOf<VpnConfig>()

        // 1. Parse all URI lines (vmess://, vless://, ss://) anywhere in the payload
        val lines = expandedText.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        var uriIndex = 1
        for (line in lines) {
            when {
                line.startsWith("vmess://") -> parseVmessUri(line, "$source #$uriIndex")?.let {
                    results.add(it)
                    uriIndex++
                }
                line.startsWith("vless://") -> parseVlessUri(line, "$source #$uriIndex")?.let {
                    results.add(it)
                    uriIndex++
                }
                line.startsWith("ss://") -> parseShadowsocksUri(line, "$source #$uriIndex")?.let {
                    results.add(it)
                    uriIndex++
                }
            }
        }

        // 2. Parse all WireGuard [Interface] blocks
        val wgBlocks = expandedText.split(Regex("""(?m)(?=^\[Interface\])"""))
        var wgIndex = 1
        for (block in wgBlocks) {
            val trimmedBlock = block.trim()
            if (trimmedBlock.contains("[Interface]") && trimmedBlock.contains("[Peer]")) {
                parseWireGuardBlock(trimmedBlock, if (wgBlocks.size > 1) "$source #$wgIndex" else source)?.let {
                    results.add(it)
                    wgIndex++
                }
            }
        }

        // 3. Parse OpenVPN block if present
        if (expandedText.contains("dev tun") || expandedText.contains("client")) {
            parseOpenVpnBlock(expandedText, source)?.let { results.add(it) }
        }

        return results.distinctBy { "${it.protocol}:${it.serverAddress}:${it.port}:${it.publicKey ?: it.name}" }
    }

    private fun tryDecodeSubscriptionBase64(input: String): String {
        if (input.contains("[Interface]") ||
            input.contains("vmess://") ||
            input.contains("vless://") ||
            input.contains("ss://") ||
            input.contains("dev tun")
        ) {
            return input
        }
        return try {
            val compact = input.replace("""\s+""".toRegex(), "")
            val decoded = String(Base64.decode(compact, Base64.DEFAULT), Charsets.UTF_8)
            if (decoded.contains("://") || decoded.contains("[Interface]")) decoded else input
        } catch (_: Exception) {
            input
        }
    }

    private fun parseWireGuardBlock(block: String, source: String): VpnConfig? {
        val privKeyMatcher = Pattern.compile("""PrivateKey\s*=\s*([^\r\n]+)""").matcher(block)
        val pubKeyMatcher = Pattern.compile("""PublicKey\s*=\s*([^\r\n]+)""").matcher(block)
        val endpointMatcher = Pattern.compile("""Endpoint\s*=\s*\[?([^\]\s:]+)\]?:(\d+)""").matcher(block)
        val addressMatcher = Pattern.compile("""Address\s*=\s*([^,\r\n]+)""").matcher(block)
        val dnsMatcher = Pattern.compile("""DNS\s*=\s*([^\r\n]+)""").matcher(block)

        if (!privKeyMatcher.find() || !pubKeyMatcher.find() || !endpointMatcher.find()) return null

        val privateKey = privKeyMatcher.group(1)?.trim()
        val publicKey = pubKeyMatcher.group(1)?.trim()
        val serverAddress = endpointMatcher.group(1)?.trim()
        val port = endpointMatcher.group(2)?.toIntOrNull()
        val clientIp = if (addressMatcher.find()) addressMatcher.group(1)?.trim() else "10.0.0.2/24"
        val dnsList = if (dnsMatcher.find()) {
            dnsMatcher.group(1)?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: listOf("1.1.1.1")
        } else {
            listOf("1.1.1.1", "8.8.8.8")
        }

        if (privateKey.isNullOrBlank() || publicKey.isNullOrBlank() ||
            serverAddress.isNullOrBlank() || port == null || port !in 1..65535
        ) {
            return null
        }

        return VpnConfig(
            id = UUID.randomUUID().toString(),
            name = source.ifBlank { serverAddress },
            serverAddress = serverAddress,
            port = port,
            protocol = ProtocolType.WIREGUARD,
            privateKey = privateKey,
            publicKey = publicKey,
            clientIp = clientIp,
            dnsServers = dnsList,
            rawConfigText = block
        )
    }

    private fun parseOpenVpnBlock(block: String, source: String): VpnConfig? {
        val remoteMatcher = Pattern.compile("""^\s*remote\s+([^\s]+)\s+(\d+)""", Pattern.MULTILINE).matcher(block)
        if (!remoteMatcher.find()) return null
        val host = remoteMatcher.group(1)?.trim()
        val port = remoteMatcher.group(2)?.toIntOrNull() ?: 1194
        if (host.isNullOrBlank()) return null

        return VpnConfig(
            id = UUID.randomUUID().toString(),
            name = source.ifBlank { "OpenVPN ($host)" },
            serverAddress = host,
            port = port,
            protocol = ProtocolType.OPENVPN,
            rawConfigText = block,
            customSnippets = mapOf("rawConfig" to block)
        )
    }

    private fun parseVmessUri(uri: String, source: String): VpnConfig? {
        return try {
            val base64Encoded = uri.removePrefix("vmess://").trim()
            val decodedJson = String(Base64.decode(base64Encoded, Base64.DEFAULT), Charsets.UTF_8)
            val json = JSONObject(decodedJson)
            val serverAddress = json.optString("add", "").trim()
            val port = json.optInt("port", 0)
            if (serverAddress.isBlank() || port !in 1..65535) return null

            VpnConfig(
                id = UUID.randomUUID().toString(),
                name = json.optString("ps", source).ifBlank { serverAddress },
                serverAddress = serverAddress,
                port = port,
                protocol = ProtocolType.V2RAY,
                rawConfigText = uri,
                customSnippets = mapOf(
                    "uuid" to json.optString("id", ""),
                    "net" to json.optString("net", "tcp"),
                    "tls" to json.optString("tls", "")
                )
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseVlessUri(uri: String, source: String): VpnConfig? {
        return try {
            val parsed = Uri.parse(uri)
            val host = parsed.host?.trim().orEmpty()
            val port = parsed.port
            if (host.isBlank() || port !in 1..65535) return null
            val security = parsed.getQueryParameter("security").orEmpty()
            val protocol = if (security.equals("reality", ignoreCase = true)) {
                ProtocolType.XTLS_REALITY
            } else {
                ProtocolType.V2RAY
            }
            VpnConfig(
                id = UUID.randomUUID().toString(),
                name = parsed.fragment?.takeIf { it.isNotBlank() } ?: source.ifBlank { host },
                serverAddress = host,
                port = port,
                protocol = protocol,
                rawConfigText = uri,
                customSnippets = mapOf(
                    "uuid" to parsed.userInfo.orEmpty(),
                    "security" to security,
                    "sni" to parsed.getQueryParameter("sni").orEmpty()
                )
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseShadowsocksUri(uri: String, source: String): VpnConfig? {
        return try {
            val parsed = Uri.parse(uri)
            val host = parsed.host?.trim()
            val port = parsed.port
            if (!host.isNullOrBlank() && port in 1..65535) {
                return VpnConfig(
                    id = UUID.randomUUID().toString(),
                    name = parsed.fragment?.takeIf { it.isNotBlank() } ?: source.ifBlank { host },
                    serverAddress = host,
                    port = port,
                    protocol = ProtocolType.SHADOWSOCKS,
                    rawConfigText = uri
                )
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}

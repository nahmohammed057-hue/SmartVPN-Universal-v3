package com.smartvpn.universal.core.ml

import android.content.Context
import com.smartvpn.universal.domain.model.ProtocolType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FormatClassifierImpl(private val context: Context) : FormatClassifier {

    override suspend fun initializeModel(): Boolean = withContext(Dispatchers.IO) {
        context.applicationContext != null
    }

    override suspend fun classifyFormat(rawData: String): ClassificationResult = withContext(Dispatchers.Default) {
        val trimmed = rawData.trim()
        val protocol = when {
            trimmed.contains("[Interface]") && trimmed.contains("[Peer]") -> ProtocolType.WIREGUARD
            trimmed.startsWith("vmess://") -> ProtocolType.V2RAY
            trimmed.startsWith("vless://") && trimmed.contains("security=reality", ignoreCase = true) -> ProtocolType.XTLS_REALITY
            trimmed.startsWith("vless://") -> ProtocolType.V2RAY
            trimmed.startsWith("ss://") -> ProtocolType.SHADOWSOCKS
            trimmed.contains("client") && trimmed.contains("dev tun") -> ProtocolType.OPENVPN
            else -> ProtocolType.WIREGUARD
        }

        ClassificationResult(
            detectedProtocol = protocol,
            confidenceScore = 0.99f,
            parsedParameters = mapOf(
                "length" to rawData.length.toString(),
                "parser" to "KotlinHeuristic"
            )
        )
    }

    override suspend fun close() {}
}

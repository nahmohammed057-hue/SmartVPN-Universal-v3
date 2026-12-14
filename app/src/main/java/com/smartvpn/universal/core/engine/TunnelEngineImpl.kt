package com.smartvpn.universal.core.engine

import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Build
import android.os.Process
import com.smartvpn.universal.domain.model.ProtocolType
import com.smartvpn.universal.domain.model.VpnConfig
import com.wireguard.android.backend.Backend
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream

class TunnelEngineImpl(
    private val context: Context
) : TunnelEngine {

    private val _tunnelState = MutableStateFlow<TunnelState>(TunnelState.Disconnected)
    override val tunnelState: StateFlow<TunnelState> = _tunnelState.asStateFlow()

    private val backend: Backend by lazy { GoBackend(context.applicationContext) }
    private var activeTunnel: Tunnel? = null

    override suspend fun startTunnel(config: VpnConfig, protocol: ProtocolType): Boolean = withContext(Dispatchers.IO) {
        _tunnelState.value = TunnelState.Connecting
        try {
            when (protocol) {
                ProtocolType.WIREGUARD -> {
                    val privateKey = config.privateKey
                    val publicKey = config.publicKey
                    if (privateKey.isNullOrBlank() || publicKey.isNullOrBlank()) {
                        _tunnelState.value = TunnelState.Error("Invalid WireGuard config: missing PrivateKey or PublicKey.")
                        return@withContext false
                    }

                    val mtu = config.customSnippets["mtu"]?.toIntOrNull()?.coerceIn(1280, 1500) ?: 1360
                    val sanitizedName = config.name
                        .replace("[^a-zA-Z0-9_=+.-]".toRegex(), "_")
                        .ifBlank { "smartvpn" }
                        .take(15)

                    val tunnel = object : Tunnel {
                        override fun getName(): String = sanitizedName
                        override fun onStateChange(newState: Tunnel.State) {
                            when (newState) {
                                Tunnel.State.UP -> {
                                    _tunnelState.value = TunnelState.Connected(protocol, config.serverAddress, 0)
                                }
                                Tunnel.State.DOWN -> {
                                    _tunnelState.value = TunnelState.Disconnected
                                }
                                else -> Unit
                            }
                        }
                    }

                    val keepAlive = config.customSnippets["persistentKeepalive"]?.toIntOrNull() ?: 25
                    val wgConfigString = """
                        [Interface]
                        PrivateKey = $privateKey
                        Address = ${config.clientIp ?: "10.0.0.2/24"}
                        DNS = ${config.dnsServers.joinToString(", ")}
                        MTU = $mtu

                        [Peer]
                        PublicKey = $publicKey
                        Endpoint = ${config.serverAddress}:${config.port}
                        AllowedIPs = 0.0.0.0/0, ::/0
                        PersistentKeepalive = $keepAlive
                    """.trimIndent()

                    val parsedConfig = Config.parse(ByteArrayInputStream(wgConfigString.toByteArray()))
                    activeTunnel = tunnel
                    backend.setState(tunnel, Tunnel.State.UP, parsedConfig)
                    startNotificationService()
                    _tunnelState.value = TunnelState.Connected(protocol, config.serverAddress, 0)
                    true
                }

                ProtocolType.V2RAY,
                ProtocolType.OPENVPN,
                ProtocolType.SHADOWSOCKS,
                ProtocolType.XTLS_REALITY -> {
                    _tunnelState.value = TunnelState.Error(
                        "${protocol.name} native core is not supported yet in this build. Please use a WireGuard (.conf) profile."
                    )
                    false
                }
            }
        } catch (e: Exception) {
            activeTunnel = null
            _tunnelState.value = TunnelState.Error(e.localizedMessage ?: "Failed to establish VPN tunnel")
            false
        }
    }

    override suspend fun stopTunnel(): Boolean = withContext(Dispatchers.IO) {
        try {
            activeTunnel?.let { backend.setState(it, Tunnel.State.DOWN, null) }
            activeTunnel = null
            stopNotificationService()
            _tunnelState.value = TunnelState.Disconnected
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun getBytesTransferred(): Pair<Long, Long> = withContext(Dispatchers.IO) {
        val tunnel = activeTunnel
        if (tunnel != null) {
            try {
                val stats = backend.getStatistics(tunnel)
                return@withContext Pair(stats.totalTx(), stats.totalRx())
            } catch (_: Exception) {
            }
        }
        val uid = Process.myUid()
        val txBytes = TrafficStats.getUidTxBytes(uid)
        val rxBytes = TrafficStats.getUidRxBytes(uid)
        val unsupported = TrafficStats.UNSUPPORTED.toLong()
        Pair(
            if (txBytes != unsupported && txBytes >= 0L) txBytes else 0L,
            if (rxBytes != unsupported && rxBytes >= 0L) rxBytes else 0L
        )
    }

    private fun startNotificationService() {
        try {
            val intent = Intent(context, UniversalVpnService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopNotificationService() {
        try {
            context.stopService(Intent(context, UniversalVpnService::class.java))
        } catch (_: Exception) {
        }
    }
}

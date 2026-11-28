package io.github.suemunek.wireguardconnect
// 送信/受信バイト量、ハンドシェイクの時刻/経過時間の処理
// VPN 接続処理、切断処理

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.StringReader
import kotlin.time.Duration.Companion.milliseconds

// 画面表示用の統計データクラス
data class TunnelStats(
    val rxBytes: Long = 0L,               // 受信バイト数
    val txBytes: Long = 0L,               // 送信バイト数
    val latestHandshakeMillis: Long = 0L, // 最終ハンドシェイク時刻（エポックミリ秒）
    val elapsedHandshakeMillis: Long = 0L // 最終ハンドシェイクからの経過時間（ミリ秒）
)

class WireGuardManager(context: Context) {
    private val appContext = context.applicationContext
    private val backend = GoBackend(appContext)
    private var currentResolvedIp: String? = null

    fun getOldIp(): String? = currentResolvedIp

    // トンネル設定変更時に「IP変更なし」と誤判定されるのを防ぐためのリセット
    fun clearOldIp() {
        currentResolvedIp = null
    }

    // Compose側で監視するための状態Flow
    private val _tunnelState = MutableStateFlow(Tunnel.State.DOWN)
    val tunnelState: StateFlow<Tunnel.State> = _tunnelState.asStateFlow()

    private val tunnel = object : Tunnel {
        override fun getName(): String = "compose_wg_tunnel"
        override fun onStateChange(newState: Tunnel.State) {
            _tunnelState.value = newState
        }
    }

    // 1秒ごとに通信量と最終ハンドシェイク時刻を取得する Flow
    val statisticsFlow: Flow<TunnelStats> = flow {
        while (true) {
            if (_tunnelState.value == Tunnel.State.UP) {
                try {
                    val stats = backend.getStatistics(tunnel)
                    var totalRx = 0L
                    var totalTx = 0L
                    var latestHandshake = 0L

                    for (peerKey in stats.peers()) {
                        val peerStats = stats.peer(peerKey) ?: continue
                        totalRx += peerStats.rxBytes
                        totalTx += peerStats.txBytes
                        if (peerStats.latestHandshakeEpochMillis > latestHandshake) {
                            latestHandshake = peerStats.latestHandshakeEpochMillis
                        }
                    }

                    val elapsedHandshake = if (latestHandshake > 0L) {
                        (System.currentTimeMillis() - latestHandshake).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    emit(TunnelStats(totalRx, totalTx, latestHandshake, elapsedHandshake))
                } catch (_: Exception) {
                    emit(TunnelStats())
                }
            } else {
                emit(TunnelStats())
            }
            delay(1000.milliseconds)
        }
    }.flowOn(Dispatchers.IO)

    /**
     * VPN 接続処理
     * 元の .conf をベースに、Endpoint のホスト部分だけ解決済みの IP アドレスに差し替えて接続する
     */
    suspend fun connectWithResolvedIp(
        confText: String,
        resolvedIp: String,
        excludedPackages: List<String> = emptyList()
    ) = withContext(Dispatchers.IO) {
        val baseConfig = Config.parse(BufferedReader(StringReader(confText)))

        // Interface の再構築（スプリットトンネル対応）
        val interfaceBuilder = Interface.Builder()
        baseConfig.`interface`.let { baseIf ->
            interfaceBuilder.addAddresses(baseIf.addresses)
            interfaceBuilder.addDnsServers(baseIf.dnsServers)
            interfaceBuilder.addDnsSearchDomains(baseIf.dnsSearchDomains)
            interfaceBuilder.parsePrivateKey(baseIf.keyPair.privateKey.toBase64())
            baseIf.listenPort.ifPresent { interfaceBuilder.setListenPort(it) }
            baseIf.mtu.ifPresent { interfaceBuilder.setMtu(it) }
            interfaceBuilder.excludeApplications(baseIf.excludedApplications)
            interfaceBuilder.includeApplications(baseIf.includedApplications)
        }
        interfaceBuilder.excludeApplication(appContext.packageName)
        if (excludedPackages.isNotEmpty()) {
            interfaceBuilder.excludeApplications(excludedPackages)
        }

        // Peer の Endpoint を「<解決済みIP:元のポート番号>」に書き換える
        val updatedPeers = baseConfig.peers.map { peer ->
            val peerBuilder = Peer.Builder()
            peerBuilder.setPublicKey(peer.publicKey)
            peer.preSharedKey.ifPresent { peerBuilder.setPreSharedKey(it) }
            peerBuilder.addAllowedIps(peer.allowedIps)
            peer.persistentKeepalive.ifPresent { peerBuilder.setPersistentKeepalive(it) }

            peer.endpoint.ifPresent { oldEndpoint ->
                val port = oldEndpoint.port
                val newEndpointStr = if (resolvedIp.contains(":")) {
                    "[$resolvedIp]:$port"
                } else {
                    "$resolvedIp:$port"
                }
                peerBuilder.parseEndpoint(newEndpointStr)
            }
            peerBuilder.build()
        }

        val finalConfig = Config.Builder()
            .setInterface(interfaceBuilder.build())
            .addPeers(updatedPeers)
            .build()

        backend.setState(tunnel, Tunnel.State.UP, finalConfig)
        currentResolvedIp = resolvedIp
    }

    // VPN 切断処理
    suspend fun disconnect() {
        withContext(Dispatchers.IO) {
            backend.setState(tunnel, Tunnel.State.DOWN, null)
        }
    }

    // 現在のトンネルの最終ハンドシェイク経過秒数を返す（未接続なら -1）
    fun getSecondsSinceLastHandshake(): Long {
        if (tunnelState.value != Tunnel.State.UP) return -1L
        return try {
            val stats = backend.getStatistics(tunnel)
            var latestHandshakeMillis = 0L
            for (peerKey in stats.peers()) {
                val hs = stats.peer(peerKey)?.latestHandshakeEpochMillis ?: 0L
                if (hs > latestHandshakeMillis) {
                    latestHandshakeMillis = hs
                }
            }
            if (latestHandshakeMillis <= 0L) {
                999999L
            } else {
                (System.currentTimeMillis() - latestHandshakeMillis) / 1000L
            }
        } catch (_: Exception) {
            -1L
        }
    }
}






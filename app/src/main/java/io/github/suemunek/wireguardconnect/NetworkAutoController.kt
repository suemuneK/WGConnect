package io.github.suemunek.wireguardconnect

// VPn PAUSE
// Trusted Wi-Fi Dynamic Updates
// Tunnel change Dynamic Updates
// Excluded Apps Dynamic Updates
// Sequence Processing at Network Changing  :handleNetworkValidated()
// Common NetworkCallBack
// Monitoring
// WifiInfo & resolve DNS

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.wireguard.android.backend.Tunnel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetAddress
import kotlin.time.Duration.Companion.milliseconds

data class TrustedWifi(
    val ssid: String,
    val bssid: String
)

class NetworkAutoController(
    private  val context: Context,
    private val vpnManager: WireGuardManager,
    private var baseConfText: String,
    private var endpointDomain: String,
    private var trustedWifis: List<TrustedWifi>,
    private var excludedPackages: List<String> = emptyList()
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var debounceJob: Job? = null
    private var watchdogJob: Job? = null
    private var lastHandledSignature: String? = null

    var isAutoControlEnabled: Boolean = true

    @Volatile
    private var lastKnownWifiInfo: TrustedWifi? = null
    private var isPausedForCurrentNetwork: Boolean = false

    // 現在のネットワークでのみVPNを一時停止（回線が切り替わると自動解除される）
    fun pauseVpn() {
        Log.d("NetworkAuto", "現在のネットワークでVPNを一時停止（PAUSE）します")
        isPausedForCurrentNetwork = true
        VpnAppContainer.updateVpnPausedStatus(true)
        debounceJob?.cancel()
        scope.launch {
            vpnManager.disconnect()
        }
    }
    // 一時停止を手動解除して即時再評価する
    fun resumeVpn() {
        Log.d("NetworkAuto", "VPNの一時停止（PAUSE）を解除します")
        isPausedForCurrentNetwork = false
        VpnAppContainer.updateVpnPausedStatus(false)
        lastHandledSignature = null
        handleNetworkValidated()
    }

    // 安全なWi-Fiのリストを動的に更新
    fun updateTrustedWifis(newList: List<TrustedWifi>) {
        Log.d("NetworkAuto", "安全なWi-Fiリストを更新しました（件数: ${newList.size}）")
        this.trustedWifis = newList
        lastHandledSignature = null
        handleNetworkValidated()
    }

    // トンネル(config)変更時の処理
    fun updateConfig(newConfText: String, newEndpointDomain: String) {
        if (baseConfText == newConfText) return

        baseConfText = newConfText
        endpointDomain = newEndpointDomain
        lastHandledSignature = null
        vpnManager.clearOldIp()

        Log.d("NetworkAuto", "トンネル設定が更新されました。新しい設定で再評価します。")

        debounceJob?.cancel()
        debounceJob = scope.launch {
            if (vpnManager.tunnelState.value == Tunnel.State.UP) {
                Log.d("NetworkAuto", "トンネル切替のため既存接続を一時切断します")
                vpnManager.disconnect()
                delay(500.milliseconds)
            }
            handleNetworkValidated()
        }
    }

    // 除外アプリのリストを動的に更新
    fun updateExcludedPackages(newPackages: List<String>) {
        if (this.excludedPackages == newPackages) return
        this.excludedPackages = newPackages
        lastHandledSignature = null
        vpnManager.clearOldIp()

        Log.d("NetworkAuto", "除外アプリリストを更新しました（件数: ${newPackages.size}）")

        debounceJob?.cancel()
        debounceJob = scope.launch {
            if (vpnManager.tunnelState.value == Tunnel.State.UP) {
                vpnManager.disconnect()
                delay(500.milliseconds)
            }
            handleNetworkValidated()
        }
    }

    // ユーザー操作などによる強制再評価
    fun forceReevaluate() {
        Log.d("NetworkAuto", "ユーザー操作による強制再評価を実行します")
        isPausedForCurrentNetwork = false
        VpnAppContainer.updateVpnPausedStatus(false)
        lastHandledSignature = null
        vpnManager.clearOldIp()
        handleNetworkValidated()
    }

    // 1. 共通のネットワークコールバック処理
    private open inner class BaseNetworkCallback : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            super.onAvailable(network)
            handleNetworkValidated()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            handleNetworkValidated()
        }

        override fun onLost(network: Network) {
            lastKnownWifiInfo = null
            lastHandledSignature = null
            VpnAppContainer.updateCurrentConnectedWifi(null)
            VpnAppContainer.updateTrustedWifiStatus(false)
            handleNetworkLost()
        }
    }

    // 2. Android 12 (S) 以上なら位置情報取得フラグ付きで生成
    private val networkCallback: ConnectivityManager.NetworkCallback =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                private val delegate = BaseNetworkCallback()
                override fun onAvailable(network: Network) {
                    delegate.onAvailable(network)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities
                ) {
                    delegate.onCapabilitiesChanged(network, capabilities)
                }

                override fun onLost(network: Network) {
                    delegate.onLost(network)
                }
            }
        } else {
            BaseNetworkCallback()
        }

    // 3. OSバージョンに応じたWifiInfoの抽出
    private fun extractWifiInfo(capabilities: NetworkCapabilities): TrustedWifi? {
        val wifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            capabilities.transportInfo as? WifiInfo
        } else {
            @Suppress("DEPRECATION")
            wifiManager.connectionInfo
        }
        return wifiInfo.toTrustedWifiOrNull()
    }
    // 監視の開始
    fun startMonitoring() {
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()
        connectivityManager.registerNetworkCallback(request, networkCallback)

        if (!hasActivePhysicalNetwork()) {
            setDisconnectedState()
        } else {
            handleNetworkValidated()
        }

        // 60→17秒ごとにハンドシェイク停滞およびネットワーク状態のズレを自動監視
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(17_000.milliseconds)
                if (!isAutoControlEnabled) continue

                // 1. 現在の実際の物理回線と、最後に処理した署名(Signature)にズレがないか点検
                val latestCaps = findActivePhysicalCapabilities()
                val actualSignature = when {
                    latestCaps == null -> "NONE"
                    latestCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                        val w = extractWifiInfo(latestCaps) ?: getFallbackWifiInfo()
                        "WIFI:${w?.ssid}:${w?.bssid}"
                    }
                    latestCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
                    else -> "NONE"
                }

                if (actualSignature != "NONE" && actualSignature != lastHandledSignature) {
                    Log.w("NetworkAuto", "定期監視でネットワーク状態のズレを検知 ($lastHandledSignature -> $actualSignature)。再評価します。")
                    handleNetworkValidated()
                    continue
                }

                // 2. VPNがUPなのにハンドシェイクが180秒以上途絶えていたら強制再接続
                if (vpnManager.tunnelState.value == Tunnel.State.UP) {
                    val elapsedSec = vpnManager.getSecondsSinceLastHandshake()
                    if (elapsedSec > 180L) {
                        Log.w("NetworkAuto", "ハンドシェイクが${elapsedSec}秒間途絶えています（スリープ復帰/NAT切れ検知）。強制再接続します。")
                        lastHandledSignature = null
                        vpnManager.clearOldIp()
                        vpnManager.disconnect()
                        delay(800.milliseconds)
                        handleNetworkValidated()
                    }
                }
            }
        }
    }

    // 監視の終了
    fun stopMonitoring() {
        debounceJob?.cancel()
        watchdogJob?.cancel()
        isPausedForCurrentNetwork = false
        VpnAppContainer.updateVpnPausedStatus(false)
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
            lastHandledSignature = null
        } catch (_: Exception) {
        }
    }

    // 端末内の全ネットワークから一般インターネット用の物理回線（Wi-Fi または モバイル）を探す
    @Suppress("DEPRECATION")
    private fun findActivePhysicalCapabilities(): NetworkCapabilities? {
        for (net in connectivityManager.allNetworks) {
            val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            ) {
                return caps
            }
        }
        for (net in connectivityManager.allNetworks) {
            val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            ) {
                return caps
            }
        }
        return null
    }

    private fun hasActivePhysicalNetwork(): Boolean {
        return findActivePhysicalCapabilities() != null
    }

    private fun setDisconnectedState() {
        lastKnownWifiInfo = null
        lastHandledSignature = null
        VpnAppContainer.updateCurrentConnectedWifi(null)
        VpnAppContainer.updateTrustedWifiStatus(false)
        VpnAppContainer.updatePhysicalNetworkStatus(context.getString(R.string.net_status_disconnected)) // "接続回線無し"
        Log.d("NetworkAuto", "物理回線が見つかりません（接続回線無し）")
    }

    private fun handleNetworkLost() {
        if (!isAutoControlEnabled) return

        debounceJob?.cancel()
        debounceJob = scope.launch {
            VpnAppContainer.updatePhysicalNetworkStatus(context.getString(R.string.net_status_switching)) // "未接続 / 切り替え中"
            delay(1500.milliseconds)

            if (!hasActivePhysicalNetwork()) {
                setDisconnectedState()
            } else {
                // 別のWi-Fiやモバイル回線にすでに切り替わっている場合は必ず再評価する
                handleNetworkValidated()
            }
        }
    }
    // ネットワーク切り替え時の自動制御シーケンス
    private fun handleNetworkValidated() {
        if (!isAutoControlEnabled) return

        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(1500.milliseconds)

            val latestCaps = findActivePhysicalCapabilities()
            if (latestCaps == null) {
                setDisconnectedState()
                return@launch
            }

            val isWifi = latestCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val isCellular = latestCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)

            if (!isWifi && !isCellular) {
                if (!hasActivePhysicalNetwork()) {
                    setDisconnectedState()
                }
                return@launch
            }

            if (isWifi) {
                // その瞬間の latestCaps と WifiManager から必ず最新のSSID/BSSIDを取得する
                val currentWifi = extractWifiInfo(latestCaps) ?: getFallbackWifiInfo()
                lastKnownWifiInfo = currentWifi
                VpnAppContainer.updateCurrentConnectedWifi(currentWifi)

                val currentSignature = "WIFI:${currentWifi?.ssid}:${currentWifi?.bssid}"
                if (currentSignature == lastHandledSignature) {
                    return@launch
                }
                lastHandledSignature = currentSignature
                // ここまで到達した＝「前回と違う新しい回線（Signature）に切り替わった」タイミング！
                // そのため、前の回線で押されたPAUSE（一時停止）はここで自動的に解除する
                if (isPausedForCurrentNetwork) {
                    Log.d("NetworkAuto", "回線切り替えを検知したため、VPNの一時停止（PAUSE）を自動解除します")
                    isPausedForCurrentNetwork = false
                    VpnAppContainer.updateVpnPausedStatus(false)
                }


                val wifiLabel = if (currentWifi != null) "Wi-Fi (${currentWifi.ssid})" else "Wi-Fi"
                VpnAppContainer.updatePhysicalNetworkStatus(wifiLabel)
                Log.d("NetworkAuto", "アクティブWi-Fi確定: SSID=${currentWifi?.ssid}, BSSID=${currentWifi?.bssid}")

                val isTrusted = currentWifi != null && isTrustedLanWifi(currentWifi)
                VpnAppContainer.updateTrustedWifiStatus(isTrusted)

                if (isTrusted) {
                    Log.d("NetworkAuto", "信頼できるLAN内Wi-Fiを検知。VPNをOFFにします。")
                    vpnManager.disconnect()
                    return@launch
                }
            } else {
                val currentSignature = "CELLULAR"
                if (currentSignature == lastHandledSignature) {
                    return@launch
                }
                lastHandledSignature = currentSignature
                // ここまで到達した＝「前回と違う新しい回線（Signature）に切り替わった」タイミング！
                // そのため、前の回線で押されたPAUSE（一時停止）はここで自動的に解除する
                if (isPausedForCurrentNetwork) {
                    Log.d("NetworkAuto", "回線切り替えを検知したため、VPNの一時停止（PAUSE）を自動解除します")
                    isPausedForCurrentNetwork = false
                    VpnAppContainer.updateVpnPausedStatus(false)
                }


                VpnAppContainer.updateCurrentConnectedWifi(null)
                VpnAppContainer.updateTrustedWifiStatus(false)
                VpnAppContainer.updatePhysicalNetworkStatus(context.getString(R.string.net_status_cellular)) // "モバイルデータ通信"
            }

            // VPNがUPなのに180秒以上ハンドシェイクが死んでいたら、先に切断してDNSを通せるようにする
            if (vpnManager.tunnelState.value == Tunnel.State.UP && vpnManager.getSecondsSinceLastHandshake() > 180L) {
                Log.d("NetworkAuto", "死んだVPNソケットを解放してからDNS解決を行います")
                vpnManager.disconnect()
                vpnManager.clearOldIp()
                delay(500.milliseconds)
            }

            val resolvedIp = resolveDomainWithRetry(endpointDomain) ?: return@launch

            val oldIp = vpnManager.getOldIp()
            val isVpnDown = vpnManager.tunnelState.value != Tunnel.State.UP

            if (isVpnDown || resolvedIp != oldIp) {
                Log.d("NetworkAuto", "VPN接続/再接続を実行します (old=$oldIp -> new=$resolvedIp)")
                vpnManager.connectWithResolvedIp(
                    confText = baseConfText,
                    resolvedIp = resolvedIp,
                    excludedPackages = excludedPackages
                )
            } else {
                Log.d("NetworkAuto", "IP変更なし($resolvedIp)かつVPN接続中のため維持します")
            }
        }
    }

    private fun WifiInfo?.toTrustedWifiOrNull(): TrustedWifi? {
        val info = this ?: return null
        val rawSsid = info.ssid?.removeSurrounding("\"") ?: return null
        val rawBssid = info.bssid ?: return null

        if (rawSsid.isBlank() ||
            rawSsid.equals("<unknown ssid>", ignoreCase = true) ||
            rawBssid.isBlank() ||
            rawBssid == "02:00:00:00:00:00" ||
            rawBssid == "00:00:00:00:00:00"
        ) {
            return null
        }

        return TrustedWifi(ssid = rawSsid, bssid = rawBssid)
    }

    @Suppress("DEPRECATION")
    private fun getFallbackWifiInfo(): TrustedWifi? {
        return wifiManager.connectionInfo.toTrustedWifiOrNull()
    }

    private fun isTrustedLanWifi(current: TrustedWifi): Boolean {
        return trustedWifis.any { trusted ->
            trusted.ssid == current.ssid &&
                    trusted.bssid.equals(current.bssid, ignoreCase = true)
        }
    }

    private suspend fun resolveDomainWithRetry(domain: String, maxRetries: Int = 5): String? {
        if (domain.isBlank()) {
            Log.w("NetworkAuto", "Endpointのドメインが空のためDNS解決をスキップします")
            return null
        }
        val cleanDomain = domain
            .removePrefix("://")
            .substringAfter("://")
            .substringBefore(":")
            .trim()

        repeat(maxRetries) { attempt ->
            try {
                val address = InetAddress.getByName(cleanDomain)
                val ip = address.hostAddress
                if (!ip.isNullOrBlank()) {
                    return ip
                }
            } catch (e: Exception) {
                Log.d("NetworkAuto", "DNS解決リトライ (${attempt + 1}/$maxRetries) [$cleanDomain]: ${e.message}")
            }
            delay(2000.milliseconds)
        }
        return null
    }
}


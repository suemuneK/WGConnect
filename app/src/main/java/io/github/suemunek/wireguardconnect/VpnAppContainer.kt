package io.github.suemunek.wireguardconnect

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object VpnAppContainer {
    @Volatile
    private var vpnManagerInstance: WireGuardManager? = null

    @Volatile
    private var repositoryInstance: TunnelRepository? = null

    // 現在の物理回線状態（"Wi-Fi (SSID)", "モバイルデータ通信", "接続回線無し" など）
    private val _physicalNetworkStatus = MutableStateFlow("確認中...")
    val physicalNetworkStatus: StateFlow<String> = _physicalNetworkStatus.asStateFlow()

    // 信頼できるWi-Fiに接続中かどうか
    private val _isTrustedWifi = MutableStateFlow(false)
    val isTrustedWifi: StateFlow<Boolean> = _isTrustedWifi.asStateFlow()

    // 現在接続中のWi-Fiの詳細データ（SSID + BSSID）
    private val _currentConnectedWifi = MutableStateFlow<TrustedWifi?>(null)

    // VPNが一時停止（PAUSE）中かどうか
    private val _isVpnPaused = MutableStateFlow(false)
    val isVpnPaused: StateFlow<Boolean> = _isVpnPaused.asStateFlow()

    fun updateVpnPausedStatus(paused: Boolean) {
        _isVpnPaused.value = paused
    }
    val currentConnectedWifi: StateFlow<TrustedWifi?> = _currentConnectedWifi.asStateFlow()

    fun updateTrustedWifiStatus(isTrusted: Boolean) {
        _isTrustedWifi.value = isTrusted
    }

    fun updateCurrentConnectedWifi(wifi: TrustedWifi?) {
        _currentConnectedWifi.value = wifi
    }

    fun updatePhysicalNetworkStatus(status: String) {
        _physicalNetworkStatus.value = status
    }

    fun getVpnManager(context: Context): WireGuardManager {
        return vpnManagerInstance ?: synchronized(this) {
            vpnManagerInstance ?: WireGuardManager(context.applicationContext).also {
                vpnManagerInstance = it
            }
        }
    }

    fun getTunnelRepository(context: Context): TunnelRepository {
        return repositoryInstance ?: synchronized(this) {
            repositoryInstance ?: TunnelRepository(context.applicationContext).also {
                repositoryInstance = it
            }
        }
    }
}


package io.github.suemunek.wireguardconnect

// Tunnel config
// Trusted Wi-Fis
// Excluded Apps

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// 保存するトンネル設定のデータクラス
data class SavedTunnel(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val confText: String
)

class TunnelRepository(context: Context) {
    private val prefs = context.getSharedPreferences("wg_tunnels_prefs", Context.MODE_PRIVATE)

    private val _tunnels = MutableStateFlow<List<SavedTunnel>>(emptyList())
    val tunnels: StateFlow<List<SavedTunnel>> = _tunnels.asStateFlow()

    private val _selectedTunnelId = MutableStateFlow<String?>(null)
    val selectedTunnelId: StateFlow<String?> = _selectedTunnelId.asStateFlow()

    private val _trustedWifis = MutableStateFlow<List<TrustedWifi>>(emptyList())
    val trustedWifis: StateFlow<List<TrustedWifi>> = _trustedWifis.asStateFlow()

    private val _excludedPackages = MutableStateFlow<List<String>>(emptyList())
    val excludedPackages: StateFlow<List<String>> = _excludedPackages.asStateFlow()

    init {
        loadFromPrefs()
        loadTrustedWifisFromPrefs()
        loadExcludedPackagesFromPrefs()
    }

    // 安全なWi-Fi（SSID + BSSID）の管理-------------------------------------------------------------
    fun getTrustedWifis(): List<TrustedWifi> {
        return _trustedWifis.value
    }

    fun addTrustedWifi(wifi: TrustedWifi) {
        val exists = _trustedWifis.value.any {
            it.ssid == wifi.ssid && it.bssid.equals(wifi.bssid, ignoreCase = true)
        }
        if (exists) return

        val updated = _trustedWifis.value + wifi
        _trustedWifis.value = updated
        saveTrustedWifisToPrefs(updated)
    }

    fun deleteTrustedWifi(wifi: TrustedWifi) {
        val updated = _trustedWifis.value.filterNot {
            it.ssid == wifi.ssid && it.bssid.equals(wifi.bssid, ignoreCase = true)
        }
        _trustedWifis.value = updated
        saveTrustedWifisToPrefs(updated)
    }

    private fun saveTrustedWifisToPrefs(list: List<TrustedWifi>) {
        val jsonArray = JSONArray()
        list.forEach { item ->
            val obj = JSONObject().apply {
                put("ssid", item.ssid)
                put("bssid", item.bssid)
            }
            jsonArray.put(obj)
        }
        prefs.edit { putString("trusted_wifi_list", jsonArray.toString()) }
    }

    private fun loadTrustedWifisFromPrefs() {
        val jsonStr = prefs.getString("trusted_wifi_list", null) ?: return
        try {
            val jsonArray = JSONArray(jsonStr)
            val list = mutableListOf<TrustedWifi>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    TrustedWifi(
                        ssid = obj.getString("ssid"),
                        bssid = obj.getString("bssid")
                    )
                )
            }
            _trustedWifis.value = list
        } catch (_: Exception) {
        }
    }

    // トンネル設定の管理----------------------------------------------------------------------------
    fun getSelectedTunnel(): SavedTunnel? {
        val id = _selectedTunnelId.value
        return _tunnels.value.find { it.id == id } ?: _tunnels.value.firstOrNull()
    }

    fun selectTunnel(id: String) {
        _selectedTunnelId.value = id
        prefs.edit { putString("selected_id", id) }
    }

    fun addTunnel(name: String, confText: String) {
        val newTunnel = SavedTunnel(name = name.trim(), confText = confText.trim())
        val updated = _tunnels.value + newTunnel
        _tunnels.value = updated
        if (_selectedTunnelId.value == null) {
            selectTunnel(newTunnel.id)
        }
        saveToPrefs(updated)
    }

    fun deleteTunnel(id: String) {
        val updated = _tunnels.value.filterNot { it.id == id }
        _tunnels.value = updated
        if (_selectedTunnelId.value == id) {
            val nextId = updated.firstOrNull()?.id
            _selectedTunnelId.value = nextId
            prefs.edit { putString("selected_id", nextId) }
        }
        saveToPrefs(updated)
    }

    private fun saveToPrefs(list: List<SavedTunnel>) {
        val jsonArray = JSONArray()
        list.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("confText", item.confText)
            }
            jsonArray.put(obj)
        }
        prefs.edit { putString("tunnel_list", jsonArray.toString()) }
    }

    private fun loadFromPrefs() {
        val jsonStr = prefs.getString("tunnel_list", null) ?: return
        val savedSelectedId = prefs.getString("selected_id", null)
        try {
            val jsonArray = JSONArray(jsonStr)
            val list = mutableListOf<SavedTunnel>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    SavedTunnel(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        confText = obj.getString("confText")
                    )
                )
            }
            _tunnels.value = list
            _selectedTunnelId.value = savedSelectedId ?: list.firstOrNull()?.id
        } catch (_: Exception) {
        }
    }

    // スプリットトンネリング（除外アプリ）の管理--------------------------------------------------------
    fun getExcludedPackages(): List<String> {
        return _excludedPackages.value
    }

    fun saveExcludedPackages(packages: List<String>) {
        val distinctList = packages.distinct()
        _excludedPackages.value = distinctList
        prefs.edit { putStringSet("excluded_packages_set", distinctList.toSet()) }
    }

    private fun loadExcludedPackagesFromPrefs() {
        val savedSet = prefs.getStringSet("excluded_packages_set", null) ?: return
        _excludedPackages.value = savedSet.toList()
    }
}


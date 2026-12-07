package io.github.suemunek.wireguardconnect

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnScreen(
    vpnManager: WireGuardManager,
    onConnectClick: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { VpnAppContainer.getTunnelRepository(context) }

    val tunnelState by vpnManager.tunnelState.collectAsState()
    val stats by vpnManager.statisticsFlow.collectAsState(initial = TunnelStats())
    val physicalNetwork by VpnAppContainer.physicalNetworkStatus.collectAsState()
    val isTrustedWifi by VpnAppContainer.isTrustedWifi.collectAsState()
    val isVpnPaused by VpnAppContainer.isVpnPaused.collectAsState()
    val tunnels by repo.tunnels.collectAsState()
    val selectedId by repo.selectedTunnelId.collectAsState()
    val isConnected = tunnelState == Tunnel.State.UP
    val scope = rememberCoroutineScope()

    val currentWifi by VpnAppContainer.currentConnectedWifi.collectAsState()
    val trustedWifis by repo.trustedWifis.collectAsState()
    var showTrustedWifiDialog by remember { mutableStateOf(false) }
    val excludedPackages by repo.excludedPackages.collectAsState()
    var showExcludedAppsDialog by remember { mutableStateOf(false) }
    var isButtonBusy by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showBatteryOptimizationDialog by remember { mutableStateOf(false) }

    // アプリ起動時にバッテリー最適化の対象外（制限なし）になっているか確認
    LaunchedEffect(Unit) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!powerManager.isIgnoringBatteryOptimizations(context.packageName)) {
            // val packageUri = "package:${context.packageName}".toUri()
            showBatteryOptimizationDialog = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                },
                windowInsets = WindowInsets.statusBars,
                actions = {
                    Button(
                        onClick = { showAddDialog = true },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .height(44.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF46B9ED),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.add_tunnel_btn),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.add_tunnel_desc),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        val cellularLabel = stringResource(R.string.net_status_cellular)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 物理ネットワーク状態＆VPNステータスカード
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF15202B),
                        contentColor = Color(0xFFE0E6ED)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val dynamicPhysicalColor = when {
                            physicalNetwork.startsWith("Wi-Fi") && isTrustedWifi -> Color(0xFF55CD8C)
                            physicalNetwork.startsWith("Wi-Fi") -> Color(0xFFFFB74D)
                            physicalNetwork == cellularLabel -> Color(0xFFFFFF50)
                            else -> Color(0xFFAAC1CC)
                        }
                        Text(
                            text = stringResource(R.string.physical_network_label, physicalNetwork),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = dynamicPhysicalColor
                        )

                        Text(
                            text = when {
                                isConnected -> stringResource(R.string.vpn_status_connected)
                                isVpnPaused -> stringResource(R.string.vpn_status_paused)
                                isTrustedWifi -> stringResource( R.string.vpn_status_trusted)
                                else -> stringResource(R.string.vpn_status_disconnected)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                isConnected -> Color(0xFF4FC3F7)
                                isVpnPaused -> Color(0xFFFFD54F)
                                isTrustedWifi -> Color(0xFF55CD8C)
                                else -> Color(0xFFFF8A80)
                            }
                        )

                        // 安全なWi-Fi登録
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val wifi = currentWifi
                            if (wifi != null && !isTrustedWifi) {
                                val wifiTrustedMsg = stringResource(R.string.toast_wifi_trusted, wifi.ssid)
                                Button(
                                    onClick = {
                                        repo.addTrustedWifi(wifi)
                                        VpnAppContainer.updateTrustedWifiStatus(true)
                                        VpnAutoMonitorService.reloadConfig(context)
                                        Toast.makeText(
                                            context,
                                            wifiTrustedMsg,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },

                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF0F7151),
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.btn_trust_this_wifi),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            // 安全Wi-Fi一覧ボタン
                            Button(
                                onClick = { showTrustedWifiDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF0F5A46),
                                    contentColor = Color(0xFFE0F7FA)
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.btn_trusted_wifi_list, trustedWifis.size),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        // 受信　送信　ハンドシェイク最終時刻、経過時間
                        if (isConnected) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = Color(0xFF2D3E50)
                            )
                            Text(
                                text = stringResource(R.string.stats_rx, formatBytes(stats.rxBytes)),
                                color = Color(0xFFE0E6ED)
                            )
                            Text(
                                text = stringResource(R.string.stats_tx, formatBytes(stats.txBytes)),
                                color = Color(0xFFE0E6ED)
                            )
                            Text(
                                text = stringResource(
                                    R.string.stats_last_handshake,
                                    formatHandshakeTime(stats.latestHandshakeMillis)
                                    // formatHandshakeTime(context, stats.latestHandshakeMillis)
                                ),
                                color = Color(0xFFE0E6ED)
                            )
                            Text(
                                text = stringResource(
                                    R.string.stats_handshake_elapsed,
                                    formatElapsedHandshakeTime(stats.elapsedHandshakeMillis)
                                    // formatElapsedHandshakeTime(context, stats.elapsedHandshakeMillis)
                                ),
                                color = Color(0xFFE0E6ED)
                            )
                        }
                    }
                }
            }

            // 2-A. 接続・切断ボタン
            item {
                val recheckingMsg = stringResource(R.string.toast_rechecking_network)
                Button(
                    onClick = {
                        if (isButtonBusy) return@Button
                        isButtonBusy = true
                        scope.launch {
                            try {
                                if (isConnected) {
                                    VpnAutoMonitorService.stop(context)
                                    withTimeoutOrNull(5000.milliseconds) {
                                        vpnManager.disconnect()
                                    }
                                } else if (VpnAutoMonitorService.isRunning) {
                                    Toast.makeText(
                                        context,
                                        recheckingMsg,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    VpnAutoMonitorService.reloadConfig(context)
                                } else {
                                    onConnectClick()
                                }
                            } finally {
                                delay(500.milliseconds)
                                isButtonBusy = false
                            }
                        }
                    },
                    enabled = !isButtonBusy && (isConnected || tunnels.isNotEmpty()),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = when {
                            isButtonBusy -> stringResource(R.string.btn_processing)
                            isConnected -> stringResource(R.string.btn_disconnect_stop)
                            tunnels.isEmpty() -> stringResource(R.string.btn_add_tunnel_first)
                            VpnAutoMonitorService.isRunning -> stringResource(R.string.btn_reconnect_recheck)
                            else -> stringResource(R.string.btn_start_auto_monitor)
                        }
                    )
                }
            }

            // 2-B. 一時停止（PAUSE）/ 再開ボタン
            if (VpnAutoMonitorService.isRunning && !isTrustedWifi && (isConnected || isVpnPaused)) {
                item {
                    Button(
                        onClick = {
                            if (isVpnPaused) {
                                VpnAutoMonitorService.resume(context)
                            } else {
                                VpnAutoMonitorService.pause(context)
                            }
                        },
                        enabled = !isButtonBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isVpnPaused) Color(0xFF054E63) else Color(0xFF233C78),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isVpnPaused) {
                                stringResource(R.string.btn_resume_vpn)
                            } else {
                                stringResource(R.string.btn_pause_vpn)
                            },
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            // 除外アプリ選択ダイアログを開くボタン
            item {
                Button(
                    onClick = { showExcludedAppsDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF455A64),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.btn_excluded_apps, excludedPackages.size), // 除外アプリ
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 3. 登録済みトンネル一覧
            if (tunnels.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .clickable { showAddDialog = true },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.no_tunnels_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.no_tunnels_desc),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            } else {
                item {
                    Text(
                        text = stringResource(R.string.registered_tunnels_header),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(tunnels, key = { it.id }) { item ->
                    val isSelected = item.id == selectedId
                    val switchedMsg = stringResource(R.string.toast_tunnel_switched, item.name)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (item.id != selectedId) {
                                    repo.selectTunnel(item.id)
                                    VpnAutoMonitorService.reloadConfig(context)
                                    Toast.makeText(
                                        context,
                                        switchedMsg,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                if (isSelected) {
                                    Text(
                                        text = stringResource(R.string.tunnel_selected),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (tunnels.size > 1) {
                                IconButton(onClick = { repo.deleteTunnel(item.id) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.delete_desc)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 登録済みの安全なWi-Fiの管理ダイアログ
    if (showTrustedWifiDialog) {
        AlertDialog(
            onDismissRequest = { showTrustedWifiDialog = false },
            title = { Text(stringResource(R.string.trusted_wifi_dialog_title)) },
            text = {
                if (trustedWifis.isEmpty()) {
                    Text(stringResource(R.string.trusted_wifi_empty))
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(trustedWifis) { wifi ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = wifi.ssid, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "BSSID: ${wifi.bssid}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    repo.deleteTrustedWifi(wifi)
                                    VpnAutoMonitorService.reloadConfig(context)
                                }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.delete_desc)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTrustedWifiDialog = false }) {
                    Text(stringResource(R.string.btn_close))
                }
            }
        )
    }

    if (showAddDialog) {
        AddTunnelDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { name, confText ->
                repo.addTunnel(name, confText)
                showAddDialog = false
                if (!isConnected && !VpnAutoMonitorService.isRunning) {
                    onConnectClick()
                }
            }
        )
    }

    // アプリ一覧選択ダイアログ
    if (showExcludedAppsDialog) {
        val excludedSavedTemplate = stringResource(R.string.toast_excluded_saved)
        ExcludedAppsDialog(
            initialSelectedPackages = excludedPackages,
            onDismiss = { showExcludedAppsDialog = false },
            onSave = { selectedList ->
                repo.saveExcludedPackages(selectedList)
                VpnAutoMonitorService.reloadConfig(context)
                showExcludedAppsDialog = false
                Toast.makeText(
                    context,
                    String.format(excludedSavedTemplate, selectedList.size),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }


    // バッテリー最適化の解除案内ダイアログ（Playストアポリシー準拠）
    if (showBatteryOptimizationDialog) {
        AlertDialog(
            onDismissRequest = { showBatteryOptimizationDialog = false },
            title = { Text(stringResource(R.string.battery_dialog_title)) },
            text = {
                Text(stringResource(R.string.battery_dialog_text))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatteryOptimizationDialog = false
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = "package:${context.packageName}".toUri()
                        }
                        context.startActivity(intent)
                    }
                ) {
                    Text(stringResource(R.string.btn_open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatteryOptimizationDialog = false }) {
                    Text(stringResource(R.string.btn_later))
                }
            }
        )
    }
}

// トンネル追加ダイアログ本体
private data class ParsedWgFields(
    val privateKey: String = "",
    val address: String = "",
    val dns: String = "",
    val mtu: String = "",
    val publicKey: String = "",
    val presharedKey: String = "",
    val endpoint: String = "",
    val allowedIps: String = "0.0.0.0/0, ::/0",
    val persistentKeepalive: String = "25"
)

private fun parseWireGuardConfFields(rawText: String): ParsedWgFields {
    var section = ""
    var privateKey = ""
    var address = ""
    var dns = ""
    var mtu = ""
    var publicKey = ""
    var presharedKey = ""
    var endpoint = ""
    var allowedIps = ""
    var persistentKeepalive = ""

    rawText.lines().forEach { rawLine ->
        val line = rawLine.substringBefore("#").trim()
        if (line.isEmpty()) return@forEach
        if (line.startsWith("[") && line.endsWith("]")) {
            section = line.lowercase()
            return@forEach
        }
        val eqIndex = line.indexOf('=')
        if (eqIndex <= 0) return@forEach
        val key = line.substring(0, eqIndex).trim().lowercase()
        val value = line.substring(eqIndex + 1).trim()

        when (section) {
            "[interface]" -> when (key) {
                "privatekey" -> privateKey = value
                "address" -> address = value
                "dns" -> dns = value
                "mtu" -> mtu = value
            }
            "[peer]" -> when (key) {
                "publickey" -> publicKey = value
                "presharedkey" -> presharedKey = value
                "endpoint" -> endpoint = value
                "allowedips" -> allowedIps = value
                "persistentkeepalive" -> persistentKeepalive = value
            }
        }
    }

    return ParsedWgFields(
        privateKey = privateKey,
        address = address,
        dns = dns,
        mtu = mtu,
        publicKey = publicKey,
        presharedKey = presharedKey,
        endpoint = endpoint,
        allowedIps = allowedIps.ifBlank { "0.0.0.0/0, ::/0" },
        persistentKeepalive = persistentKeepalive
    )
}

@Composable
fun AddTunnelDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }

    // [Interface] 項目（不変のセクション・キー名はアプリ側で固定管理）
    var privateKey by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var dns by remember { mutableStateOf("") }
    var mtu by remember { mutableStateOf("") }

    // [Peer] 項目
    var publicKey by remember { mutableStateOf("") }
    var presharedKey by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var allowedIps by remember { mutableStateOf("0.0.0.0/0, ::/0") }
    var persistentKeepalive by remember { mutableStateOf("25") }

    // 一括テキスト貼り付け用の補助欄
    var showRawPasteBox by remember { mutableStateOf(false) }
    var rawPasteText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val defaultNewTunnelName = stringResource(R.string.default_new_tunnel_name)
    val errorFileReadTemplate = stringResource(R.string.error_file_read)

    fun applyParsedConf(content: String) {
        val parsed = parseWireGuardConfFields(content)
        if (parsed.privateKey.isNotBlank()) privateKey = parsed.privateKey
        if (parsed.address.isNotBlank()) address = parsed.address
        if (parsed.dns.isNotBlank()) dns = parsed.dns
        if (parsed.mtu.isNotBlank()) mtu = parsed.mtu
        if (parsed.publicKey.isNotBlank()) publicKey = parsed.publicKey
        if (parsed.presharedKey.isNotBlank()) presharedKey = parsed.presharedKey
        if (parsed.endpoint.isNotBlank()) endpoint = parsed.endpoint
        if (parsed.allowedIps.isNotBlank()) allowedIps = parsed.allowedIps
        if (parsed.persistentKeepalive.isNotBlank()) persistentKeepalive = parsed.persistentKeepalive
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val content = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                applyParsedConf(content)
                if (name.isBlank()) {
                    val fileName = uri.lastPathSegment?.substringAfterLast("/") ?: defaultNewTunnelName
                    name = fileName.removeSuffix(".conf")
                }
                errorMsg = null
            } catch (e: Exception) {
                errorMsg = String.format(errorFileReadTemplate, e.message ?: "")
            }
        }
    }
    // トンネルの登録・追加
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.add_tunnel_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 上部スクロール領域（入力フォーム全体）
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 読み込み・貼り付け補助ボタン行
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_load_conf),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        OutlinedButton(
                            onClick = { showRawPasteBox = !showRawPasteBox },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (showRawPasteBox) {
                                    stringResource(R.string.btn_close_paste)
                                } else {
                                    stringResource(R.string.btn_paste_raw)
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (showRawPasteBox) {
                        OutlinedTextField(
                            value = rawPasteText,
                            onValueChange = { rawPasteText = it },
                            label = { Text(stringResource(R.string.label_paste_conf)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                        )
                        Button(
                            onClick = {
                                applyParsedConf(rawPasteText)
                                showRawPasteBox = false
                                errorMsg = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.btn_auto_fill_fields))
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.label_tunnel_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // 固定セクション1: [Interface]
                    HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                    Text(
                        text = stringResource(R.string.section_interface),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    OutlinedTextField(
                        value = privateKey,
                        onValueChange = { privateKey = it },
                        label = { Text(stringResource(R.string.label_private_key)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(stringResource(R.string.label_address)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = dns,
                        onValueChange = { dns = it },
                        label = { Text(stringResource(R.string.label_dns)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = mtu,
                        onValueChange = { mtu = it },
                        label = { Text(stringResource(R.string.label_mtu)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    // 固定セクション2: [Peer]
                    HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                    Text(
                        text = stringResource(R.string.section_peer),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    OutlinedTextField(
                        value = publicKey,
                        onValueChange = { publicKey = it },
                        label = { Text(stringResource(R.string.label_public_key)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = presharedKey,
                        onValueChange = { presharedKey = it },
                        label = { Text(stringResource(R.string.label_preshared_key)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        label = { Text(stringResource(R.string.label_endpoint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = allowedIps,
                        onValueChange = { allowedIps = it },
                        label = { Text(stringResource(R.string.label_allowed_ips)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = persistentKeepalive,
                        onValueChange = { persistentKeepalive = it },
                        label = { Text(stringResource(R.string.label_keepalive)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (errorMsg != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 下部固定のボタン行（キャンセル・保存）
                val errEmptyName = stringResource(R.string.error_empty_tunnel_name)
                val errMissingFields = stringResource(R.string.error_missing_required_fields)
                val errInvalidFormatTemplate = stringResource(R.string.error_invalid_conf_format)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isBlank()) {
                                errorMsg = errEmptyName
                                return@Button
                            }
                            if (privateKey.isBlank() || address.isBlank() || publicKey.isBlank() || endpoint.isBlank() || allowedIps.isBlank()) {
                                errorMsg = errMissingFields
                                return@Button
                            }

                            val builtConf = buildString {
                                appendLine("[Interface]")
                                appendLine("PrivateKey = ${privateKey.trim()}")
                                appendLine("Address = ${address.trim()}")
                                if (dns.isNotBlank()) appendLine("DNS = ${dns.trim()}")
                                if (mtu.isNotBlank()) appendLine("MTU = ${mtu.trim()}")
                                appendLine()
                                appendLine("[Peer]")
                                appendLine("PublicKey = ${publicKey.trim()}")
                                if (presharedKey.isNotBlank()) appendLine("PresharedKey = ${presharedKey.trim()}")
                                appendLine("Endpoint = ${endpoint.trim()}")
                                appendLine("AllowedIPs = ${allowedIps.trim()}")
                                if (persistentKeepalive.isNotBlank()) {
                                    appendLine("PersistentKeepalive = ${persistentKeepalive.trim()}")
                                }
                            }.trim()

                            try {
                                Config.parse(BufferedReader(StringReader(builtConf)))
                                onAdd(name.trim(), builtConf)
                            } catch (e: Exception) {
                                errorMsg = String.format(errInvalidFormatTemplate, e.message ?: "")
                            }
                        }
                    ) {
                        Text(stringResource(R.string.btn_save))
                    }
                }
            }
        }
    }
}

// アプリ一覧選択ダイアログ本体
@Composable
fun ExcludedAppsDialog(
    initialSelectedPackages: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit
) {
    val context = LocalContext.current
    var appList by remember { mutableStateOf<List<AppInfoItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedSet by remember { mutableStateOf(initialSelectedPackages.toSet()) }

    LaunchedEffect(Unit) {
        val initialSet = initialSelectedPackages.toSet()
        val loadedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            packages
                .filter { appInfo ->
                    appInfo.packageName != context.packageName &&
                            pm.getLaunchIntentForPackage(appInfo.packageName) != null
                }
                .map { appInfo ->
                    AppInfoItem(
                        appName = pm.getApplicationLabel(appInfo).toString(),
                        packageName = appInfo.packageName,
                        icon = pm.getApplicationIcon(appInfo)
                    )
                }
                .sortedWith(
                    compareByDescending<AppInfoItem> { initialSet.contains(it.packageName) }
                        .thenBy { it.appName.lowercase() }
                )
        }
        appList = loadedApps
        isLoading = false
    }

    val filteredApps = remember(appList, searchQuery) {
        if (searchQuery.isBlank()) {
            appList
        } else {
            appList.filter {
                it.appName.contains(searchQuery, ignoreCase = true) ||
                        it.packageName.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.excluded_apps_title)) },  // title = { Text("VPN除外アプリの選択") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.excluded_apps_desc_text), //"チェックを入れたアプリはVPNを通らず通常の回線で通信します。",
                    style = MaterialTheme.typography.bodySmall
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label =  { Text(stringResource(R.string.label_search_apps)) }, // { Text("アプリ名・パッケージ名で検索") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            val isChecked = selectedSet.contains(app.packageName)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedSet = if (isChecked) {
                                            selectedSet - app.packageName
                                        } else {
                                            selectedSet + app.packageName
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedSet = if (checked) {
                                            selectedSet + app.packageName
                                        } else {
                                            selectedSet - app.packageName
                                        }
                                    }
                                )
                                val bitmap = remember(app.packageName) {
                                    app.icon.toBitmap(width = 72, height = 72).asImageBitmap()
                                }
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .padding(end = 8.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.appName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isChecked) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(selectedSet.toList()) }) {
                Text(stringResource(R.string.btn_save)) // Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel)) // Text("キャンセル")
            }
        }
    )
}

// バイト数を B / KB / MB / GB に変換する関数
private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.2f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

// エポックミリ秒を「時:分:秒」に変換する関数
@Composable
private fun formatHandshakeTime(epochMillis: Long): String {
    if (epochMillis <= 0L) return stringResource(R.string.handshake_pending)
    val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    return sdf.format(Date(epochMillis))
}

// 経過時間用フォーマット関数
@Composable
private fun formatElapsedHandshakeTime(elapsedMillis: Long): String {
    if (elapsedMillis <= 0L) return stringResource(R.string.handshake_pending)

    val totalSeconds = elapsedMillis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60

    return when {
        hours > 0 -> stringResource(R.string.elapsed_hms, hours, minutes, seconds)
        minutes > 0 -> stringResource(R.string.elapsed_ms, minutes, seconds)
        else -> stringResource(R.string.elapsed_s, seconds)
    }
}

/*private fun formatHandshakeTime(epochMillis: Long): String {
    if (epochMillis <= 0L) return "未確立 (待機中)"
    val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    return sdf.format(Date(epochMillis))
}

// 経過時間用フォーマット関数
private fun formatElapsedHandshakeTime(elapsedMillis: Long): String {
    if (elapsedMillis <= 0L) return "未確立 (待機中)"

    val totalSeconds = elapsedMillis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60

    return when {
        hours > 0 -> "${hours}時間 ${minutes}分 ${seconds}秒"
        minutes > 0 -> "${minutes}分 ${seconds}秒"
        else -> "${seconds}秒"
    }
}*/

data class AppInfoItem(
    val appName: String,
    val packageName: String,
    val icon: Drawable
)



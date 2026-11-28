package io.github.suemunek.wireguardconnect

import android.Manifest
import android.graphics.Color
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {
    // 画面が再描画されてもインスタンスが維持されるように初期化
    private val vpnManager by lazy { VpnAppContainer.getVpnManager(this) }

    // 1. VPN許可ダイアログの結果ランチャー
    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            VpnAutoMonitorService.start(this)
        }
    }

    // 2. 位置情報・通知権限の結果ランチャー
    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // 位置情報・通知のダイアログ完了後、VPN権限を確認して監視サービスを起動
        checkVpnPermissionAndStartService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT
            )
        )

        // 起動時の権限チェック開始
        requestRequiredPermissions()

        setContent {
            _root_ide_package_.io.github.suemunek.wireguardconnect.theme.WGconnectTheme {
                VpnScreen(
                    vpnManager = vpnManager,
                    onConnectClick = {
                        checkVpnPermissionAndStartService()
                    }
                )
            }
        }
    }

    private fun requestRequiredPermissions() {
        val permissions = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()

        runtimePermissionLauncher.launch(permissions)
    }

    private fun checkVpnPermissionAndStartService() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            // すでにVPN許可済みならそのまま監視サービスを開始
            VpnAutoMonitorService.start(this)
        }
    }
}
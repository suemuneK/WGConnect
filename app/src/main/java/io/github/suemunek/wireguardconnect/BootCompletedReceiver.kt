package io.github.suemunek.wireguardconnect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.UserManager
import android.util.Log

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_USER_UNLOCKED
        ) {
            return
        }

        // 1. 端末再起動直後でまだ画面ロックが解除されていない場合は、
        // 暗号化ストレージにアクセスするとクラッシュするためスキップし、ACTION_USER_UNLOCKED を待つ
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        if (userManager != null && !userManager.isUserUnlocked) {
            Log.d("BootReceiver", "画面ロック未解除のため待機します: $action")
            return
        }

        try {
            val appContext = context.applicationContext
            Log.d("BootReceiver", "端末再起動・ロック解除またはアプリ更新を検知しました: $action")

            // 2. リポジトリにトンネル設定が存在するか確認
            val repo = VpnAppContainer.getTunnelRepository(appContext)
            val activeConf = repo.getSelectedTunnel()?.confText
            if (activeConf.isNullOrBlank()) {
                Log.d("BootReceiver", "トンネル設定がないため自動起動をスキップします")
                return
            }

            // 3. VPNのシステム利用許可がすでに与えられているか確認（nullなら許可済み）
            val prepareIntent = VpnService.prepare(appContext)
            if (prepareIntent != null) {
                Log.d("BootReceiver", "VPNシステム権限が未許可のため自動起動をスキップします")
                return
            }

            // 4. すでに監視サービスが稼働中なら二重起動しない
            if (VpnAutoMonitorService.isRunning) {
                Log.d("BootReceiver", "すでに監視サービスが稼働中のためスキップします")
                return
            }

            // 5. 条件を満たしていれば監視サービスをフォアグラウンド起動する
            VpnAutoMonitorService.start(appContext)
        } catch (e: Exception) {
            // Android 14+ のバックグラウンド起動制限等で例外が出てもアプリをクラッシュさせない
            Log.e("BootReceiver", "自動起動処理中に例外が発生しました ($action): ${e.message}", e)
        }
    }
}


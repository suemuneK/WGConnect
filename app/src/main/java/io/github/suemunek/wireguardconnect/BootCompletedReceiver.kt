package io.github.suemunek.wireguardconnect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.util.Log

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Log.d("BootReceiver", "端末再起動またはアプリ更新を検知しました: $action")

            // 1. リポジトリにトンネル設定が存在するか確認
            val repo = VpnAppContainer.getTunnelRepository(context)
            val activeConf = repo.getSelectedTunnel()?.confText
            if (activeConf.isNullOrBlank()) {
                Log.d("BootReceiver", "トンネル設定がないため自動起動をスキップします")
                return
            }

            // 2. VPNのシステム利用許可がすでに与えられているか確認（nullなら許可済み）
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                Log.d("BootReceiver", "VPNシステム権限が未許可のため自動起動をスキップします")
                return
            }

            // 3. 条件を満たしていれば監視サービスをフォアグラウンド起動する
            VpnAutoMonitorService.start(context)
        }
    }
}

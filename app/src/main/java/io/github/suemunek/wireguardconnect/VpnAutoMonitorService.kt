package io.github.suemunek.wireguardconnect

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.wireguard.config.Config
import java.io.BufferedReader
import java.io.StringReader

class VpnAutoMonitorService : android.app.Service() {

    private var autoController: NetworkAutoController? = null

    companion object {
        private const val CHANNEL_ID = "vpn_auto_monitor_channel"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "ACTION_START_MONITOR"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_RELOAD = "ACTION_RELOAD"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_RESUME = "ACTION_RESUME"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, VpnAutoMonitorService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, VpnAutoMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun reloadConfig(context: Context) {
            if (isRunning) {
                val intent = Intent(context, VpnAutoMonitorService::class.java).apply {
                    action = ACTION_RELOAD
                }
                context.startService(intent)
            }
        }

        fun pause(context: Context) {
            if (isRunning) {
                val intent = Intent(context, VpnAutoMonitorService::class.java).apply {
                    action = ACTION_PAUSE
                }
                context.startService(intent)
            }
        }

        fun resume(context: Context) {
            if (isRunning) {
                val intent = Intent(context, VpnAutoMonitorService::class.java).apply {
                    action = ACTION_RESUME
                }
                context.startService(intent)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initialNotification = buildNotification(getString(R.string.notif_preparing))
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    initialNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, initialNotification)
            }
        } catch (e: Exception) {
            // Android 14+ で再起動直後などのバックグラウンド起動制限に該当した場合は
            // アプリをクラッシュさせずに静かに終了する（ロック解除やアプリ起動時に再試行される）
            isRunning = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            isRunning = false
            autoController?.stopMonitoring()
            autoController = null
            resetAppContainerUiState()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val repo = VpnAppContainer.getTunnelRepository(this)
        val activeConf = repo.getSelectedTunnel()?.confText

        if (activeConf.isNullOrBlank()) {
            isRunning = false
            VpnAppContainer.updatePhysicalNetworkStatus(getString(R.string.net_status_no_tunnel))
            Toast.makeText(this, getString(R.string.toast_no_vpn_config), Toast.LENGTH_LONG).show()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        isRunning = true
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        val extractedDomain = extractEndpointHost(activeConf)
        if (autoController == null) {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(getString(R.string.notif_monitoring)))
            val vpnManager = VpnAppContainer.getVpnManager(this)
            autoController = NetworkAutoController(
                context = this,
                vpnManager = vpnManager,
                baseConfText = activeConf,
                endpointDomain = extractedDomain,
                trustedWifis = repo.getTrustedWifis(),
                excludedPackages = repo.getExcludedPackages()
            ).apply {
                isAutoControlEnabled = true
                startMonitoring()
            }
        } else {
            when (intent?.action) {
                ACTION_PAUSE -> {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(getString(R.string.notif_paused)))
                    autoController?.pauseVpn()
                }
                ACTION_RESUME -> {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(getString(R.string.notif_monitoring)))
                    autoController?.resumeVpn()
                }
                ACTION_RELOAD -> {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(getString(R.string.notif_monitoring)))
                    autoController?.apply {
                        updateTrustedWifis(repo.getTrustedWifis())
                        updateExcludedPackages(repo.getExcludedPackages())
                        updateConfig(
                            newConfText = activeConf,
                            newEndpointDomain = extractedDomain
                        )
                        forceReevaluate()
                    }
                }
                else -> {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(getString(R.string.notif_monitoring)))
                }
            }
        }

        return START_STICKY
    }

    private fun resetAppContainerUiState() {
        VpnAppContainer.updateCurrentConnectedWifi(null)
        VpnAppContainer.updateTrustedWifiStatus(false)
        VpnAppContainer.updateVpnPausedStatus(false)
        VpnAppContainer.updatePhysicalNetworkStatus(getString(R.string.net_status_stopped))
    }

    private fun extractEndpointHost(confText: String): String {
        return try {
            val parsedConfig = Config.parse(BufferedReader(StringReader(confText)))
            parsedConfig.peers.firstOrNull()
                ?.endpoint?.orElse(null)
                ?.host ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    override fun onDestroy() {
        isRunning = false
        autoController?.stopMonitoring()
        autoController = null
        resetAppContainerUiState()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }
}

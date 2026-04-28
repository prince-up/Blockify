package com.example.blockify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlin.concurrent.thread

class MyVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var vpnThread: Thread? = null
    private var monitorThread: Thread? = null
    
    companion object {
        var isRunning = false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        startMyForeground()
        setupVpnInterface()
        return START_STICKY
    }

    private fun setupVpnInterface() {
        try {
            vpnInterface?.close()
            vpnInterface = null
            
            val prefs = getSharedPreferences("BlockifyPrefs", Context.MODE_PRIVATE)
            val blockedApps = prefs.getStringSet("blocked_packages", emptySet()) ?: emptySet()
            
            if (blockedApps.isNotEmpty()) {
                val builder = Builder()
                    .setSession("Blockify Protection")
                    .addAddress("10.0.0.2", 24)
                    .addRoute("0.0.0.0", 0)
                    .setMtu(1500)
                    // 🔥 CRITICAL FIX: Allow all other apps to bypass this VPN
                    .allowBypass()

                var addedAny = false
                for (pkg in blockedApps) {
                    try { 
                        // 🔥 Selective: Only intercept the specific blocked apps
                        builder.addAllowedApplication(pkg)
                        addedAny = true
                    } catch (e: Exception) {}
                }

                if (addedAny) {
                    vpnInterface = builder.establish()
                    if (vpnInterface != null) {
                        startPacketLoop()
                        if (monitorThread == null) startMonitoringLoop()
                    }
                } else {
                    stopSelf()
                }
            } else {
                stopSelf()
            }
        } catch (e: Exception) {
            stopSelf()
        }
    }

    private fun startMyForeground() {
        val channelId = "vpn_channel"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Blockify Guard", NotificationManager.IMPORTANCE_LOW)
            manager?.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Protection Active")
            .setContentText("Your unblocked apps are at full speed")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true).build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    private fun startPacketLoop() {
        if (vpnThread?.isAlive == true) return
        vpnThread = thread(start = true) {
            try {
                val inputStream = FileInputStream(vpnInterface?.fileDescriptor)
                val buffer = ByteBuffer.allocate(32767)
                while (!Thread.interrupted() && vpnInterface != null) {
                    val read = inputStream.read(buffer.array())
                    // 🔥 CPU FIX: Added mandatory sleep to prevent "stucking" the phone
                    if (read <= 0) {
                        Thread.sleep(100)
                    } else {
                        Thread.sleep(10) // Small breather to keep the system smooth
                    }
                    buffer.clear()
                }
            } catch (e: Exception) {}
        }
    }

    private fun startMonitoringLoop() {
        monitorThread = thread(start = true) {
            while (!Thread.interrupted()) {
                val prefs = getSharedPreferences("BlockifyPrefs", Context.MODE_PRIVATE)
                val blockedApps = prefs.getStringSet("blocked_packages", emptySet()) ?: emptySet()
                
                val currentApp = getForegroundApp()
                
                if (currentApp != null && currentApp != packageName) {
                    val expiry = prefs.getLong("expiry_$currentApp", 0)
                    val isExpired = expiry != 0L && System.currentTimeMillis() >= expiry
                    
                    val isCritical = currentApp == "com.android.settings" || 
                                   currentApp == "com.android.packageinstaller" || 
                                   currentApp == "com.google.android.packageinstaller"

                    if ((blockedApps.contains(currentApp) || (isCritical && blockedApps.isNotEmpty())) && !isExpired) {
                        val intent = Intent(this, BlockActivity::class.java)
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or 
                                      Intent.FLAG_ACTIVITY_SINGLE_TOP or 
                                      Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        startActivity(intent)
                        Thread.sleep(1500)
                    }
                }
                Thread.sleep(500) // Efficient monitoring
            }
        }
    }

    private fun getForegroundApp(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val time = System.currentTimeMillis()
        val events = usm.queryEvents(time - 2500, time)
        val event = UsageEvents.Event()
        var lastPackage: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) lastPackage = event.packageName
        }
        return lastPackage
    }

    override fun onDestroy() {
        isRunning = false
        vpnThread?.interrupt()
        monitorThread?.interrupt()
        try { vpnInterface?.close() } catch (e: Exception) {}
        vpnInterface = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)
}

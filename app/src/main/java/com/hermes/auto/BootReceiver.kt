package com.hermes.auto

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Auto-starts the Hermes service on device boot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Log.d("HermesAuto", "Boot completed, starting service")
            val serviceIntent = Intent(context, HermesMessagingService::class.java).apply {
                action = HermesMessagingService.ACTION_START
            }
            context.startForegroundService(serviceIntent)
        }
    }
}
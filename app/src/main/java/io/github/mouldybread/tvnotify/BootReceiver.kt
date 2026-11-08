package io.github.mouldybread.tvnotify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        if (Settings.canDrawOverlays(context)) {
            try { context.startForegroundService(Intent(context, ReceiverService::class.java)) }
            catch (e: Exception) { Log.e("TVNotify", "Boot start rejected; launch app manually", e) }
        }
    }
}

package io.github.mouldybread.tvnotify

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast

class MainActivity : Activity() {
    private var requested = false
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        requested = state?.getBoolean("requested") ?: false
    }
    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this)) {
            startForegroundService(Intent(this, ReceiverService::class.java))
            finish()
        } else if (!requested) {
            requested = true
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } catch (e: android.content.ActivityNotFoundException) {
                Toast.makeText(this, "Overlay settings unavailable. Grant SYSTEM_ALERT_WINDOW using ADB.", Toast.LENGTH_LONG).show()
                finish()
            }
        } else {
            Toast.makeText(this, "Overlay permission not granted; receiver not started.", Toast.LENGTH_LONG).show()
            finish()
        }
    }
    override fun onSaveInstanceState(out: Bundle) { out.putBoolean("requested", requested); super.onSaveInstanceState(out) }
}

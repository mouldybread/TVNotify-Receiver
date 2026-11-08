package io.github.mouldybread.tvnotify

import android.app.*
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.util.Log
import android.view.*
import android.widget.*
import fi.iki.elonen.NanoHTTPD
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicLong

class ReceiverService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val slots = Semaphore(4)
    private val ids = AtomicLong()
    private var server: NanoHTTPD? = null
    private lateinit var windows: WindowManager
    private var overlay: View? = null
    private var dismiss: Runnable? = null
    private var currentId = 0L

    override fun onCreate() {
        super.onCreate()
        windows = getSystemService(WindowManager::class.java)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("receiver", "Receiver service", NotificationManager.IMPORTANCE_MIN))
        startForeground(1, Notification.Builder(this, "receiver")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("TVNotify Receiver")
            .setContentText("Listening for local notifications on port 7676").setOngoing(true).build())
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (server == null) {
            try { server = Api().also { it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false) } }
            catch (e: Exception) { Log.e(TAG, "HTTP server failed", e); stopSelf(); return START_NOT_STICKY }
        }
        return START_STICKY
    }
    override fun onBind(intent: Intent?) = null
    override fun onDestroy() {
        server?.stop()
        worker.shutdownNow()
        removeOverlay()
        super.onDestroy()
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun removeOverlay() {
        dismiss?.let { main.removeCallbacks(it) }
        dismiss = null
        overlay?.let { try { windows.removeViewImmediate(it) } catch (e: Exception) { Log.w(TAG, "Overlay cleanup failed", e) } }
        overlay = null
    }
    private fun decode(bytes: ByteArray?): Bitmap? {
        if (bytes == null) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("Unsupported image")
        var sample = 1
        while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalArgumentException("Image decode failed")
    }
    private fun show(fields: Map<String, String>, icon: Bitmap?, image: Bitmap?, id: Long) {
        if (!Settings.canDrawOverlays(this)) { Log.e(TAG, "id=$id permission revoked"); return }
        removeOverlay()
        currentId = id
        val font = when(fields["fontsize"]?.toIntOrNull()) { 1 -> 16f; 2 -> 24f; 3 -> 30f; else -> 20f }
        val interactive = fields["interrupt"] == "1"
        val position = when(fields["position"]?.toIntOrNull() ?: 0) {
            1 -> Gravity.BOTTOM or Gravity.LEFT
            2 -> Gravity.TOP or Gravity.RIGHT
            3 -> Gravity.TOP or Gravity.LEFT
            4 -> Gravity.CENTER
            else -> Gravity.BOTTOM or Gravity.RIGHT
        }
        val horizontal = position and Gravity.HORIZONTAL_GRAVITY_MASK
        val padding = 10 // Physical pixels, equal on all four edges.
        val screen = resources.displayMetrics.widthPixels
        val maxContentWidth = minOf(dp(388), screen - dp(32) - padding * 2).coerceAtLeast(1)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = horizontal
            setPadding(padding, padding, padding, padding)
            val base = try { Color.parseColor(fields["bkgcolor"] ?: "#F44336") } catch (_: Exception) { Color.DKGRAY }
            val transparency = (fields["transparency"]?.toIntOrNull() ?: 1).coerceIn(1, 5)
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor((base and 0x00ffffff) or (((255 * (5 - transparency) / 4)) shl 24)) }
        }
        fun picture(bitmap: Bitmap, width: Int, height: Int) = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(width, height)
        }
        var contentWidth = maxContentWidth
        if (image != null) {
            val scale = minOf(minOf(dp(320), maxContentWidth).toFloat() / image.width, dp(180).toFloat() / image.height)
            val width = (image.width * scale).toInt().coerceAtLeast(1)
            val height = (image.height * scale).toInt().coerceAtLeast(1)
            contentWidth = width
            root.addView(picture(image, width, height))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 0)
        }
        val iconWidth = if (icon != null) minOf(dp(40), contentWidth / 3) else 0
        val gap = if (icon != null) minOf(dp(8), contentWidth / 10) else 0
        val textWidth = (contentWidth - iconWidth - gap).coerceAtLeast(1)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = horizontal
            setPadding(0, 0, 0, 0)
        }
        fun label(value: String, bold: Boolean = false) = TextView(this).apply {
            text = value
            textSize = font
            setTextColor(Color.WHITE)
            if (bold) setTypeface(null, 1)
            maxWidth = textWidth
            setPadding(0, 0, 0, 0)
            gravity = horizontal
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
            layoutParams = LinearLayout.LayoutParams(if (image != null) -1 else -2, -2)
        }
        val message = label(fields["msg"] ?: "").apply { maxLines = 4 }
        texts.addView(label(fields["title"] ?: "Notification", true))
        texts.addView(message)
        val textParams = LinearLayout.LayoutParams(if (image != null) textWidth else -2, -2)
        // Put the icon on the opposite side so it cannot indent the aligned text edge.
        val iconAfterText = horizontal == Gravity.LEFT
        val iconView = icon?.let { picture(it, iconWidth, iconWidth).apply {
            layoutParams = LinearLayout.LayoutParams(iconWidth, iconWidth).apply {
                if (iconAfterText) leftMargin = gap else rightMargin = gap
            }
        } }
        if (!iconAfterText && iconView != null) row.addView(iconView)
        row.addView(texts, textParams)
        if (iconAfterText && iconView != null) row.addView(iconView)
        // Photo alerts share exact image/text bounds; text-only alerts still wrap content.
        root.addView(row, LinearLayout.LayoutParams(if (image != null) contentWidth else -2, -2))
        if (interactive) {
            root.isFocusableInTouchMode = true
            root.setOnKeyListener { _, key, e ->
                if (e.action != KeyEvent.ACTION_UP) false else when (key) {
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> { removeOverlay(); true }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { message.maxLines = if (message.maxLines == 4) Int.MAX_VALUE else 4; true }
                    else -> false
                }
            }
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            (if (interactive) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        val params = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
            gravity = position; x = if (position == Gravity.CENTER) 0 else dp(16); y = if (position == Gravity.CENTER) 0 else dp(16)
        }
        try {
            windows.addView(root, params); overlay = root
            if (interactive) root.requestFocus()
            val duration = (fields["duration"]?.toLongOrNull() ?: 5L).coerceIn(1L, 86400L)
            dismiss = Runnable { if (currentId == id) removeOverlay() }
            main.postDelayed(dismiss!!, duration * 1000)
        } catch (e: Exception) { Log.e(TAG, "id=$id overlay failed after request acceptance", e); removeOverlay() }
    }

    private inner class Api : NanoHTTPD("0.0.0.0", 7676) {
        override fun serve(session: IHTTPSession): Response {
            val id = ids.incrementAndGet()
            if (session.uri != "/") return reply(Response.Status.NOT_FOUND, "Not found")
            if (session.method == Method.GET) return reply(Response.Status.OK, "TVNotify Receiver")
            if (session.method != Method.POST) return reply(Response.Status.METHOD_NOT_ALLOWED, "Use GET or POST")
            if (!Settings.canDrawOverlays(this@ReceiverService)) return reply(Response.Status.FORBIDDEN, "Overlay permission missing")
            val length = session.headers["content-length"]?.toLongOrNull()
                ?: return reply(Response.Status.LENGTH_REQUIRED, "Content-Length required")
            if (length !in 1..(8L * 1024 * 1024)) return reply(Response.Status.PAYLOAD_TOO_LARGE, "Maximum request size is 8 MiB")
            if (!slots.tryAcquire()) return reply(Response.Status.SERVICE_UNAVAILABLE, "Receiver busy")
            val files = mutableMapOf<String, String>()
            try {
                session.parseBody(files)
                fun bytes(key: String): ByteArray? = MultipartLookup.bytes(files, session.parameters, key)
                fun text(key: String): String? = bytes(key)?.toString(Charsets.UTF_8) ?: session.parameters[key]?.firstOrNull()
                val fields = listOf("msg", "title", "duration", "fontsize", "position", "bkgcolor", "transparency", "interrupt").mapNotNull { key -> text(key)?.let { key to it } }.toMap()
                require(fields.containsKey("msg")) { "Missing msg" }
                val icon = bytes("filename")
                val image = bytes("filename2")
                worker.execute {
                    try {
                        val decodedIcon = decode(icon)
                        val decodedImage = decode(image)
                        main.post { show(fields, decodedIcon, decodedImage, id) }
                    } catch (e: Exception) { Log.e(TAG, "id=$id image processing failed after acceptance", e) }
                    finally { slots.release() }
                }
                return reply(Response.Status.OK, "Accepted").apply {
                    addHeader("X-TVNotify-Request-ID", id.toString())
                }
            } catch (e: Exception) {
                slots.release()
                Log.e(TAG, "id=$id request rejected", e)
                return reply(Response.Status.BAD_REQUEST, "Invalid notification")
            }
        }
        private fun reply(status: Response.Status, text: String) = newFixedLengthResponse(status, "text/plain", text)
    }
    companion object { private const val TAG = "TVNotify" }
}

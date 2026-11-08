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
    private fun event(id: Long, stage: String, start: Long, detail: String = "") {
        Log.i(TAG, "id=$id stage=$stage elapsedMs=${SystemClock.elapsedRealtime() - start} $detail")
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun removeOverlay() {
        dismiss?.let { main.removeCallbacks(it) }
        dismiss = null
        overlay?.let { try { windows.removeViewImmediate(it) } catch (e: Exception) { Log.w(TAG, "Overlay cleanup failed", e) } }
        overlay = null
    }
    private fun decode(bytes: ByteArray?, label: String, id: Long, start: Long): Bitmap? {
        if (bytes == null) return null
        val began = SystemClock.elapsedRealtime()
        event(id, "${label}_decode_started", start, "bytes=${bytes.size}")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("Unsupported image")
        var sample = 1
        while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalArgumentException("Image decode failed")
        event(id, "${label}_decode_completed", start,
            "durationMs=${SystemClock.elapsedRealtime() - began} source=${bounds.outWidth}x${bounds.outHeight} sample=$sample decoded=${bitmap.width}x${bitmap.height}")
        return bitmap
    }
    private fun show(fields: Map<String, String>, icon: Bitmap?, image: Bitmap?, id: Long, start: Long) {
        if (!Settings.canDrawOverlays(this)) { Log.e(TAG, "id=$id permission revoked"); return }
        removeOverlay()
        currentId = id
        val font = when(fields["fontsize"]?.toIntOrNull()) { 1 -> 16f; 2 -> 24f; 3 -> 30f; else -> 20f }
        val interactive = fields["interrupt"] == "1"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            val base = try { Color.parseColor(fields["bkgcolor"] ?: "#F44336") } catch (_: Exception) { Color.DKGRAY }
            val transparency = (fields["transparency"]?.toIntOrNull() ?: 1).coerceIn(1, 5)
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor((base and 0x00ffffff) or (((255 * (5 - transparency) / 4)) shl 24)) }
        }
        fun picture(bitmap: Bitmap, width: Int, height: Int) = ImageView(this).apply {
            setImageBitmap(bitmap); adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(width), dp(height))
        }
        if (image != null) root.addView(picture(image, 320, 180))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (icon != null) row.addView(picture(icon, 40, 40))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, 0, 0) }
        val message = TextView(this).apply { text = fields["msg"] ?: ""; textSize = font; setTextColor(Color.WHITE); maxLines = 4 }
        texts.addView(TextView(this).apply { text = fields["title"] ?: "Notification"; textSize = font; setTextColor(Color.WHITE); setTypeface(null, 1) })
        texts.addView(message)
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row)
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
        val position = when(fields["position"]?.toIntOrNull() ?: 0) {
            1 -> Gravity.BOTTOM or Gravity.LEFT
            2 -> Gravity.TOP or Gravity.RIGHT
            3 -> Gravity.TOP or Gravity.LEFT
            4 -> Gravity.CENTER
            else -> Gravity.BOTTOM or Gravity.RIGHT
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            (if (interactive) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        val screen = resources.displayMetrics.widthPixels
        val params = WindowManager.LayoutParams(minOf(dp(420), screen - dp(32)), -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
            gravity = position; x = if (position == Gravity.CENTER) 0 else dp(16); y = if (position == Gravity.CENTER) 0 else dp(16)
        }
        try {
            event(id, "overlay_add_started", start)
            windows.addView(root, params); overlay = root
            if (interactive) root.requestFocus()
            event(id, "overlay_attached", start)
            root.post { event(id, "view_post_attach", start) }
            // A draw callback is not proof that the frame has reached the display.
            val observer = root.viewTreeObserver
            val drawListener = object : ViewTreeObserver.OnDrawListener {
                private var recorded = false
                override fun onDraw() {
                    if (recorded) return
                    recorded = true
                    event(id, "first_draw_callback", start)
                    root.post { if (observer.isAlive) observer.removeOnDrawListener(this) }
                }
            }
            observer.addOnDrawListener(drawListener)
            val duration = (fields["duration"]?.toLongOrNull() ?: 5L).coerceIn(1L, 86400L)
            dismiss = Runnable { if (currentId == id) { removeOverlay(); event(id, "dismissed", start) } }
            main.postDelayed(dismiss!!, duration * 1000)
        } catch (e: Exception) { Log.e(TAG, "id=$id overlay failed after request acceptance", e); removeOverlay() }
    }

    private inner class Api : NanoHTTPD("0.0.0.0", 7676) {
        override fun serve(session: IHTTPSession): Response {
            val start = SystemClock.elapsedRealtime()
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
                event(id, "request_received", start, "bodyBytes=$length wallTimeMs=${System.currentTimeMillis()}")
                val parseStart = SystemClock.elapsedRealtime()
                session.parseBody(files)
                event(id, "body_parsed", start, "durationMs=${SystemClock.elapsedRealtime() - parseStart}")
                fun bytes(key: String): ByteArray? = MultipartLookup.bytes(files, session.parameters, key)
                fun text(key: String): String? = bytes(key)?.toString(Charsets.UTF_8) ?: session.parameters[key]?.firstOrNull()
                val fieldsStart = SystemClock.elapsedRealtime()
                val fields = listOf("msg", "title", "duration", "fontsize", "position", "bkgcolor", "transparency", "interrupt").mapNotNull { key -> text(key)?.let { key to it } }.toMap()
                require(fields.containsKey("msg")) { "Missing msg" }
                event(id, "fields_resolved", start, "durationMs=${SystemClock.elapsedRealtime() - fieldsStart}")
                val iconStart = SystemClock.elapsedRealtime()
                val icon = bytes("filename")
                event(id, "icon_read", start, "durationMs=${SystemClock.elapsedRealtime() - iconStart} bytes=${icon?.size ?: 0}")
                val imageStart = SystemClock.elapsedRealtime()
                val image = bytes("filename2")
                event(id, "image_read", start, "durationMs=${SystemClock.elapsedRealtime() - imageStart} bytes=${image?.size ?: 0}")
                val queuedAt = SystemClock.elapsedRealtime()
                event(id, "worker_queued", start)
                worker.execute {
                    try {
                        event(id, "decode_started", start, "queueMs=${SystemClock.elapsedRealtime() - queuedAt}")
                        val decodedIcon = decode(icon, "icon", id, start)
                        val decodedImage = decode(image, "image", id, start)
                        event(id, "decode_completed", start)
                        val uiQueuedAt = SystemClock.elapsedRealtime()
                        event(id, "ui_queued", start)
                        main.post {
                            event(id, "ui_started", start, "queueMs=${SystemClock.elapsedRealtime() - uiQueuedAt}")
                            show(fields, decodedIcon, decodedImage, id, start)
                        }
                    } catch (e: Exception) { Log.e(TAG, "id=$id image processing failed after acceptance", e) }
                    finally { slots.release() }
                }
                event(id, "response_ready", start)
                return reply(Response.Status.OK, "Accepted").apply {
                    addHeader("X-TVNotify-Request-ID", id.toString())
                    addHeader("X-TVNotify-Receiver-Ms", (SystemClock.elapsedRealtime() - start).toString())
                }
            } catch (e: Exception) {
                slots.release()
                event(id, "request_rejected", start)
                Log.e(TAG, "id=$id request rejected", e)
                return reply(Response.Status.BAD_REQUEST, "Invalid notification")
            }
        }
        private fun reply(status: Response.Status, text: String) = newFixedLengthResponse(status, "text/plain", text)
    }
    companion object { private const val TAG = "TVNotify" }
}

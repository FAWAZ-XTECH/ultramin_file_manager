package com.ultramin.filemanager

import android.app.Activity
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import java.io.File

class ViewerActivity : Activity() {
    private var player: MediaPlayer? = null
    private var pdf: PdfRenderer? = null
    private var descriptor: ParcelFileDescriptor? = null
    private var page = 0
    private lateinit var root: LinearLayout
    private lateinit var body: FrameLayout
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("path") ?: run { finish(); return }
        val f = try { File(path).canonicalFile } catch (e: Exception) { finish(); return }
        val base = Environment.getExternalStorageDirectory().canonicalFile
        if (!f.path.startsWith(base.path + File.separator) || !f.isFile) { finish(); return }
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xff101827.toInt()) }
        setContentView(root)
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        root.addView(header)
        header.addView(Button(this).apply { text = "Back"; setOnClickListener { finish() } })
        header.addView(TextView(this).apply { text = f.name; textSize = 18f; setTextColor(-1); maxLines = 2 }, LinearLayout.LayoutParams(0, -2, 1f))
        body = FrameLayout(this)
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        try {
            when (f.extension.lowercase()) {
                "jpg", "jpeg", "png", "webp", "gif", "bmp" -> image(f)
                "pdf" -> {
                    descriptor = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                    pdf = PdfRenderer(descriptor!!)
                    page = savedInstanceState?.getInt("page") ?: 0
                    val controls = LinearLayout(this)
                    root.addView(controls)
                    controls.addView(Button(this).apply { text = "Previous"; setOnClickListener { if (page > 0) { page--; showPage() } } })
                    controls.addView(Button(this).apply { text = "Next"; setOnClickListener { if (page + 1 < (pdf?.pageCount ?: 0)) { page++; showPage() } } })
                    showPage()
                }
                "mp3", "wav", "m4a", "ogg", "aac", "flac", "mp4", "mkv", "webm", "3gp" -> media(f)
                else -> {
                    val scroll = ScrollView(this)
                    val txt = TextView(this).apply {
                        setTextColor(-1); textSize = 16f; setPadding(dp(16), dp(16), dp(16), dp(16))
                        text = f.inputStream().bufferedReader().use { reader ->
                            val buf = CharArray(500001); var n = 0
                            while (n < buf.size) { val r = reader.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                            String(buf, 0, minOf(n, 500000)) + if (n > 500000) "\n[Preview truncated]" else ""
                        }
                        setTextIsSelectable(true)
                    }
                    scroll.addView(txt); body.addView(scroll)
                }
            }
        } catch (e: Exception) { message("Unable to preview this file") }
    }
    private fun message(s: String) { body.removeAllViews(); body.addView(TextView(this).apply { text = s; setTextColor(-1); gravity = Gravity.CENTER }) }
    private fun image(f: File) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, opts)
        var sample = 1
        while (opts.outWidth / sample > 2048 || opts.outHeight / sample > 2048) sample *= 2
        val bitmap = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
        if (bitmap == null) { message("Image unavailable"); return }
        body.addView(ImageView(this).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.FIT_CENTER })
    }
    private fun showPage() {
        val doc = pdf ?: return
        if (doc.pageCount == 0) { message("Empty PDF"); return }
        page = page.coerceIn(0, doc.pageCount - 1)
        doc.openPage(page).use { p ->
            val w = resources.displayMetrics.widthPixels.coerceAtMost(1600).coerceAtLeast(1)
            val h = (w.toLong() * p.height / p.width).toInt().coerceIn(1, 2400)
            val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            b.eraseColor(-1); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            body.removeAllViews()
            body.addView(ImageView(this).apply { setImageBitmap(b); scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = "Page ${page + 1} of ${doc.pageCount}" })
        }
    }
    private fun media(f: File) {
        val video = VideoView(this)
        val controls = MediaController(this)
        body.addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        video.setMediaController(controls)
        video.setOnErrorListener { _, _, _ -> Toast.makeText(this, "Unsupported media format", Toast.LENGTH_SHORT).show(); true }
        video.setVideoURI(Uri.fromFile(f)); video.start()
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("page", page) }
    override fun onDestroy() {
        pdf?.close(); descriptor?.close(); player?.release()
        super.onDestroy()
    }
}

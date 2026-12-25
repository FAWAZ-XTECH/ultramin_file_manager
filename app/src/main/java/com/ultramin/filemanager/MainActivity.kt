package com.ultramin.filemanager

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.*
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private val bg = 0xff101827.toInt()
    private val panel = 0xff1c283a.toInt()
    private val fg = 0xfff2f5fb.toInt()
    private val muted = 0xffa9b8cc.toInt()
    private val accent = 0xff39b5ff.toInt()
    private val base get() = Environment.getExternalStorageDirectory().canonicalFile
    private var dir: File? = null
    private var category = "Files"
    private var grid = false
    private var sort = "Name"
    private var hidden = false
    private var query = ""
    private val selected = linkedSetOf<File>()
    private var clipboard = emptyList<File>()
    private var cut = false
    private lateinit var root: LinearLayout
    private lateinit var items: LinearLayout
    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun box(vertical: Boolean = true) = LinearLayout(this).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
    }
    private fun rounded(color: Int, radius: Int = 14) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun label(s: String, size: Float, color: Int = fg) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER_VERTICAL
    }
    private fun action(s: String, click: () -> Unit) = TextView(this).apply {
        text = s; textSize = 14f; setTextColor(fg); gravity = Gravity.CENTER
        setPadding(dp(12), dp(10), dp(12), dp(10)); background = rounded(panel)
        setOnClickListener { click() }
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun access() = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == 0
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg; window.navigationBarColor = bg
        if (access()) dir = savedInstanceState?.getString("dir")?.let { safe(File(it)) } ?: base
        render()
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out); out.putString("dir", dir?.path)
    }
    override fun onResume() {
        super.onResume()
        if (access() && dir == null) dir = base
        if (!access()) dir = null
        render()
    }
    private fun permission() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }
            catch (e: Exception) {
                try { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                catch (e: Exception) { toast("Storage settings unavailable") }
            }
        } else requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 20)
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (access()) dir = base
        render()
    }
    private fun safe(f: File): File? = try {
        val c = f.canonicalFile
        if (c == base || c.path.startsWith(base.path + File.separator)) c else null
    } catch (e: Exception) { null }
    private fun go(f: File) {
        val c = safe(f) ?: return
        dir = c; category = "Files"; selected.clear(); query = ""; render()
    }
    private fun render() {
        root = box().apply { setBackgroundColor(bg); setPadding(dp(14), dp(8), dp(14), dp(8)) }
        setContentView(root)
        val header = box(false).apply { gravity = Gravity.CENTER_VERTICAL }
        root.addView(header)
        header.addView(label(if (selected.isEmpty()) "FileDevicer" else "${selected.size} selected", 27f, accent),
            LinearLayout.LayoutParams(0, dp(48), 1f))
        if (dir == null) {
            val welcome = box().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(20), dp(28), dp(20), dp(24))
                background = rounded(panel, 22)
            }
            root.addView(welcome, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(32) })
            welcome.addView(label("📂", 42f).apply { gravity = Gravity.CENTER })
            welcome.addView(label("Storage access", 24f).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(8))
            })
            welcome.addView(label("Allow FileDevicer to browse and manage files on your device.", 16f, muted).apply {
                gravity = Gravity.CENTER
            })
            welcome.addView(action("Grant storage access") { permission() }.apply {
                background = rounded(accent); setTextColor(bg); textSize = 16f
            }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(24) })
            // Main storage access opens the built-in file browser after permission.
            return
        }
        header.addView(action("⋮") { options() })
        if (selected.isNotEmpty()) {
            val bar = box(false).apply { gravity = Gravity.CENTER_VERTICAL }
            root.addView(bar, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
            bar.addView(label("${selected.size} selected", 16f, accent), LinearLayout.LayoutParams(0, -1, 1f))
            bar.addView(action("✕") { selected.clear(); render() })
            val actions = box().apply { background = rounded(panel, 18); setPadding(dp(8), dp(8), dp(8), dp(8)) }
            root.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            fun actionRow(vararg entries: Pair<String, () -> Unit>) {
                val row = box(false); actions.addView(row)
                for ((name, run) in entries) {
                    val cell = action(name, run).apply { textSize = 14f; background = rounded(0xff26364c.toInt(), 12) }
                    row.addView(cell, LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                }
            }
            actionRow(
                "Copy" to { clipboard = selected.toList(); cut = false; selected.clear(); render(); toast("Copied") },
                "Cut" to { clipboard = selected.toList(); cut = true; selected.clear(); render(); toast("Cut") },
                "Share" to { share(selected.toList()) }
            )
            actionRow(
                "Rename" to { if (selected.size == 1) rename(selected.first()) else toast("Select one item") },
                "Delete" to { deleteSelected() },
                "Details" to { details(selected.first()) }
            )
            actionRow(
                "ZIP" to { zipSelected() },
                "Unzip" to { if (selected.size == 1) unzip(selected.first()) else toast("Select one ZIP") },
                "Edit" to { if (selected.size == 1) editTextFile(selected.first()) else toast("Select one file") }
            )
        } else {
            val nav = box(false); root.addView(nav)
            for (name in listOf("Files", "Images", "Videos", "Audio")) {
                val v = action(name) {
                    category = name; dir = base; query = ""; selected.clear(); render()
                }
                if (category == name) v.setTextColor(accent)
                nav.addView(v, LinearLayout.LayoutParams(0, -2, 1f))
            }
            val search = EditText(this).apply {
                hint = "Search current folder"; setHintTextColor(muted); setTextColor(fg)
                textSize = 16f; setSingleLine(true); setText(query); setSelection(length())
                background = rounded(panel); setPadding(dp(14), 0, dp(14), 0)
            }
            root.addView(search, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
            search.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { query = s.toString(); if (::items.isInitialized) populate() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
            val bar = box(false).apply { gravity = Gravity.CENTER_VERTICAL }; root.addView(bar)
            bar.addView(action("⌂") { go(base) })
            if (dir != base && category == "Files") bar.addView(action("‹") { go(dir?.parentFile ?: base) })
            bar.addView(label(if (category == "Files") (dir?.relativeTo(base)?.path?.takeUnless { it == "." } ?: "Internal storage") else category, 14f, muted).apply {
                setPadding(dp(8), 0, 0, 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, -2, 1f))
            bar.addView(action(if (grid) "List" else "Grid") { grid = !grid; render() })
        }
        val scroll = ScrollView(this)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        items = box(); scroll.addView(items); populate()
        val bottom = box(false); root.addView(bottom)
        if (category == "Files") {
            bottom.gravity = Gravity.END
            bottom.addView(action("+") { createMenu() }.apply {
                background = rounded(accent, 28); setTextColor(bg); textSize = 30f
                contentDescription = "Create and paste"
            }, LinearLayout.LayoutParams(dp(56), dp(56)))
        }
    }
    private fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase(Locale.ROOT)) ?: "application/octet-stream"
    private fun matches(f: File): Boolean = when (category) {
        "Images" -> mime(f).startsWith("image/")
        "Videos" -> mime(f).startsWith("video/")
        "Audio" -> mime(f).startsWith("audio/")
        else -> true
    }
    private fun populate() {
        items.removeAllViews()
        val files = try {
            (dir?.listFiles()?.toList() ?: emptyList()).filter {
                safe(it) != null && (hidden || !it.name.startsWith(".")) &&
                it.name.contains(query, true) && (category == "Files" || (!it.isDirectory && matches(it)))
            }.sortedWith(compareBy<File> { !it.isDirectory }.thenComparator { a, b ->
                when (sort) {
                    "Size" -> b.length().compareTo(a.length())
                    "Modified" -> b.lastModified().compareTo(a.lastModified())
                    else -> a.name.compareTo(b.name, true)
                }
            })
        } catch (e: Exception) { emptyList<File>() }
        if (files.isEmpty()) { items.addView(label("No files to show", 16f, muted)); return }
        var row: LinearLayout? = null
        files.forEachIndexed { i, f ->
            val cell = box().apply {
                background = rounded(if (selected.contains(f)) 0xff214766.toInt() else panel)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                if (!grid) orientation = LinearLayout.HORIZONTAL
                gravity = if (grid) Gravity.CENTER else Gravity.CENTER_VERTICAL
                setOnClickListener {
                    if (selected.isNotEmpty()) toggle(f)
                    else if (f.isDirectory) go(f) else open(f)
                }
                setOnLongClickListener { toggle(f); true }
            }
            val symbol = if (f.isDirectory) "📁" else when {
                mime(f).startsWith("image/") -> "🖼"
                mime(f).startsWith("video/") -> "🎞"
                mime(f).startsWith("audio/") -> "🎵"
                else -> "📄"
            }
            cell.addView(label(symbol, if (grid) 34f else 28f), LinearLayout.LayoutParams(if (grid) -2 else dp(48), -2))
            val details = box()
            details.addView(label(f.name, 16f).apply { maxLines = if (grid) 2 else 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            details.addView(label(if (f.isDirectory) "Folder" else size(f.length()), 12f, muted))
            cell.addView(details, LinearLayout.LayoutParams(if (grid) -1 else 0, -2, if (grid) 0f else 1f))
            if (grid) {
                if (i % 2 == 0) { row = box(false); items.addView(row) }
                row!!.addView(cell, LinearLayout.LayoutParams(0, dp(116), 1f).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) })
                if (i == files.lastIndex && i % 2 == 0) row!!.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            } else items.addView(cell, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
    }
    private fun size(n: Long): String = when {
        n >= 1048576 -> String.format(Locale.US, "%.1f MB", n / 1048576.0)
        n >= 1024 -> String.format(Locale.US, "%.1f KB", n / 1024.0)
        else -> "$n B"
    }
    private fun toggle(f: File) { if (!selected.remove(f)) selected.add(f); render() }
    private fun createMenu() {
        val sheet = box().apply { background = rounded(panel, 22); setPadding(dp(16), dp(16), dp(16), dp(16)) }
        val dialog = AlertDialog.Builder(this).setView(sheet).create()
        sheet.addView(label("FileDevicer • Actions", 21f, accent))
        fun item(name: String, run: () -> Unit) {
            sheet.addView(action(name) { dialog.dismiss(); run() }.apply { gravity = Gravity.CENTER_VERTICAL; background = rounded(0xff26364c.toInt()) },
                LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        }
        item(if (clipboard.isEmpty()) "Paste • Clipboard empty" else "Paste here") { if (clipboard.isNotEmpty()) paste() else toast("Copy or cut an item first") }
        item("New folder") { newFolder() }
        item("New file") {
            val d = dir
            if (d != null) input("New text file", "Note.txt") { name ->
                val file = File(d, name)
                try {
                    if (safe(file) != null && file.createNewFile()) { render(); editTextFile(file) }
                    else toast("Cannot create file")
                } catch (e: Exception) { toast("Cannot create file") }
            }
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }
    private fun editTextFile(f: File) {
        if (!f.isFile || safe(f) == null || f.length() > 1000000 ||
            f.extension.lowercase(Locale.ROOT) !in listOf("txt","md","json","csv","xml","html","css","js","kt","java","log","ini","yaml","yml","sh")) {
            toast("Choose a supported text file under 1 MB"); return
        }
        val field = EditText(this).apply {
            gravity = Gravity.TOP or Gravity.START; setTextColor(fg)
            background = rounded(panel); setPadding(dp(16), dp(16), dp(16), dp(16))
            minLines = 10; typeface = android.graphics.Typeface.MONOSPACE
            try { setText(f.readText()) } catch (e: Exception) { toast("Cannot read file"); return }
        }
        val editor = box().apply { setPadding(dp(16), dp(12), dp(16), dp(12)) }
        editor.addView(label("FileDevicer Editor", 22f, accent))
        editor.addView(label(f.name, 14f, muted))
        editor.addView(field)
        AlertDialog.Builder(this).setView(editor).setNegativeButton("Close", null)
            .setPositiveButton("Save") { _, _ ->
                try { f.writeText(field.text.toString()); toast("Saved"); render() }
                catch (e: Exception) { toast("Cannot save") }
            }.show()
    }
    private fun zipSelected() {
        val d = dir ?: return
        val files = selected.toList()
        input("Create ZIP", "Archive.zip") { name ->
            val out = File(d, if (name.endsWith(".zip", true)) name else "$name.zip")
            if (safe(out) == null || out.exists()) { toast("Archive already exists"); return@input }
            Thread {
                var created = false
                try {
                    if (!out.createNewFile()) throw java.io.IOException("Exists")
                    created = true
                    java.util.zip.ZipOutputStream(out.outputStream().buffered()).use { zip ->
                        fun add(f: File, path: String) {
                            if (safe(f) == null || f.canonicalFile == out.canonicalFile) return
                            if (f.isDirectory) {
                                zip.putNextEntry(java.util.zip.ZipEntry(path.trimEnd('/') + "/")); zip.closeEntry()
                                f.listFiles()?.forEach { add(it, path.trimEnd('/') + "/" + it.name) }
                            } else if (f.isFile) {
                                zip.putNextEntry(java.util.zip.ZipEntry(path))
                                f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
                            }
                        }
                        files.forEach { add(it, it.name) }
                    }
                    runOnUiThread { selected.clear(); render(); toast("ZIP created") }
                } catch (e: Exception) {
                    if (created) out.delete()
                    runOnUiThread { toast("ZIP creation failed") }
                }
            }.start()
        }
    }
    private fun unzip(f: File) {
        if (!f.isFile || !f.extension.equals("zip", true)) { toast("Select a ZIP file"); return }
        val parent = dir ?: return
        input("Extract ZIP to folder", f.nameWithoutExtension) { name ->
            val dest = File(parent, name)
            if (safe(dest) == null || !dest.mkdir()) { toast("Folder already exists or cannot create"); return@input }
            Thread {
                try {
                    var total = 0L; var count = 0
                    java.util.zip.ZipInputStream(f.inputStream().buffered()).use { zip ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            if (++count > 10000) throw java.io.IOException("Too many entries")
                            val target = File(dest, entry.name).canonicalFile
                            if (!target.path.startsWith(dest.canonicalPath + File.separator)) throw java.io.IOException("Invalid path")
                            if (entry.isDirectory) target.mkdirs()
                            else {
                                target.parentFile?.mkdirs()
                                if (!target.createNewFile()) throw java.io.IOException("Duplicate")
                                target.outputStream().use { out ->
                                    while (true) {
                                        val n = zip.read(buf); if (n < 0) break
                                        total += n
                                        if (total > 536870912L) throw java.io.IOException("Archive too large")
                                        out.write(buf, 0, n)
                                    }
                                }
                            }
                            zip.closeEntry()
                        }
                    }
                    runOnUiThread { selected.clear(); render(); toast("Extracted") }
                } catch (e: Exception) {
                    dest.deleteRecursively()
                    runOnUiThread { render(); toast("Extraction failed") }
                }
            }.start()
        }
    }
    private fun details(f: File) {
        val panelView = box().apply { setPadding(dp(20), dp(12), dp(20), dp(12)) }
        panelView.addView(label(f.name, 20f, accent))
        val date = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(f.lastModified()))
        for ((key, value) in listOf("Type" to (if (f.isDirectory) "Folder" else mime(f)), "Size" to (if (f.isDirectory) "—" else size(f.length())), "Modified" to date, "Location" to f.parent.orEmpty())) {
            panelView.addView(label(key, 13f, muted).apply { setPadding(0, dp(10), 0, dp(2)) })
            panelView.addView(label(value, 16f))
        }
        AlertDialog.Builder(this).setTitle("File details").setView(panelView).setPositiveButton("Done", null).show()
    }
    private fun options() {
        val opts = arrayOf("Sort by", if (hidden) "Hide hidden files" else "Show hidden files", "New text file", "Storage info")
        AlertDialog.Builder(this).setTitle("Options").setItems(opts) { _, i ->
            when (i) {
                0 -> AlertDialog.Builder(this).setTitle("Sort by").setItems(arrayOf("Name", "Size", "Modified")) { _, n ->
                    sort = arrayOf("Name", "Size", "Modified")[n]; render()
                }.show()
                1 -> { hidden = !hidden; render() }
                2 -> {
                    val d = dir
                    if (d != null && category == "Files") input("New text file", "Note.txt") { name ->
                        val file = File(d, name)
                        try {
                            if (safe(file) != null && file.createNewFile()) { render(); toast("File created") }
                            else toast("File already exists or cannot create")
                        } catch (e: Exception) { toast("Cannot create file") }
                    } else toast("Open a folder first")
                }
                3 -> {
                    val total = base.totalSpace
                    val free = base.usableSpace
                    AlertDialog.Builder(this).setTitle("Internal storage")
                        .setMessage("Total: ${size(total)}\nAvailable: ${size(free)}\nUsed: ${size(total - free)}")
                        .setPositiveButton("Done", null).show()
                }
            }
        }.show()
    }
    private fun input(title: String, initial: String, done: (String) -> Unit) {
        val field = EditText(this).apply { setSingleLine(); setText(initial); selectAll() }
        AlertDialog.Builder(this).setTitle(title).setView(field).setNegativeButton("Cancel", null)
            .setPositiveButton("OK") { _, _ ->
                val name = field.text.toString().trim()
                if (name.isBlank() || name == "." || name == ".." || name.contains('/') || name.contains('\\')) toast("Invalid name")
                else done(name)
            }.show()
    }
    private fun newFolder() {
        val d = dir ?: return
        input("New folder", "") { name ->
            val f = File(d, name)
            if (safe(f) != null && f.mkdir()) { render(); toast("Folder created") } else toast("Cannot create folder")
        }
    }
    private fun rename(f: File) {
        input("Rename", f.name) { name ->
            val dest = File(f.parentFile, name)
            if (safe(dest) != null && !dest.exists() && f.renameTo(dest)) { selected.clear(); render() }
            else toast("Cannot rename")
        }
    }
    private fun deleteSelected() {
        val files = selected.toList()
        AlertDialog.Builder(this).setTitle("Delete permanently?")
            .setMessage("Delete ${files.size} selected items? Folder contents will also be deleted.")
            .setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ ->
                Thread {
                    val ok = files.all { safe(it) != null && try { it.deleteRecursively() } catch (e: Exception) { false } }
                    runOnUiThread { selected.clear(); render(); toast(if (ok) "Deleted" else "Some items could not be deleted") }
                }.start()
            }.show()
    }
    private fun paste() {
        val d = dir ?: return
        val files = clipboard.toList(); val moving = cut
        Thread {
            var ok = true
            for (f in files) {
                val dest = File(d, f.name)
                try {
                    val source = safe(f); val target = safe(dest)
                    if (source == null || target == null || target.exists() || target.path.startsWith(source.path + File.separator) || source == target) { ok = false; continue }
                    if (moving) { if (!source.renameTo(target)) ok = false }
                    else if (!source.copyRecursively(target, overwrite = false)) ok = false
                } catch (e: Exception) { ok = false }
            }
            runOnUiThread { if (ok && moving) clipboard = emptyList(); render(); toast(if (ok) "Done" else "Some items failed or already exist") }
        }.start()
    }
    private fun uri(f: File): Uri = Uri.Builder().scheme("content").authority("$packageName.files")
        .appendQueryParameter("path", f.path).build()
    private fun open(f: File) {
        val type = mime(f)
        when {
            type.startsWith("image/") || type.startsWith("video/") || type.startsWith("audio/") ||
                type.startsWith("text/") || f.extension.lowercase(Locale.ROOT) in listOf("txt", "json", "md", "csv", "xml", "log", "html", "js", "kt", "java", "css", "yml", "yaml", "ini", "sh", "pdf") ->
                startActivity(Intent(this, ViewerActivity::class.java).putExtra("path", f.path))
            else -> try {
                val u = uri(f)
                val intent = Intent(Intent.ACTION_VIEW).setDataAndType(u, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                intent.clipData = android.content.ClipData.newRawUri("File", u)
                startActivity(intent)
            } catch (e: Exception) { toast("No viewer available for this file type") }
        }
    }
    private fun share(files: List<File>) {
        val actual = files.filter { it.isFile }
        if (actual.isEmpty()) { toast("Select a file"); return }
        try {
            val intent = if (actual.size == 1) Intent(Intent.ACTION_SEND).setType(mime(actual[0])).putExtra(Intent.EXTRA_STREAM, uri(actual[0]))
            else Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(actual.map { uri(it) }))
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val clip = android.content.ClipData.newRawUri("Files", uri(actual[0]))
            for (f in actual.drop(1)) clip.addItem(android.content.ClipData.Item(uri(f)))
            intent.clipData = clip
            startActivity(Intent.createChooser(intent, "Share files"))
        } catch (e: Exception) { toast("Cannot share") }
    }
    @Deprecated("Legacy back")
    override fun onBackPressed() {
        if (selected.isNotEmpty()) { selected.clear(); render() }
        else if (category != "Files") { category = "Files"; render() }
        else if (dir != null && dir != base) go(dir?.parentFile ?: base)
        else super.onBackPressed()
    }
}

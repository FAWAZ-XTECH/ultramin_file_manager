package com.ultramin.filemanager

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.provider.Settings
import java.io.File
import android.provider.DocumentsContract
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private var local: File? = null
    private var tree: Uri? = null
    private val folders = mutableListOf<String>()
    private lateinit var root: LinearLayout
    private lateinit var list: LinearLayout
    private val bg = 0xff101827.toInt()
    private val fg = 0xfff1f5ff.toInt()
    private val accent = 0xff27a8ff.toInt()
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        tree = savedInstanceState?.getString("tree")?.let { Uri.parse(it) }
            ?: getSharedPreferences("prefs", 0).getString("tree", null)?.let { Uri.parse(it) }
        local = savedInstanceState?.getString("local")?.let { File(it) }
        savedInstanceState?.getStringArrayList("folders")?.let { folders.addAll(it) }
        render()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("local", local?.path)
        out.putString("tree", tree?.toString())
        out.putStringArrayList("folders", ArrayList(folders))
    }

    private fun label(s: String, size: Float, color: Int = fg) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); setPadding(dp(16), dp(12), dp(16), dp(12))
    }

    private fun render() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        setContentView(root)
        root.addView(label("UltraMin", 28f, accent))
        root.addView(Button(this).apply {
            text = if (hasAccess()) "Browse internal storage" else "Allow storage access"
            setOnClickListener { if (hasAccess()) openStorage() else requestStorage() }
        })
        if (local != null && hasAccess()) { renderLocal(); return }
        root.addView(Button(this).apply {
            text = "Choose folder (optional)"
            setOnClickListener { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 10) }
        })
        val t = tree
        if (t == null) {
            root.addView(label("Allow storage access to browse internal storage.", 17f))
            return
        }
        val id = folders.lastOrNull() ?: DocumentsContract.getTreeDocumentId(t)
        root.addView(label(if (folders.isEmpty()) "Selected folder" else "Inside folder", 16f))
        if (folders.isNotEmpty()) root.addView(Button(this).apply {
            text = "Back to parent"
            setOnClickListener { folders.removeAt(folders.lastIndex); render() }
        })
        val scroll = ScrollView(this)
        root.addView(scroll)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(t, id)
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        try {
            contentResolver.query(uri, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0)
                    val name = c.getString(1) ?: "Unnamed"
                    val isDir = c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                    list.addView(label((if (isDir) "📁  " else "📄  ") + name, 17f).apply {
                        setOnClickListener {
                            if (isDir) { folders.add(docId); render() }
                            else {
                                val file = DocumentsContract.buildDocumentUriUsingTree(t, docId)
                                try {
                                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(file, cType(file))
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                } catch (e: Exception) { Toast.makeText(this@MainActivity, "No app can open this file", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    })
                }
            }
            if (list.childCount == 0) list.addView(label("Empty folder", 16f))
        } catch (e: Exception) { list.addView(label("Cannot access folder. Choose it again.", 16f)) }
    }

    private fun hasAccess(): Boolean = if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun openStorage() {
        local = Environment.getExternalStorageDirectory()
        render()
    }

    private fun requestStorage() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivityForResult(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")), 20)
            } catch (e: Exception) {
                try { startActivityForResult(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), 20) }
                catch (ignored: Exception) { Toast.makeText(this, "Storage settings unavailable", Toast.LENGTH_SHORT).show() }
            }
        } else {
            requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 21)
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasAccess() && local == null) openStorage()
        else render()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 21 && hasAccess()) openStorage() else render()
    }

    private fun renderLocal() {
        val dir = local ?: return
        val base = Environment.getExternalStorageDirectory().canonicalFile
        root.addView(label(dir.path, 14f))
        if (dir.canonicalFile != base) root.addView(Button(this).apply {
            text = "Back to parent"
            setOnClickListener { local = dir.parentFile; render() }
        })
        val scroll = ScrollView(this)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val items = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(items)
        val children = try { dir.listFiles()?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }) } catch (e: Exception) { null }
        if (children == null) { items.addView(label("Folder unavailable or restricted", 16f)); return }
        if (children.isEmpty()) items.addView(label("Empty folder", 16f))
        for (f in children) {
            val safe = try { f.canonicalFile } catch (e: Exception) { continue }
            if (!safe.path.startsWith(base.path + File.separator)) continue
            items.addView(label((if (f.isDirectory) "📁  " else "📄  ") + f.name, 17f).apply {
                setOnClickListener {
                    if (safe.isDirectory) { local = safe; render() }
                    else {
                        val uri = Uri.Builder().scheme("content").authority("com.ultramin.filemanager.files")
                            .appendQueryParameter("path", safe.path).build()
                        try {
                            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(safe.extension.lowercase()) ?: "application/octet-stream"
                            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } catch (e: Exception) { Toast.makeText(this@MainActivity, "No app can open this file", Toast.LENGTH_SHORT).show() }
                    }
                }
            })
        }
    }

    private fun cType(uri: Uri) = contentResolver.getType(uri) ?: "application/octet-stream"

    @Deprecated("Legacy activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 10 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, data.flags and
                    (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
                local = null
                tree = uri
                folders.clear()
                getSharedPreferences("prefs", 0).edit().putString("tree", uri.toString()).apply()
                render()
            } catch (e: Exception) { Toast.makeText(this, "Folder access unavailable", Toast.LENGTH_SHORT).show() }
        }
    }

    @Deprecated("Legacy back")
    override fun onBackPressed() {
        if (local != null && local?.canonicalFile != Environment.getExternalStorageDirectory().canonicalFile) { local = local?.parentFile; render() }
        else if (folders.isNotEmpty()) { folders.removeAt(folders.lastIndex); render() }
        else super.onBackPressed()
    }
}

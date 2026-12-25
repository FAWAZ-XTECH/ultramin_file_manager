package com.ultramin.filemanager

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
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
        savedInstanceState?.getStringArrayList("folders")?.let { folders.addAll(it) }
        render()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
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
            text = "Choose folder"
            setOnClickListener { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 10) }
        })
        val t = tree
        if (t == null) {
            root.addView(label("Select a folder to browse your files.", 17f))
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

    private fun cType(uri: Uri) = contentResolver.getType(uri) ?: "application/octet-stream"

    @Deprecated("Legacy activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 10 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, data.flags and
                    (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
                tree = uri
                folders.clear()
                getSharedPreferences("prefs", 0).edit().putString("tree", uri.toString()).apply()
                render()
            } catch (e: Exception) { Toast.makeText(this, "Folder access unavailable", Toast.LENGTH_SHORT).show() }
        }
    }

    @Deprecated("Legacy back")
    override fun onBackPressed() {
        if (folders.isNotEmpty()) { folders.removeAt(folders.lastIndex); render() }
        else super.onBackPressed()
    }
}

package com.ultramin.filemanager

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.Gravity
import android.widget.*

class FolderActivity : Activity() {
    private var tree: Uri? = null
    private val stack = mutableListOf<String>()
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tree = savedInstanceState?.getString("tree")?.let { Uri.parse(it) }
            ?: getSharedPreferences("tree", 0).getString("uri", null)?.let { Uri.parse(it) }
        savedInstanceState?.getStringArrayList("stack")?.let { stack.addAll(it) }
        render()
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("tree", tree?.toString())
        out.putStringArrayList("stack", ArrayList(stack))
    }
    private fun button(s: String, click: () -> Unit) = Button(this).apply {
        text = s; setOnClickListener { click() }
    }
    private fun choose() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), 10)
        } catch (e: Exception) { Toast.makeText(this, "Folder picker unavailable", Toast.LENGTH_SHORT).show() }
    }
    @Deprecated("Legacy result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 10 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, data.flags and
                (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
            tree = uri; stack.clear()
            getSharedPreferences("tree", 0).edit().putString("uri", uri.toString()).apply()
            render()
        } catch (e: Exception) { Toast.makeText(this, "Access denied", Toast.LENGTH_SHORT).show() }
    }
    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff101827.toInt()); setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        setContentView(root)
        root.addView(TextView(this).apply { text = "FileDevicer • Folders"; textSize = 24f; setTextColor(0xff39b5ff.toInt()) })
        root.addView(button("Choose folder") { choose() })
        val t = tree ?: return
        if (stack.isNotEmpty()) root.addView(button("Back") { stack.removeAt(stack.lastIndex); render() })
        val scroll = ScrollView(this)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        val id = stack.lastOrNull() ?: DocumentsContract.getTreeDocumentId(t)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(t, id)
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        val entries = mutableListOf<Triple<String, String, String>>()
        try {
            contentResolver.query(children, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) entries.add(Triple(c.getString(0), c.getString(1) ?: "Unnamed", c.getString(2) ?: "application/octet-stream"))
            }
            entries.sortWith(compareBy<Triple<String,String,String>> { it.third != DocumentsContract.Document.MIME_TYPE_DIR }.thenBy { it.second.lowercase() })
            for ((doc, name, type) in entries) {
                val folder = type == DocumentsContract.Document.MIME_TYPE_DIR
                list.addView(TextView(this).apply {
                    text = (if (folder) "📁   " else "📄   ") + name
                    textSize = 17f; setTextColor(0xfff2f5fb.toInt()); gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(16), dp(12), dp(16))
                    setOnClickListener {
                        if (folder) { stack.add(doc); render() }
                        else try {
                            val uri = DocumentsContract.buildDocumentUriUsingTree(t, doc)
                            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } catch (e: Exception) { Toast.makeText(this@FolderActivity, "No app can open file", Toast.LENGTH_SHORT).show() }
                    }
                })
            }
            if (entries.isEmpty()) list.addView(TextView(this).apply { text = "Empty folder"; setTextColor(-1) })
        } catch (e: Exception) { list.addView(button("Access expired • Choose folder") { choose() }) }
    }
    @Deprecated("Legacy back")
    override fun onBackPressed() {
        if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); render() } else super.onBackPressed()
    }
}

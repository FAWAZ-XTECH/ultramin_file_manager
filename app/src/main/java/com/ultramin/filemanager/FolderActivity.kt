package com.ultramin.filemanager

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.view.Gravity
import android.widget.*

class FolderActivity : Activity() {
    private var tree: Uri? = null
    private val stack = mutableListOf<String>()
    private var selected: String? = null
    private var clipboard: String? = null
    private var sourceParent: String? = null
    private var moving = false
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree!!, id)
    private fun current() = stack.lastOrNull() ?: DocumentsContract.getTreeDocumentId(tree!!)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tree = (savedInstanceState?.getString("tree") ?: getSharedPreferences("tree", 0).getString("uri", null))?.let { Uri.parse(it) }
        savedInstanceState?.getStringArrayList("stack")?.let { stack.addAll(it) }
        render()
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("tree", tree?.toString())
        out.putStringArrayList("stack", ArrayList(stack))
    }
    private fun button(s: String, click: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; setOnClickListener { click() }
    }
    private fun choose() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), 10)
        } catch (e: Exception) { toast("Folder picker unavailable") }
    }
    @Deprecated("Legacy result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 10 || resultCode != RESULT_OK) return
        val u = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(u, data.flags and
                (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
            tree = u; stack.clear(); selected = null; clipboard = null
            getSharedPreferences("tree", 0).edit().putString("uri", u.toString()).apply()
            render()
        } catch (e: Exception) { toast("Access denied") }
    }
    private data class Entry(val id: String, val name: String, val type: String)
    private fun children(parent: String): List<Entry> {
        val u = DocumentsContract.buildChildDocumentsUriUsingTree(tree!!, parent)
        val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        val entries = mutableListOf<Entry>()
        contentResolver.query(u, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) entries.add(Entry(c.getString(0), c.getString(1) ?: "Unnamed", c.getString(2) ?: "application/octet-stream"))
        }
        return entries.sortedWith(compareBy<Entry> { it.type != Document.MIME_TYPE_DIR }.thenBy { it.name.lowercase() })
    }
    private fun open(id: String, type: String) {
        try {
            val u = uri(id)
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(u, type)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData = ClipData.newRawUri("File", u)
            startActivity(intent)
        } catch (e: Exception) { toast("No app can open this file") }
    }
    private fun copyEntry(entry: Entry, parent: String, depth: Int = 0) {
        if (depth > 64) throw IllegalStateException("Folder too deep")
        val dest = DocumentsContract.createDocument(contentResolver, uri(parent), entry.type, entry.name)
            ?: throw IllegalStateException("Cannot create")
        if (entry.type == Document.MIME_TYPE_DIR) {
            val id = DocumentsContract.getDocumentId(dest)
            for (child in children(entry.id)) copyEntry(child, id, depth + 1)
        } else {
            contentResolver.openInputStream(uri(entry.id))?.use { input ->
                val output = contentResolver.openOutputStream(dest) ?: throw IllegalStateException("Cannot write")
                output.use { input.copyTo(it) }
            } ?: throw IllegalStateException("Cannot read")
        }
    }
    private fun paste() {
        val id = clipboard ?: return
        val parent = sourceParent ?: return
        val dest = current()
        if (id == dest || stack.contains(id) || parent == dest) { toast("Choose a different folder"); return }
        try {
            val entry = children(parent).firstOrNull { it.id == id } ?: throw IllegalStateException()
            if (moving) {
                DocumentsContract.moveDocument(contentResolver, uri(id), uri(parent), uri(dest))
                    ?: throw IllegalStateException("Move unsupported")
                clipboard = null
            } else copyEntry(entry, dest)
            toast("Done"); render()
        } catch (e: Exception) { toast("Could not complete operation"); render() }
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
        if (stack.isNotEmpty()) root.addView(button("Back") { stack.removeAt(stack.lastIndex); selected = null; render() })
        if (clipboard != null) root.addView(button("Paste here") { paste() })
        if (selected != null) {
            val id = selected!!
            val bar = LinearLayout(this)
            root.addView(bar)
            fun add(s: String, action: () -> Unit) { bar.addView(button(s, action), LinearLayout.LayoutParams(0, -2, 1f)) }
            add("Copy") { clipboard = id; sourceParent = current(); moving = false; selected = null; render(); toast("Copied") }
            add("Cut") { clipboard = id; sourceParent = current(); moving = true; selected = null; render(); toast("Cut") }
            add("Cancel") { selected = null; render() }
            root.addView(button("Rename / Delete / Share") {
                val entry = try { children(current()).firstOrNull { it.id == id } } catch (e: Exception) { null }
                if (entry != null) AlertDialog.Builder(this).setItems(arrayOf("Rename", "Delete", "Share")) { _, which ->
                    when (which) {
                        0 -> {
                            val field = EditText(this).apply { setText(entry.name); selectAll() }
                            AlertDialog.Builder(this).setTitle("Rename").setView(field)
                                .setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ ->
                                    val name = field.text.toString().trim()
                                    if (name.isNotEmpty()) try {
                                        DocumentsContract.renameDocument(contentResolver, uri(id), name)
                                        selected = null; render()
                                    } catch (e: Exception) { toast("Rename not supported") }
                                }.show()
                        }
                        1 -> AlertDialog.Builder(this).setTitle("Delete permanently?")
                            .setMessage(entry.name).setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete") { _, _ ->
                                try {
                                    if (DocumentsContract.deleteDocument(contentResolver, uri(id))) {
                                        selected = null; render()
                                    } else toast("Delete failed")
                                } catch (e: Exception) { toast("Delete not supported") }
                            }.show()
                        2 -> if (entry.type != Document.MIME_TYPE_DIR) try {
                            val u = uri(id)
                            val send = Intent(Intent.ACTION_SEND).setType(entry.type)
                                .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            send.clipData = ClipData.newRawUri("File", u)
                            startActivity(Intent.createChooser(send, "Share file"))
                        } catch (e: Exception) { toast("Cannot share") }
                    }
                }.show()
            })
        }
        root.addView(button("+ New folder") {
            val field = EditText(this).apply { hint = "Folder name" }
            AlertDialog.Builder(this).setTitle("New folder").setView(field).setNegativeButton("Cancel", null)
                .setPositiveButton("Create") { _, _ ->
                    val name = field.text.toString().trim()
                    if (name.isNotEmpty()) try {
                        DocumentsContract.createDocument(contentResolver, uri(current()), Document.MIME_TYPE_DIR, name)
                            ?: throw IllegalStateException()
                        render()
                    } catch (e: Exception) { toast("Cannot create folder") }
                }.show()
        })
        val scroll = ScrollView(this)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        try {
            val entries = children(current())
            for (entry in entries) {
                val folder = entry.type == Document.MIME_TYPE_DIR
                list.addView(TextView(this).apply {
                    text = (if (folder) "📁   " else "📄   ") + entry.name
                    textSize = 17f; setTextColor(0xfff2f5fb.toInt()); gravity = Gravity.CENTER_VERTICAL
                    if (selected == entry.id) setBackgroundColor(0xff214766.toInt())
                    setPadding(dp(12), dp(16), dp(12), dp(16))
                    setOnClickListener {
                        if (selected != null) { selected = if (selected == entry.id) null else entry.id; render() }
                        else if (folder) { stack.add(entry.id); render() } else open(entry.id, entry.type)
                    }
                    setOnLongClickListener { selected = entry.id; render(); true }
                })
            }
            if (entries.isEmpty()) list.addView(TextView(this).apply { text = "Empty folder"; setTextColor(-1) })
        } catch (e: Exception) { list.addView(button("Access expired • Choose folder") { choose() }) }
    }
    @Deprecated("Legacy back")
    override fun onBackPressed() {
        if (selected != null) { selected = null; render() }
        else if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); render() } else super.onBackPressed()
    }
}

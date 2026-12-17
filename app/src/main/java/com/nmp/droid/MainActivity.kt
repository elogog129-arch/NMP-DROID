package com.nmp.droid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.nmp.droid.data.MediaEntry
import com.nmp.droid.data.PlaylistStore
import com.nmp.droid.databinding.ActivityMainBinding
import com.nmp.droid.media.MediaLibrary
import com.nmp.droid.ui.LibraryAdapter
import com.nmp.droid.ui.QueueAdapter
import com.google.android.material.snackbar.Snackbar

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val queue = ArrayList<MediaEntry>()
    private var library: List<MediaEntry> = emptyList()
    private var showQueue = false

    private lateinit var libraryAdapter: LibraryAdapter
    private lateinit var queueAdapter: QueueAdapter

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted.values.any { it }) loadLibrary()
            else updatePermissionNotice()
        }

    private val openFilesLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                addEntries(uris.map { it.toEntry() })
            }
        }

    private val openFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                takePersistablePermission(uri)
                val entries = scanFolder(uri)
                if (entries.isEmpty()) {
                    Snackbar.make(binding.root, R.string.folder_empty, Snackbar.LENGTH_SHORT).show()
                } else {
                    addEntries(entries)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        libraryAdapter = LibraryAdapter(
            onClick = { entry -> enqueue(entry, playNow = false) },
            onLongClick = { entry -> enqueue(entry, playNow = true) }
        )
        queueAdapter = QueueAdapter(
            onClick = { index -> playFromQueue(index) },
            onRemove = { index -> removeFromQueue(index) }
        )

        binding.libraryRecycler.layoutManager = LinearLayoutManager(this)
        binding.libraryRecycler.adapter = libraryAdapter
        binding.queueRecycler.layoutManager = LinearLayoutManager(this)
        binding.queueRecycler.adapter = queueAdapter

        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                from: RecyclerView.ViewHolder,
                to: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = from.bindingAdapterPosition
                val toPos = to.bindingAdapterPosition
                if (fromPos == RecyclerView.NO_POSITION || toPos == RecyclerView.NO_POSITION) {
                    return false
                }
                queueAdapter.move(fromPos, toPos)
                queue.add(toPos, queue.removeAt(fromPos))
                persistQueue()
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val pos = viewHolder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) removeFromQueue(pos)
            }
        })
        touchHelper.attachToRecyclerView(binding.queueRecycler)

        binding.bottomNav.setOnItemSelectedListener { item ->
            showQueue = item.itemId == R.id.nav_queue
            switchTab()
            true
        }

        binding.fab.setOnClickListener {
            if (queue.isEmpty()) {
                Snackbar.make(binding.root, R.string.queue_empty_hint, Snackbar.LENGTH_SHORT).show()
            } else {
                playFromQueue(0)
            }
        }
        binding.fab.setImageResource(R.drawable.ic_play)

        binding.grantButton.setOnClickListener { requestPermissions() }

        val snapshot = PlaylistStore.load(this)
        queue.addAll(snapshot.items)
        queueAdapter.submit(queue)

        switchTab()
        if (hasMediaPermission()) loadLibrary() else requestPermissions()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_add_files -> {
            openFilesLauncher.launch(arrayOf("video/*", "audio/*", "*/*"))
            true
        }
        R.id.action_add_folder -> {
            openFolderLauncher.launch(null)
            true
        }
        R.id.action_clear_queue -> {
            clearQueue()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun switchTab() {
        binding.libraryRecycler.visibility = if (showQueue) View.GONE else View.VISIBLE
        binding.permissionNotice.visibility =
            if (!showQueue && library.isEmpty() && !hasMediaPermission()) View.VISIBLE else View.GONE
        binding.queueRecycler.visibility = if (showQueue) View.VISIBLE else View.GONE
        binding.queueEmpty.visibility =
            if (showQueue && queue.isEmpty()) View.VISIBLE else View.GONE
        binding.fab.visibility = if (showQueue) View.VISIBLE else View.GONE
        invalidateOptionsMenu()
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_clear_queue).isEnabled = queue.isNotEmpty()
        return super.onPrepareOptionsMenu(menu)
    }

    private fun hasMediaPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissions() {
        val permissions = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(permissions)
    }

    private fun loadLibrary() {
        Thread {
            val entries = MediaLibrary.queryAll(this)
            runOnUiThread {
                library = entries
                libraryAdapter.submit(entries)
                updatePermissionNotice()
                if (showQueue) switchTab()
            }
        }.start()
    }

    private fun updatePermissionNotice() {
        binding.permissionNotice.visibility =
            if (library.isEmpty() && !hasMediaPermission()) View.VISIBLE else View.GONE
    }

    private fun Uri.toEntry(): MediaEntry {
        val isVideo = contentResolver.getType(this)?.startsWith("video/")
            ?: guessVideoFromPath(path)
        return MediaEntry(
            uri = toString(),
            title = MediaEntry.titleFromUri(toString()),
            durationMs = 0L,
            isVideo = isVideo
        )
    }

    private fun guessVideoFromPath(path: String?): Boolean {
        val name = path?.lowercase() ?: return false
        return name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".webm") ||
            name.endsWith(".avi") || name.endsWith(".mov") || name.endsWith(".m4v") ||
            name.endsWith(".ts") || name.endsWith(".3gp")
    }

    private fun takePersistablePermission(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
    }

    private fun scanFolder(treeUri: Uri): List<MediaEntry> {
        val entries = ArrayList<MediaEntry>()
        try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null, null, null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    val mime = cursor.getString(mimeCol) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (!isMediaFile(name, mime)) continue
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(
                        treeUri,
                        cursor.getString(idCol)
                    )
                    entries.add(
                        MediaEntry(
                            uri = docUri.toString(),
                            title = name,
                            durationMs = 0L,
                            isVideo = mime.startsWith("video/") || guessVideoFromPath(name)
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        entries.sortBy { it.title.lowercase() }
        return entries
    }

    private fun isMediaFile(name: String, mime: String): Boolean {
        if (mime.startsWith("video/") || mime.startsWith("audio/")) return true
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf(
            "mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "3gp", "flv", "wmv",
            "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav"
        )
    }

    private fun addEntries(entries: List<MediaEntry>) {
        val start = queue.size
        queue.addAll(entries)
        queueAdapter.submit(queue)
        persistQueue()
        switchTab()
        Snackbar.make(
            binding.root,
            getString(R.string.added_to_queue, entries.size),
            Snackbar.LENGTH_SHORT
        ).setAction(R.string.play_now) { playFromQueue(start) }.show()
    }

    private fun enqueue(entry: MediaEntry, playNow: Boolean) {
        if (playNow) {
            val alreadyThere = queue.indexOfFirst { it.uri == entry.uri }
            if (alreadyThere >= 0) {
                playFromQueue(alreadyThere)
                return
            }
            queue.add(entry)
            queueAdapter.submit(queue)
            persistQueue()
            playFromQueue(queue.size - 1)
        } else {
            addEntries(listOf(entry))
        }
    }

    private fun removeFromQueue(index: Int) {
        if (index !in queue.indices) return
        queue.removeAt(index)
        queueAdapter.notifyItemRemoved(index)
        queueAdapter.submit(queue)
        persistQueue()
        switchTab()
    }

    private fun clearQueue() {
        queue.clear()
        queueAdapter.submit(queue)
        persistQueue()
        switchTab()
    }

    private fun persistQueue() {
        PlaylistStore.save(this, queue)
    }

    private fun playFromQueue(index: Int) {
        if (queue.isEmpty()) return
        val intent = Intent(this, PlayerActivity::class.java)
        intent.putExtra(PlayerActivity.EXTRA_START_INDEX, index)
        startActivity(intent)
    }
}

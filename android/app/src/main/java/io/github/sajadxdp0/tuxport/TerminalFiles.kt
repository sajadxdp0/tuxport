package io.github.sajadxdp0.tuxport

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import java.io.IOException
import java.io.InputStream
import kotlin.concurrent.read
import kotlin.concurrent.thread

/** Owns a picker request and its copy across activity recreation, but never process death. */
internal class TerminalFiles(application: Application) : AndroidViewModel(application) {
    data class Result(val paths: List<String>, val failures: List<String>)

    internal data class TreeEntry(val id: String, val displayName: String, val mimeType: String)

    internal interface TreeSource {
        fun root(): TreeEntry
        fun children(documentId: String): List<TreeEntry>
        fun open(documentId: String): InputStream
    }

    private val notifications = MutableLiveData(Unit)
    val changes: LiveData<Unit> get() = notifications

    var copying = false
        private set
    var result: Result? = null
        private set
    private var selecting = false
    private var login = ""
    private var selectedUris = emptyList<Uri>()
    private var selectedTree: Uri? = null
    private val main = Handler(Looper.getMainLooper())

    val occupied: Boolean get() = selecting || copying || selectedUris.isNotEmpty() || selectedTree != null || result != null

    fun begin(login: String): Boolean {
        if (occupied) return false
        this.login = login
        selecting = true
        changed()
        return true
    }

    fun selected(uris: List<Uri>) {
        if (!selecting) return
        selecting = false
        selectedUris = uris.distinct()
        selectedTree = null
        changed()
    }

    fun folderSelected(uri: Uri?) {
        if (!selecting) return
        selecting = false
        selectedUris = emptyList()
        selectedTree = uri
        changed()
    }

    /** Starts a pending copy once; the caller must be resumed with its privacy gate open. */
    fun importSelected(): Boolean {
        val uris = selectedUris
        val tree = selectedTree
        if ((uris.isEmpty() && tree == null) || copying) return false
        val requestedLogin = login
        selectedUris = emptyList()
        selectedTree = null
        copying = true
        changed()
        thread(name = "terminal-import") {
            val imported = if (tree == null) copySelected(uris, requestedLogin) else copyFolder(tree, requestedLogin)
            main.post {
                copying = false
                result = imported
                changed()
            }
        }
        return true
    }

    private fun copySelected(uris: List<Uri>, login: String): Result {
        val context = getApplication<Application>()
        val resolver = context.contentResolver
        val paths = mutableListOf<String>()
        val failures = mutableListOf<String>()
        try {
            Rootfs.access.read {
                if (!Rootfs.isReady(context)) throw IOException("The filesystem is not ready")
                val store = Rootfs.store(context).path
                val account = Rootfs.loginAccount(context, login)
                for (uri in uris) {
                    var name = context.getString(R.string.import_file_name)
                    try {
                        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) name = cursor.getString(0)?.takeIf(String::isNotEmpty) ?: name
                        }
                        val input = resolver.openInputStream(uri)
                            ?: throw IOException("Cannot open the selected file")
                        paths += copyIntoHome(store, account, name, input)
                    } catch (e: Exception) {
                        failures += context.getString(R.string.import_file_failed, name, e.message ?: e.javaClass.simpleName)
                    }
                }
            }
        } catch (e: Exception) {
            failures += e.message ?: e.javaClass.simpleName
        }
        return Result(paths, failures)
    }

    private fun copyFolder(tree: Uri, login: String): Result {
        val context = getApplication<Application>()
        return try {
            Rootfs.access.read {
                if (!Rootfs.isReady(context)) throw IOException("The filesystem is not ready")
                copyFolderIntoHome(
                    Rootfs.store(context).path,
                    Rootfs.loginAccount(context, login),
                    SafTree(context.contentResolver, tree, context.getString(R.string.import_file_name)),
                ) { name, error -> context.getString(R.string.import_file_failed, name, error) }
            }
        } catch (e: Exception) {
            Result(emptyList(), listOf(e.message ?: e.javaClass.simpleName))
        }
    }

    private class SafTree(
        private val resolver: ContentResolver,
        private val tree: Uri,
        private val fallbackName: String,
    ) : TreeSource {
        private val rootId = try {
            DocumentsContract.getTreeDocumentId(tree)
        } catch (e: IllegalArgumentException) {
            throw IOException("The selected URI is not a folder", e)
        }

        override fun root(): TreeEntry {
            val entry = document(DocumentsContract.buildDocumentUriUsingTree(tree, rootId))
            if (entry.mimeType != Document.MIME_TYPE_DIR) throw IOException("The selected item is not a folder")
            return entry
        }

        override fun children(documentId: String): List<TreeEntry> {
            val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
            val cursor = resolver.query(uri, DOCUMENT_COLUMNS, null, null, null)
                ?: throw IOException("The selected folder could not be listed")
            return cursor.use {
                buildList {
                    while (it.moveToNext()) add(entry(it))
                }
            }
        }

        override fun open(documentId: String): InputStream =
            resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, documentId))
                ?: throw IOException("The selected file could not be opened")

        private fun document(uri: Uri): TreeEntry {
            val cursor = resolver.query(uri, DOCUMENT_COLUMNS, null, null, null)
                ?: throw IOException("The selected folder could not be read")
            return cursor.use {
                if (!it.moveToFirst()) throw IOException("The selected folder could not be read")
                entry(it)
            }
        }

        private fun entry(cursor: android.database.Cursor): TreeEntry {
            val id = cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID))
                ?: throw IOException("The file provider returned an invalid document")
            val name = cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME))
                ?.takeIf(String::isNotEmpty) ?: fallbackName
            val mimeType = cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE))
                ?: throw IOException("The file provider returned an invalid document type")
            return TreeEntry(id, name, mimeType)
        }

        private companion object {
            val DOCUMENT_COLUMNS = arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
            )
        }
    }

    fun dismissResult() {
        result = null
        changed()
    }

    private fun changed() { notifications.value = Unit }

    companion object {
        /** Copies a file into [parent], removing only the newly created file if the copy fails. */
        private fun copyIntoDirectory(
            store: String,
            top: String,
            parentEncoded: String,
            parentDisplay: String,
            account: Rootfs.Account,
            displayName: String,
            input: InputStream,
        ): String {
            var created: CreatedPath? = null
            return try {
                input.use {
                    val file = createInHome(store, top, parentEncoded, parentDisplay, account, displayName, false)
                    created = file
                    val fd = Native.browseOpenWrite(store, top, file.encoded, truncate = false, append = false)
                    try {
                        ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.adoptFd(fd)).use { output ->
                            input.copyTo(output)
                            output.flush()
                            output.fd.sync()
                        }
                    } finally {
                        Native.browseWritten(store, top, file.encoded)
                    }
                    file.display
                }
            } catch (e: Exception) {
                created?.let {
                    try {
                        Native.browseRemove(store, top, it.encoded)
                    } catch (cleanup: Exception) {
                        e.addSuppressed(cleanup)
                    }
                }
                throw e
            }
        }

        /** Owns [input]; a failed copy or close removes only the file it created. */
        internal fun copyIntoHome(store: String, account: Rootfs.Account, displayName: String, input: InputStream): String {
            val home = home(account)
            val top = Uri.encode(home, "/")
            return copyIntoDirectory(store, top, top, home, account, displayName, input)
        }

        /**
         * Imports a user-selected Android folder into a new directory in the login account's home.
         * Each failed item is reported while unrelated entries continue to copy.
         */
        internal fun copyFolderIntoHome(
            store: String,
            account: Rootfs.Account,
            source: TreeSource,
            formatFailure: (String, String) -> String = { name, error -> "$name: $error" },
        ): Result {
            val home = home(account)
            val top = Uri.encode(home, "/")
            val root = source.root()
            if (root.mimeType != Document.MIME_TYPE_DIR) throw IOException("The selected item is not a folder")
            val destination = createInHome(store, top, top, home, account, root.displayName, true)
            val seen = mutableSetOf(root.id)
            val failures = mutableListOf<String>()
            val pending = mutableListOf(FolderWork(root.id, destination.encoded, destination.display))

            while (pending.isNotEmpty()) {
                val folder = pending.removeAt(pending.lastIndex)
                val children = try {
                    source.children(folder.documentId)
                } catch (e: Exception) {
                    failures += formatFailure(folder.display, e.message ?: e.javaClass.simpleName)
                    continue
                }
                for (entry in children) {
                    if (!seen.add(entry.id)) {
                        failures += formatFailure(entry.displayName, "The file provider returned a repeated document")
                        continue
                    }
                    if (entry.mimeType == Document.MIME_TYPE_DIR) {
                        try {
                            val child = createInHome(
                                store, top, folder.encoded, folder.display, account, entry.displayName, true,
                            )
                            pending += FolderWork(entry.id, child.encoded, child.display)
                        } catch (e: Exception) {
                            failures += formatFailure(entry.displayName, e.message ?: e.javaClass.simpleName)
                        }
                    } else {
                        try {
                            copyIntoDirectory(
                                store, top, folder.encoded, folder.display, account, entry.displayName, source.open(entry.id),
                            )
                        } catch (e: Exception) {
                            failures += formatFailure(entry.displayName, e.message ?: e.javaClass.simpleName)
                        }
                    }
                }
            }
            return Result(listOf(destination.display), failures)
        }

        private data class CreatedPath(val encoded: String, val display: String)
        private data class FolderWork(val documentId: String, val encoded: String, val display: String)

        private fun home(account: Rootfs.Account): String =
            Documents.canonical("/" + account.home.trim('/'))?.takeIf { it != "/" }
                ?: throw IOException("The login account has no home directory")

        private fun createInHome(
            store: String,
            top: String,
            parentEncoded: String,
            parentDisplay: String,
            account: Rootfs.Account,
            displayName: String,
            directory: Boolean,
        ): CreatedPath {
            val safeName = displayName.map { if (Character.isISOControl(it)) '_' else it }.joinToString("")
            val name = Documents.fileName(safeName, "", directory)
            val created = Native.browseCreate(store, top, parentEncoded, name, directory, account.uid, account.gid)
            val encoded = Documents.child(parentEncoded, created)
            return CreatedPath(encoded, Documents.child(parentDisplay, Documents.displayName(encoded)))
        }

        /** Escapes imported absolute paths as shell arguments without appending a newline. */
        fun clipboardPaths(paths: List<String>): String = paths.joinToString(" ") { path ->
            buildString {
                for (char in path) {
                    if (char.isWhitespace() || char in "\\'\"`$&|;<>*?()[]{}!#~^") append('\\')
                    append(char)
                }
            }
        }
    }
}

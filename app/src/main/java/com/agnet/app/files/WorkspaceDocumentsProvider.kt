package com.agnet.app.files

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import com.agnet.app.App
import java.io.File

/**
 * 把 Agentic 的工作目录（[App.workDir]）通过 SAF（Storage Access Framework）暴露出去，
 * 系统文件管理器的「浏览 / 所有文件」里会多出一个 "Agentic 工作区" 根，
 * 可以直接查看、打开、复制工作区文件（也能新建/重命名/删除）。
 *
 * docId 规则：相对工作区根的路径（"/" 分隔）；"" = 根目录。
 */
class WorkspaceDocumentsProvider : DocumentsProvider() {

    companion object {
        const val AUTHORITY = "com.agnet.app.documents"
        private const val ROOT_ID = "agnet-ws"
        private const val TITLE = "Agentic 工作区"
        private const val DIR_MIME = "vnd.android.document/directory"
        private val ROOT_FLAGS = DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD or
            DocumentsContract.Root.FLAG_SUPPORTS_CREATE or
            DocumentsContract.Root.FLAG_SUPPORTS_RECENTS
    }

    private fun wsRoot(ctx: Context): File =
        (ctx.applicationContext as App).workDir().canonicalFile

    /** docId → 工作区内真实文件；拒绝任何越界（..、符号链接逃出）。 */
    private fun fileForDocId(ctx: Context, docId: String): File {
        val root = wsRoot(ctx)
        var rel = docId.replace('\\', '/').trim { it == '/' }
        if (rel.isEmpty() || rel == ".") rel = ""
        if (rel.isNotEmpty()) {
            for (p in rel.split('/')) {
                if (p == ".." || p == "." || p.isBlank() || p.length > 255) {
                    throw SecurityException("非法 docId: $docId")
                }
            }
        }
        val f = if (rel.isEmpty()) root else File(root, rel).canonicalFile
        if (f != root && !f.path.startsWith(root.path + File.separator)) {
            throw SecurityException("路径越界: $docId")
        }
        return f
    }

    /** 工作区内文件 → docId。 */
    private fun docIdForFile(root: File, f: File): String {
        val rel = root.relativeTo(f)?.path ?: "."
        return if (rel == "." || rel.isEmpty()) "" else rel.replace(File.separatorChar, '/')
    }

    private fun buildDoc(ctx: Context, docId: String): Uri =
        DocumentsContract.buildDocumentUriUsingPath(AUTHORITY, docId)

    private fun uriOf(ctx: Context, parent: File, child: File): Uri =
        buildDoc(ctx, docIdForFile(parent, child))

    private fun mimeOf(f: File): String {
        if (f.isDirectory) return DIR_MIME
        return when (f.extension.lowercase()) {
            "apk" -> "application/vnd.android.package-archive"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "mp4" -> "video/mp4"
            "3gp" -> "video/3gpp"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "txt", "md", "log", "json", "xml", "yaml", "yml", "toml", "ini" -> "text/plain"
            "kt", "java", "py", "c", "cc", "cpp", "h", "hpp", "rs", "go", "js", "ts", "sh", "bat", "rb", "lua", "swift" -> "text/x-src"
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "csv" -> "text/csv"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "tar" -> "application/x-tar"
            "gz" -> "application/gzip"
            "7z", "rar" -> "application/x-compressed"
            "bin", "so", "o", "a" -> "application/octet-stream"
            else -> "application/octet-stream"
        }
    }

    // ------------------------------------------------------------ roots

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val cols = projection ?: arrayOf(
            DocumentsContract.Root.COLUMN_ROOT_ID,
            DocumentsContract.Root.COLUMN_DOCUMENT_URI,
            DocumentsContract.Root.COLUMN_TITLE,
            DocumentsContract.Root.COLUMN_FLAGS,
            DocumentsContract.Root.COLUMN_ICON,
            DocumentsContract.Root.COLUMN_AVAILABLE
        )
        val cursor = MatrixCursor(cols, 1)
        val values = mapOf(
            DocumentsContract.Root.COLUMN_ROOT_ID to ROOT_ID,
            DocumentsContract.Root.COLUMN_DOCUMENT_URI to buildDoc(context, ""),
            DocumentsContract.Root.COLUMN_TITLE to TITLE,
            DocumentsContract.Root.COLUMN_FLAGS to ROOT_FLAGS,
            DocumentsContract.Root.COLUMN_ICON to android.R.drawable.ic_menu_save,
            DocumentsContract.Root.COLUMN_AVAILABLE to true
        )
        cursor.addRow(cols.map { values[it] ?: "" }.toTypedArray())
        return cursor
    }

    override fun createRoot(uri: Uri): Uri = throw UnsupportedOperationException()
    override fun deleteRoot(uri: Uri) = Unit
    override fun ejectRoot(uri: Uri) = Unit
    override fun isRootEjectable(uri: Uri) = false
    override fun isRootAllowingExternalStorage(uri: Uri) = false
    override fun documentUriToResourceName(uri: Uri): String {
        val id = DocumentsContract.getDocumentId(uri)
        return if (id.isEmpty()) "root" else "ws-$id"
    }

    override fun isChildUri(parentUri: Uri, descendantUri: Uri): Boolean {
        val p = DocumentsContract.getDocumentId(parentUri)
        val d = DocumentsContract.getDocumentId(descendantUri)
        if (p.isEmpty()) return true
        return d.startsWith("$p/")
    }

    // ------------------------------------------------------------ documents

    override fun openDocument(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = fileForDocId(context, DocumentsContract.getDocumentId(uri))
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode))
    }

    override fun queryDocument(uri: Uri, projection: Array<out String>?): Cursor {
        val id = DocumentsContract.getDocumentId(uri)
        val f = fileForDocId(context, id)
        if (!f.exists()) throw java.io.FileNotFoundException(id)
        val cols = projection ?: arrayOf(
            DocumentsContract.Document._ID,
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        val cursor = MatrixCursor(cols, 1)
        val values = mapOf(
            DocumentsContract.Document._ID to uri.toString(),
            DocumentsContract.Document.COLUMN_DOCUMENT_ID to id,
            DocumentsContract.Document.COLUMN_MIME_TYPE to mimeOf(f),
            DocumentsContract.Document.COLUMN_DISPLAY_NAME to (if (f.isDirectory) TITLE else f.name)
        )
        cursor.addRow(cols.map { values[it] ?: "" }.toTypedArray())
        return cursor
    }

    override fun queryDocuments(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Cursor {
        val ctx = context
        val dir = fileForDocId(ctx, DocumentsContract.getDocumentId(uri))
        if (!dir.isDirectory) throw java.io.FileNotFoundException(dir.path)
        val cols = projection ?: arrayOf(
            DocumentsContract.Document._ID,
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val cursor = MatrixCursor(cols, 0)
        val children = dir.listFiles()?.sortedWith(
            compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
        ) ?: emptyList()
        for (c in children) {
            val docId = docIdForFile(dir, c)
            val childUri = buildDoc(ctx, docId)
            val values = mapOf(
                DocumentsContract.Document._ID to childUri.toString(),
                DocumentsContract.Document.COLUMN_DOCUMENT_ID to docId,
                DocumentsContract.Document.COLUMN_MIME_TYPE to mimeOf(c),
                DocumentsContract.Document.COLUMN_DISPLAY_NAME to c.name,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED to c.lastModified()
            )
            cursor.addRow(cols.map { values[it] ?: "" }.toTypedArray())
        }
        return cursor
    }

    override fun createDocument(
        parentUri: Uri,
        mimeType: String,
        displayName: String
    ): Uri? {
        val ctx = context
        val dir = fileForDocId(ctx, DocumentsContract.getDocumentId(parentUri))
        if (!dir.isDirectory) return null
        var name = displayName.trim()
            .replace('/', ' ')
            .takeIf { it.isNotEmpty() && it !in listOf(".", "..") } ?: "新建文件"
        val base = name
        var f = File(dir, name)
        var n = 1
        while (f.exists()) {
            val dot = base.lastIndexOf('.')
            val stem = if (dot > 0) base.substring(0, dot) else base
            val ext = if (dot > 0) base.substring(dot) else ""
            f = File(dir, "$stem ($n)$ext")
            n++
        }
        return try {
            if (mimeType == DIR_MIME) f.mkdirs() else f.createTextFile()
            uriOf(ctx, dir, f)
        } catch (e: Exception) {
            null
        }
    }

    override fun deleteDocument(uri: Uri) {
        val ctx = context
        val id = DocumentsContract.getDocumentId(uri)
        val f = fileForDocId(ctx, id)
        if (f == wsRoot(ctx)) throw SecurityException("不能删除工作区根目录")
        if (f.isDirectory) {
            f.deleteRecursively()
        } else {
            f.delete()
        }
    }

    override fun renameDocument(oldUri: Uri, newDisplayName: String): Uri {
        val ctx = context
        val f = fileForDocId(ctx, DocumentsContract.getDocumentId(oldUri))
        if (f == wsRoot(ctx)) throw SecurityException("不能重命名工作区根目录")
        val name = newDisplayName.trim()
            .takeIf { it.isNotEmpty() && it !in listOf(".", "..") } ?: throw SecurityException("名称无效")
        val dest = File(f.parentFile, name)
        if (dest.exists()) throw java.io.IOException("已存在同名文件或目录")
        if (!f.renameTo(dest)) throw java.io.IOException("重命名失败")
        return uriOf(ctx, f.parentFile!!, dest)
    }

    override fun copyDocument(sourceUri: Uri, destParentUri: Uri): Uri {
        val ctx = context
        val src = fileForDocId(ctx, DocumentsContract.getDocumentId(sourceUri))
        val destDir = fileForDocId(ctx, DocumentsContract.getDocumentId(destParentUri))
        if (!destDir.isDirectory) throw java.io.IOException("目标不是目录")
        val base = src.name
        var dest = File(destDir, base)
        var n = 1
        while (dest.exists()) {
            val dot = base.lastIndexOf('.')
            val stem = if (dot > 0) base.substring(0, dot) else base
            val ext = if (dot > 0) base.substring(dot) else ""
            dest = File(destDir, "$stem ($n)$ext")
            n++
        }
        if (src.isDirectory) src.copyRecursively(dest, overwrite = false) else src.copyTo(dest, overwrite = false)
        return uriOf(ctx, destDir, dest)
    }

    override fun moveDocument(sourceUri: Uri, destParentUri: Uri): Uri {
        val ctx = context
        val src = fileForDocId(ctx, DocumentsContract.getDocumentId(sourceUri))
        val destDir = fileForDocId(ctx, DocumentsContract.getDocumentId(destParentUri))
        if (src.parentFile?.absolutePath == destDir.absolutePath) {
            return buildDoc(ctx, DocumentsContract.getDocumentId(sourceUri))
        }
        if (destDir.canonicalFile.path.startsWith(src.canonicalFile.path + File.separator)) {
            throw SecurityException("不能移动到自己内部")
        }
        val dest = File(destDir, src.name)
        if (dest.exists()) throw java.io.IOException("已存在同名文件或目录")
        if (!src.renameTo(dest)) throw java.io.IOException("移动失败")
        return uriOf(ctx, destDir, dest)
    }
}

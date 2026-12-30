package com.agnet.app.files

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import com.agnet.app.App
import java.io.File
import java.io.FileNotFoundException

/**
 * 把 Agentic 的工作目录（[App.workDir]）通过 SAF 暴露给系统文件管理器：
 * 「浏览 / 所有文件」里会出现 "Agentic 工作区" 根，可直接查看/打开/复制工作区文件。
 *
 * 兼容性说明：
 * 编译期的平台 stub 是旧版 DocumentsProvider（String 版抽象方法、缺部分常量），
 * 真机是现代框架（Uri 版方法）。因此：
 * - String 版抽象方法用 `override` 实现（满足 stub 编译），内部委托到核心逻辑；
 * - Uri 版方法按现代签名定义（不带 override，stub 里没有它们），真机框架直接调用；
 * - 游标列名/根标志全部用字面量，不引用 stub 缺失的常量。
 *
 * docId 规则：相对工作区根的路径（'/' 分隔）；"" = 根目录。
 */
class WorkspaceDocumentsProvider : DocumentsProvider() {

    override fun onCreate(): Boolean = true

    companion object {
        const val AUTHORITY = "com.agnet.app.documents"
        private const val ROOT_ID = "agnet-ws"
        private const val TITLE = "Agentic 工作区"
        private const val DIR_MIME = "vnd.android.document/directory"

        // 列名字面量（跨 API 稳定；stub 缺部分常量）
        private val ROOT_COLS = arrayOf("rootId", "documentUri", "title", "flags", "icon", "available")
        private val DOC_COLS = arrayOf("documentId", "mime_type", "display_name", "last_modified")
    }

    private fun ctx(): Context =
        context ?: throw FileNotFoundException("provider not attached")

    /** 读取设置用：未 attach 时返回 null，绝不抛。 */
    private fun ctxOrNull(): Context? = context

    /**
     * 工作区根目录。任何意外（App 还没初始化完、路径不可用）都兜底到 app 私有目录，
     * 保证 provider 的方法调用绝不会把 App 进程打死。
     */
    private fun wsRoot(): File {
        val c = context
        val fallback = File(c?.filesDir ?: File("/data/data/" + (c?.packageName ?: "com.agnet.app")), "workspace")
        val app = c?.applicationContext as? App
        return runCatching {
            (app?.workDir() ?: fallback).apply { mkdirs() }.canonicalFile
        }.getOrNull() ?: fallback.apply { mkdirs() }.canonicalFile
    }

    /**
     * 统一异常守卫：ContentProvider 方法经 binder 从系统进程调入、跑在 App 进程内，
     * 抛未捕获的 RuntimeException/SecurityException 会直接让 App 进程崩溃。
     * 框架只把 FileNotFoundException 当作"合法失败"，所以把一切意外都转成它。
     */
    private inline fun <T> guarded(what: String, block: () -> T): T {
        try {
            return block()
        } catch (e: FileNotFoundException) {
            throw e
        } catch (e: Exception) {
            throw FileNotFoundException("$what: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** docId → 工作区内真实文件；拒绝任何越界（..、符号链接逃出）。 */
    private fun fileForDocId(docId: String): File {
        val root = wsRoot()
        var rel = docId.replace('\\', '/').trim { it == '/' }
        if (rel.isEmpty() || rel == ".") rel = ""
        if (rel.isNotEmpty()) {
            for (p in rel.split('/')) {
                if (p == ".." || p == "." || p.isBlank() || p.length > 255) {
                    throw FileNotFoundException("非法 docId: $docId")
                }
            }
        }
        val f = if (rel.isEmpty()) root else File(root, rel).canonicalFile
        if (f != root && !f.path.startsWith(root.path + File.separator)) {
            throw FileNotFoundException("路径越界: $docId")
        }
        return f
    }

    private fun docIdForFile(root: File, f: File): String {
        val rel = root.relativeTo(f)?.path ?: "."
        return if (rel == "." || rel.isEmpty()) "" else rel.replace(File.separatorChar, '/')
    }

    private fun buildDoc(docId: String): Uri =
        DocumentsContract.buildDocumentUri(AUTHORITY, docId)

    private fun uriOf(parent: File, child: File): Uri =
        buildDoc(docIdForFile(parent, child))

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
            "txt", "md", "log", "json", "xml", "yaml", "yml", "toml", "ini", "csv" -> "text/plain"
            "kt", "java", "py", "c", "cc", "cpp", "h", "hpp", "rs", "go", "js", "ts", "sh", "bat", "rb", "lua", "swift" -> "text/x-src"
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "tar" -> "application/x-tar"
            "gz" -> "application/gzip"
            "bin", "so", "o", "a", "7z", "rar" -> "application/octet-stream"
            else -> "application/octet-stream"
        }
    }

    // ============================================================ roots

    override fun queryRoots(projection: Array<out String>?): Cursor {
        // 只有用户在设置里开启"通过安卓文件管理器查看工作目录"才显示 root；
        // 默认关闭 → 返回空，系统文件管理器不会索引它，任何读取异常也不会打崩 App。
        val enabled = runCatching {
            (ctxOrNull()?.applicationContext as? App)?.settings?.settings?.value?.exposeWorkspaceInFileManager
                ?: false
        }.getOrDefault(false)
        if (!enabled) return MatrixCursor(ROOT_COLS, 0)
        return runCatching {
            val cursor = MatrixCursor(ROOT_COLS, 1)
            val flags = DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD or
                DocumentsContract.Root.FLAG_SUPPORTS_CREATE or
                DocumentsContract.Root.FLAG_SUPPORTS_RECENTS
            cursor.addRow(arrayOf<Any>(ROOT_ID, buildDoc(""), TITLE, flags, 0, true))
            cursor
        }.getOrElse { MatrixCursor(ROOT_COLS, 0) }
    }

    // 现代框架（API 24+）的根管理方法；stub 里没有同名 Uri 版，不带 override
    // 注意：返回 null（"不支持创建根"）而不是抛 UnsupportedOperationException ——
    // 系统文件管理器启动时会探测各 provider 的 root，裸抛未捕获异常会直接打崩 App 进程。
    fun createRoot(uri: Uri): Uri? = null
    fun deleteRoot(uri: Uri) = Unit
    fun ejectRoot(uri: Uri) = Unit
    fun isRootEjectable(uri: Uri) = false
    fun isRootAllowingExternalStorage(uri: Uri) = false
    fun documentUriToResourceName(uri: Uri): String {
        val id = DocumentsContract.getDocumentId(uri)
        return if (id.isEmpty()) "root" else "ws-$id"
    }

    fun isChildUri(parentUri: Uri, descendantUri: Uri): Boolean {
        val p = DocumentsContract.getDocumentId(parentUri)
        val d = DocumentsContract.getDocumentId(descendantUri)
        if (p.isEmpty()) return true
        return d.startsWith("$p/")
    }

    // ============================================================ 核心逻辑

    private fun openFileFor(docId: String, mode: String): ParcelFileDescriptor {
        return guarded("open $docId") {
            val f = fileForDocId(docId)
            ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode))
        }
    }

    private fun singleDocCursor(docId: String, projection: Array<out String>?): Cursor {
        return guarded("query $docId") {
            val f = fileForDocId(docId)
            if (!f.exists()) throw FileNotFoundException(docId)
            val cols = projection ?: DOC_COLS
            val values = mapOf(
                "documentId" to docId,
                "mime_type" to mimeOf(f),
                "display_name" to f.name,
                "last_modified" to f.lastModified()
            )
            val cursor = MatrixCursor(cols, 1)
            cursor.addRow(cols.map { values[it] ?: "" }.toTypedArray())
            cursor
        }
    }

    private fun childrenCursor(parentDocId: String, projection: Array<out String>?, selection: String?): Cursor {
        return guarded("list $parentDocId") {
            val dir = fileForDocId(parentDocId)
            if (!dir.isDirectory) throw FileNotFoundException(dir.path)
            val cols = projection ?: DOC_COLS
            val cursor = MatrixCursor(cols, 0)
            val children = dir.listFiles()?.sortedWith(
                compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
            ) ?: emptyList()
            for (c in children) {
                val values = mapOf(
                    "documentId" to docIdForFile(dir, c),
                    "mime_type" to mimeOf(c),
                    "display_name" to c.name,
                    "last_modified" to c.lastModified()
                )
                cursor.addRow(cols.map { values[it] ?: "" }.toTypedArray())
            }
            cursor
        }
    }

    // ============================================================ stub 要求的 String 版抽象方法

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        return openFileFor(documentId, mode)
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        return singleDocCursor(documentId, projection)
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        selection: String?
    ): Cursor {
        return childrenCursor(parentDocumentId, projection, selection)
    }

    // ============================================================ 现代框架的 Uri 版方法

    fun openDocument(uri: Uri, mode: String): ParcelFileDescriptor =
        openFileFor(DocumentsContract.getDocumentId(uri), mode)

    fun queryDocument(uri: Uri, projection: Array<out String>?): Cursor =
        singleDocCursor(DocumentsContract.getDocumentId(uri), projection)

    fun queryDocuments(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Cursor = childrenCursor(DocumentsContract.getDocumentId(uri), projection, selection)

    fun createDocument(parentUri: Uri, mimeType: String, displayName: String): Uri? {
        return guarded("create") {
            val dir = fileForDocId(DocumentsContract.getDocumentId(parentUri))
            if (!dir.isDirectory) return@guarded null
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
            try {
                if (mimeType == DIR_MIME) f.mkdirs() else f.createNewFile()
                uriOf(dir, f)
            } catch (e: Exception) {
                null
            }
        }
    }

    fun deleteDocument(uri: Uri) {
        guarded("delete") {
            val f = fileForDocId(DocumentsContract.getDocumentId(uri))
            if (f == wsRoot()) throw FileNotFoundException("不能删除工作区根目录")
            if (f.isDirectory) f.deleteRecursively() else f.delete()
        }
    }

    fun renameDocument(oldUri: Uri, newDisplayName: String): Uri {
        return guarded("rename") {
            val f = fileForDocId(DocumentsContract.getDocumentId(oldUri))
            if (f == wsRoot()) throw FileNotFoundException("不能重命名工作区根目录")
            val name = newDisplayName.trim()
                .takeIf { it.isNotEmpty() && it !in listOf(".", "..") }
                ?: throw FileNotFoundException("名称无效")
            val dest = File(f.parentFile, name)
            if (dest.exists()) throw FileNotFoundException("已存在同名文件或目录")
            if (!f.renameTo(dest)) throw FileNotFoundException("重命名失败")
            uriOf(f.parentFile!!, dest)
        }
    }

    fun copyDocument(sourceUri: Uri, destParentUri: Uri): Uri {
        return guarded("copy") {
            val src = fileForDocId(DocumentsContract.getDocumentId(sourceUri))
            val destDir = fileForDocId(DocumentsContract.getDocumentId(destParentUri))
            if (!destDir.isDirectory) throw FileNotFoundException("目标不是目录")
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
            uriOf(destDir, dest)
        }
    }

    fun moveDocument(sourceUri: Uri, destParentUri: Uri): Uri {
        return guarded("move") {
            val src = fileForDocId(DocumentsContract.getDocumentId(sourceUri))
            val destDir = fileForDocId(DocumentsContract.getDocumentId(destParentUri))
            if (src.parentFile?.absolutePath == destDir.absolutePath) {
                return@guarded buildDoc(DocumentsContract.getDocumentId(sourceUri))
            }
            if (destDir.canonicalFile.path.startsWith(src.canonicalFile.path + File.separator)) {
                throw FileNotFoundException("不能移动到自己内部")
            }
            val dest = File(destDir, src.name)
            if (dest.exists()) throw FileNotFoundException("已存在同名文件或目录")
            if (!src.renameTo(dest)) throw FileNotFoundException("移动失败")
            uriOf(destDir, dest)
        }
    }
}

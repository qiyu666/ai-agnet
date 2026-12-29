package com.agnet.app.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agnet.app.App
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class FileKind { TEXT, IMAGE, AUDIO, VIDEO, OTHER }

private val TEXT_EXT = setOf(
    "txt", "md", "markdown", "json", "jsonl", "yaml", "yml", "toml", "ini", "conf", "cfg",
    "xml", "html", "htm", "css", "js", "mjs", "ts", "tsx", "jsx", "py", "kt", "java",
    "gradle", "kts", "groovy", "sh", "bash", "zsh", "c", "h", "cpp", "hpp", "cc", "cs",
    "go", "rs", "rb", "php", "lua", "sql", "csv", "tsv", "log", "env", "properties", "svg",
    "gitignore", "dockerfile", "makefile"
)
private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")
private val AUDIO_EXT = setOf("mp3", "wav", "m4a", "aac", "ogg", "opus", "flac", "amr")
private val VIDEO_EXT = setOf("mp4", "m4v", "webm", "mkv", "mov", "3gp", "avi", "ts")

fun kindOf(file: File): FileKind {
    val ext = file.extension.lowercase()
    return when {
        ext in IMAGE_EXT -> FileKind.IMAGE
        ext in AUDIO_EXT -> FileKind.AUDIO
        ext in VIDEO_EXT -> FileKind.VIDEO
        ext in TEXT_EXT -> FileKind.TEXT
        else -> FileKind.OTHER
    }
}

private fun isTextFile(file: File): Boolean {
    if (kindOf(file) == FileKind.TEXT) return true
    val ext = file.extension.lowercase()
    if (ext != "") return false
    return runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(2048)
            val n = input.read(head)
            for (i in 0 until n) if (head[i] == 0.toByte()) return false
        }
        true
    }.getOrDefault(false)
}

data class FileItem(
    val file: File,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long
)

data class FilesUiState(
    val root: String = "",
    val dir: String = "",
    val items: List<FileItem> = emptyList(),
    val loading: Boolean = true,
    val preview: String? = null,
    val editorText: String = "",
    val editorDirty: Boolean = false,
    val editorTooBig: Boolean = false,
    val editorError: String? = null,
    val message: String? = null,
    val error: String? = null,
    /** 内部剪贴板：被复制的文件/目录绝对路径（粘贴到当前目录）。 */
    val copiedPath: String? = null
) {
    fun titlePath(): String {
        if (root.isEmpty() || dir.isEmpty()) return "/"
        return if (dir.startsWith(root)) dir.removePrefix(root).ifBlank { "/" } else dir
    }
    fun previewTextFile(): Boolean = preview?.let { isTextFile(File(it)) } ?: false
}

class FilesViewModel(private val app: App) : ViewModel() {
    private val _ui = MutableStateFlow(FilesUiState())
    val ui: StateFlow<FilesUiState> = _ui.asStateFlow()
    private val root: File get() = app.workDir()

    fun onEnter() {
        val r = root.absolutePath
        if (_ui.value.root != r) {
            _ui.update { it.copy(root = r, dir = r, preview = null, loading = true) }
        }
        refresh()
    }

    fun refresh() {
        val cur = _ui.value
        val r = root.absolutePath
        val dir = if (cur.dir.isBlank() || cur.dir == cur.root) r else cur.dir
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                File(dir).listFiles()?.map {
                    FileItem(it, it.name, it.isDirectory, it.length(), it.lastModified())
                }?.sortedWith(
                    compareByDescending<FileItem> { it.isDir }.thenBy { it.name.lowercase() }
                ) ?: emptyList()
            }
            _ui.update { it.copy(root = r, dir = dir, items = items, loading = false) }
        }
    }

    fun openDir(dir: File) {
        if (!dir.isDirectory) return
        if (!dir.canonicalPath.startsWith(root.canonicalPath)) {
            _ui.update { it.copy(error = "只能访问工作目录内的文件") }
            return
        }
        _ui.update { it.copy(dir = dir.absolutePath, loading = true, error = null, message = null) }
        refresh()
    }

    fun goUp() {
        val cur = File(_ui.value.dir)
        val rootCanon = root.canonicalPath
        val curCanon = cur.canonicalPath
        if (curCanon == rootCanon) return
        val parent = cur.parentFile
        if (parent != null && parent.canonicalPath.startsWith(rootCanon)) {
            openDir(parent)
        } else {
            openDir(root)
        }
    }

    fun canGoUp(): Boolean = File(_ui.value.dir).canonicalPath != root.canonicalPath

    fun openFile(file: File) {
        _ui.update {
            it.copy(
                preview = file.absolutePath,
                editorText = "",
                editorDirty = false,
                editorTooBig = false,
                editorError = null,
                message = null,
                error = null
            )
        }
        if (!isTextFile(file)) return
        viewModelScope.launch {
            val tooBig = withContext(Dispatchers.IO) { file.length() > 2_000_000 }
            if (tooBig) {
                _ui.update { it.copy(editorTooBig = true) }
                return@launch
            }
            val text = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrNull() }
            if (text == null) _ui.update { it.copy(editorError = "读取失败（可能是二进制文件）") }
            else _ui.update { it.copy(editorText = text) }
        }
    }

    fun closePreview() = _ui.update {
        it.copy(
            preview = null,
            editorText = "",
            editorDirty = false,
            editorTooBig = false,
            editorError = null
        )
    }

    fun setEditorText(value: String) = _ui.update { it.copy(editorText = value, editorDirty = true) }

    fun saveEditor() {
        val path = _ui.value.preview ?: return
        val text = _ui.value.editorText
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { File(path).writeText(text); true }.getOrDefault(false)
            }
            _ui.update { it.copy(editorDirty = false, message = if (ok) "已保存" else null, error = if (ok) null else "保存失败") }
        }
    }

    fun rename(file: File, newName: String) {
        val name = newName.trim()
        if (name.isEmpty() || name.contains("/") || name == "." || name == "..") {
            _ui.update { it.copy(error = "文件名无效") }
            return
        }
        val dest = File(file.parentFile, name)
        if (dest.exists() && dest != file) {
            _ui.update { it.copy(error = "已存在同名文件或目录") }
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { file.renameTo(dest) }
            val cur = _ui.value
            val previewInRenamed = cur.preview?.let {
                it == file.absolutePath || it.startsWith(file.absolutePath + File.separator)
            } == true
            val dirInRenamed = cur.dir == file.absolutePath || cur.dir.startsWith(file.absolutePath + File.separator)
            _ui.update {
                it.copy(
                    preview = if (previewInRenamed) it.preview!!.replaceFirst(file.absolutePath, dest.absolutePath) else it.preview,
                    dir = if (dirInRenamed) root.absolutePath else it.dir,
                    message = if (ok) "已重命名为 $name" else null,
                    error = if (ok) null else "重命名失败"
                )
            }
            refresh()
        }
    }

    fun delete(file: File) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                if (file.isDirectory) file.deleteRecursively() else file.delete()
            }
            val cur = _ui.value
            val previewIn = cur.preview?.let {
                it == file.absolutePath || it.startsWith(file.absolutePath + File.separator)
            } == true
            val dirIn = cur.dir == file.absolutePath || cur.dir.startsWith(file.absolutePath + File.separator)
            _ui.update {
                it.copy(
                    preview = if (previewIn) null else it.preview,
                    dir = if (dirIn) root.absolutePath else it.dir,
                    message = if (ok) "已删除 ${file.name}" else null,
                    error = if (ok) null else "删除失败"
                )
            }
            refresh()
        }
    }

    fun createFile(name: String) {
        val n = name.trim()
        if (n.isEmpty() || n.contains("/")) {
            _ui.update { it.copy(error = "文件名无效") }
            return
        }
        val dir = File(_ui.value.dir)
        val f = File(dir, n)
        if (f.exists()) {
            _ui.update { it.copy(error = "已存在同名文件") }
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { f.writeText(""); true }.getOrDefault(false) }
            _ui.update { it.copy(message = if (ok) "已创建 $n" else null, error = if (ok) null else "创建失败") }
            refresh()
        }
    }

    fun createDir(name: String) {
        val n = name.trim()
        if (n.isEmpty() || n.contains("/")) {
            _ui.update { it.copy(error = "目录名无效") }
            return
        }
        val dir = File(_ui.value.dir)
        val f = File(dir, n)
        if (f.exists()) {
            _ui.update { it.copy(error = "已存在同名目录") }
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { f.mkdirs() }
            _ui.update { it.copy(message = if (ok) "已创建 $n" else null, error = if (ok) null else "创建失败") }
            refresh()
        }
    }

    /** 复制（内部剪贴板）：粘贴时可放到任意目录。 */
    fun copyFile(file: File) {
        if (!file.exists()) {
            _ui.update { it.copy(error = "文件不存在或已被移动") }
            return
        }
        _ui.update { it.copy(copiedPath = file.absolutePath, message = "已复制 ${file.name}（在任意目录长按→粘贴）", error = null) }
    }

    /** 粘贴：把剪贴板里的文件/目录拷贝到当前目录，重名自动加序号。 */
    fun paste() {
        val srcPath = _ui.value.copiedPath ?: return
        val src = File(srcPath)
        if (!src.exists()) {
            _ui.update { it.copy(copiedPath = null, error = "剪贴板里的文件已不存在，已清除") }
            return
        }
        val dir = File(_ui.value.dir)
        if (dir.canonicalFile == src.canonicalFile || dir.canonicalFile.path.startsWith(src.canonicalFile.path + File.separator)) {
            _ui.update { it.copy(error = "不能粘贴到自己内部") }
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val base = src.name
                var dest = File(dir, base)
                var n = 1
                val extSep = base.lastIndexOf('.')
                val stem = if (src.isFile && extSep > 0) base.substring(0, extSep) else base
                val ext = if (src.isFile && extSep > 0) base.substring(extSep) else ""
                while (dest.exists()) {
                    dest = File(dir, "$stem ($n)$ext")
                    n++
                }
                if (src.isDirectory) src.copyRecursively(dest, overwrite = false) else src.copyTo(dest, overwrite = false)
                true
            }
            _ui.update { it.copy(message = if (ok) "已粘贴为 ${src.name}" else null, error = if (ok) null else "粘贴失败") }
            refresh()
        }
    }

    /** 把修改时间更新为现在（touch）。 */
    fun touch(file: File) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { file.setLastModified(System.currentTimeMillis()) }
            _ui.update { it.copy(message = if (ok) "已把 ${file.name} 的修改时间更新为现在" else null, error = if (ok) null else "修改失败") }
            refresh()
        }
    }

    fun clearMessage() = _ui.update { it.copy(message = null, error = null) }
}

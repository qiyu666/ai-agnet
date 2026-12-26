package com.agnet.app.dev

import android.content.Context
import android.os.Build
import android.system.Os
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

/** A rootfs installed under filesDir/roots that proot can boot into. */
data class InstalledRoot(
    val name: String,
    val label: String,
    val sizeBytes: Long,
    val active: Boolean
)

/** A downloadable rootfs preset with one URL per mirror. */
data class RootfsPreset(
    val id: String,
    val label: String,
    val approxMb: Int,
    val urls: Map<String, String>
)

object RootfsPresets {
    val mirrorNames: Map<String, String> = mapOf(
        "tuna" to "清华镜像",
        "aliyun" to "阿里云",
        "direct" to "官方源"
    )

    val all: List<RootfsPreset> = listOf(
        RootfsPreset(
            id = "alpine",
            label = "Alpine 3.21",
            approxMb = 4,
            urls = mapOf(
                "tuna" to "https://mirrors.tuna.tsinghua.edu.cn/alpine/v3.21/releases/aarch64/alpine-minirootfs-3.21.0-aarch64.tar.gz",
                "aliyun" to "https://mirrors.aliyun.com/alpine/v3.21/releases/aarch64/alpine-minirootfs-3.21.0-aarch64.tar.gz"
            )
        ),
        RootfsPreset(
            id = "ubuntu",
            label = "Ubuntu 24.04",
            approxMb = 30,
            urls = mapOf(
                "tuna" to "https://mirrors.tuna.tsinghua.edu.cn/ubuntu-cdimage/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz",
                "aliyun" to "https://mirrors.aliyun.com/ubuntu-cdimage/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz"
            )
        ),
        RootfsPreset(
            id = "arch",
            label = "Arch Linux ARM",
            approxMb = 830,
            urls = mapOf(
                "direct" to "http://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz"
            )
        )
    )

    val custom = RootfsPreset(id = "custom", label = "自定义 URL", approxMb = 0, urls = emptyMap())

    fun byId(id: String): RootfsPreset = all.firstOrNull { it.id == id } ?: custom
}

/**
 * Downloads, extracts and manages proot root filesystems on-device.
 *
 * The bundled proot binary (jniLibs/arm64-v8a/libproot.so) executes commands inside a rootfs
 * with `proot -0 -r <rootfs>`; the app's workspace is bind-mounted at /root/workspace.
 */
class RootfsManager(context: Context) {
    private val appContext: Context = context.applicationContext
    val rootsDir: File = File(appContext.filesDir, "roots").apply { mkdirs() }
    private val cacheDir: File = appContext.cacheDir

    fun list(active: String = ""): List<InstalledRoot> {
        val dirs = rootsDir.listFiles { f -> f.isDirectory && !f.name.endsWith(".tmp") } ?: return emptyList()
        return dirs.map { d ->
            InstalledRoot(name = d.name, label = readLabel(d), sizeBytes = cachedSize(d), active = d.name == active)
        }.sortedWith(compareByDescending<InstalledRoot> { it.active }.thenBy { it.name })
    }

    /**
     * Download [url] and install it as rootfs [target]. [onProgress] receives (done, total, phase)
     * and is invoked from an IO thread.
     */
    suspend fun install(
        label: String,
        target: String,
        url: String,
        onProgress: (done: Long, total: Long, phase: String) -> Unit
    ): Result<InstalledRoot> = withContext(Dispatchers.IO) {
        Result.runCatching {
            val dest = File(rootsDir, target)
            if (dest.exists()) error("已存在同名 rootfs「$target」，请先删除再安装")
            val tmp = File(cacheDir, "rootfs-download.part")
            if (tmp.exists()) tmp.delete()

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Agentic/1.1 (Android)")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("下载失败：HTTP $code")
                val total = conn.contentLengthLong
                val need = if (total > 0) total * 2 + 64L * 1024 * 1024 else 0L
                if (need > 0 && appContext.filesDir.usableSpace < need) {
                    error("存储空间不足：需要约 ${need / 1048576} MB 可用空间")
                }
                var done = 0L
                var lastReport = 0L
                onProgress(0L, total, "下载中…")
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(128 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (done - lastReport >= 512 * 1024 || (total > 0 && done >= total)) {
                                lastReport = done
                                onProgress(done, total, "下载中…")
                            }
                        }
                    }
                }
                onProgress(done, total, "解压中…")
                val staging = File(rootsDir, "$target.tmp")
                if (staging.exists()) staging.deleteRecursively()
                FileInputStream(tmp).use { input -> extractArchive(input, staging) }
                tmp.delete()
                postInstall(staging, label)
                if (!staging.renameTo(dest)) error("安装失败：无法移动解压后的目录")
                val size = measureSize(dest)
                runCatching { File(dest, ".agnet-size").writeText(size.toString()) }
                onProgress(1L, 1L, "安装完成")
                InstalledRoot(name = target, label = label, sizeBytes = size, active = false)
            } finally {
                runCatching { conn.disconnect() }
            }
        }
    }

    fun delete(name: String): Boolean {
        val dir = File(rootsDir, name)
        if (!dir.exists()) return false
        return dir.deleteRecursively()
    }

    fun rootDir(name: String): File = File(rootsDir, name)

    // ------------------------------------------------------------ internals

    private fun readLabel(dir: File): String =
        runCatching { File(dir, ".agnet-rootfs").takeIf { it.exists() }?.readText() }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: guessLabel(dir)

    private fun guessLabel(dir: File): String = when {
        File(dir, "etc/alpine-release").exists() -> "Alpine"
        File(dir, "etc/debian_version").exists() -> "Debian"
        File(dir, "etc/os-release").exists() -> runCatching {
            File(dir, "etc/os-release").readLines()
                .firstOrNull { it.startsWith("PRETTY_NAME=") }
                ?.substringAfter("=")?.trim('"')
        }.getOrNull() ?: "Linux"
        else -> "Linux"
    }

    private fun cachedSize(dir: File): Long {
        val cached = runCatching { File(dir, ".agnet-size").readText().toLong() }.getOrNull()
        if (cached != null && cached > 0) return cached
        val size = measureSize(dir)
        runCatching { File(dir, ".agnet-size").writeText(size.toString()) }
        return size
    }

    private fun measureSize(dir: File): Long {
        var sum = 0L
        dir.walkTopDown().forEach { if (it.isFile) sum += it.length() }
        return sum
    }

    private fun postInstall(dest: File, label: String) {
        listOf("root", "root/workspace", "tmp", "home", "dev", "proc", "sys").forEach {
            File(dest, it).mkdirs()
        }
        runCatching {
            val resolv = File(dest, "etc/resolv.conf")
            if (!resolv.exists() || resolv.length() == 0L) {
                resolv.parentFile?.mkdirs()
                resolv.writeText("nameserver 223.5.5.5\nnameserver 8.8.8.8\n")
            }
        }
        runCatching { File(dest, ".agnet-rootfs").writeText(label) }
    }

    private fun extractArchive(input: InputStream, dest: File) {
        val bi = BufferedInputStream(input)
        bi.mark(8)
        val head = ByteArray(6)
        val n = bi.read(head)
        bi.reset()
        val decompressed: InputStream = when {
            n >= 2 && head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte() ->
                GzipCompressorInputStream(bi)
            n >= 6 && head[0] == 0xfd.toByte() && head[1] == 0x37.toByte() &&
                head[2] == 0x7a.toByte() && head[3] == 0x58.toByte() && head[4] == 0x5a.toByte() ->
                XZCompressorInputStream(bi)
            n >= 3 && head[0] == 'B'.code.toByte() && head[1] == 'Z'.code.toByte() &&
                head[2] == 'h'.code.toByte() -> BZip2CompressorInputStream(bi)
            else -> error("不支持的压缩格式（支持 .tar.gz / .tar.xz / .tar.bz2）")
        }
        dest.mkdirs()
        val rootPrefix = dest.canonicalPath + File.separator
        TarArchiveInputStream(decompressed).use { tar ->
            var entry = tar.nextEntry
            while (entry != null) {
                val name = entry.name.trimStart('/')
                if (name.isNotEmpty() && name != ".") {
                    val out = File(dest, name)
                    val canon = out.canonicalFile
                    if (canon.path.startsWith(rootPrefix)) {
                        when {
                            entry.isDirectory -> {
                                canon.mkdirs()
                                canon.setExecutable(true, true)
                            }
                            entry.isSymbolicLink -> {
                                canon.parentFile?.mkdirs()
                                canon.delete()
                                runCatching { Os.symlink(entry.linkName, canon.absolutePath) }
                            }
                            entry.isLink -> {
                                val linkTarget = File(dest, entry.linkName.trimStart('/'))
                                canon.parentFile?.mkdirs()
                                canon.delete()
                                runCatching { Os.link(linkTarget.absolutePath, canon.absolutePath) }
                            }
                            else -> {
                                canon.parentFile?.mkdirs()
                                FileOutputStream(canon).use { o -> tar.copyTo(o, 128 * 1024) }
                                canon.setReadable(true, true)
                                canon.setWritable(true, true)
                                if (entry.mode and 0b001_000_000 != 0) canon.setExecutable(true, true)
                            }
                        }
                    }
                }
                entry = tar.nextEntry
            }
        }
    }
}

package com.example.agnet.tools

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/** A rootfs that proot can boot into, stored under <filesDir>/roots/. */
data class InstalledRoot(
    val name: String,
    val distro: String,
    val arch: String,
    val path: String,
    val sizeBytes: Long,
    val builtin: Boolean
)

/**
 * Manages on-device proot root filesystems.
 *
 * - Bundles a minimal Alpine (aarch64) rootfs from the APK assets and extracts it on first use.
 * - Downloads distro rootfs tarballs (Alpine / Arch / Debian / Ubuntu) from a mirror and extracts
 *   them, so the terminal screen can run them with `proot -0 -r <path>`.
 */
class RootfsManager(private val context: Context) {

    val rootsDir: File = File(context.filesDir, "roots").apply { mkdirs() }

    private val MIRRORS = mapOf(
        "tuna" to "https://mirrors.tuna.tsinghua.edu.cn",
        "aliyun" to "https://mirrors.aliyun.com"
    )

    private val downloading = AtomicBoolean(false)

    fun rootPath(name: String): File = File(rootsDir, name)

    fun listInstalled(): List<InstalledRoot> {
        val out = mutableListOf<InstalledRoot>()
        rootsDir.listFiles { f -> f.isDirectory }?.forEach { d ->
            out.add(InstalledRoot(d.name, guessDistro(d), guessArch(d), d.absolutePath, dirSize(d), d.name == "alpine-aarch64"))
        }
        return out.sortedByDescending { it.builtin }
    }

    /** Extract the bundled Alpine rootfs into rootsDir if not already present. */
    fun ensureBundledAlpine(): InstalledRoot? {
        val target = rootPath("alpine-aarch64")
        if (target.exists()) return InstalledRoot("alpine-aarch64", "Alpine", "aarch64", target.absolutePath, dirSize(target), true)
        // The asset open is inside the guard so a missing/corrupt asset can never crash the caller.
        return runCatching {
            context.assets.open("roots/alpine-aarch64.tar.gz").use { src ->
                extractTar(src, "gz", target)
            }
            InstalledRoot("alpine-aarch64", "Alpine", "aarch64", target.absolutePath, dirSize(target), true)
        }.getOrNull()
    }

    /**
     * Download a distro rootfs tarball from a mirror and extract it into [target].
     * [onProgress] gets (done, total) byte counts (total may be 0 when unknown).
     */
    suspend fun download(
        distro: String,
        mirror: String,
        customUrl: String,
        target: String,
        onProgress: (Long, Long) -> Unit
    ): Result<InstalledRoot> = withContext(Dispatchers.IO) {
        if (!downloading.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("已有下载进行中"))
        }
        Result.runCatching {
            val url = resolveUrl(distro, mirror, customUrl)
            val archiveExt = extensionOf(url)
            val tmp = File(rootsDir, target + "." + archiveExt + ".part")
            tmp.parentFile?.mkdirs()
            val conn = java.net.URL(url).openConnection()
            conn.connectTimeout = 30_000
            conn.readTimeout = 60_000
            conn.connect()
            val total = conn.contentLength.toLong()
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { out ->
                    var done = 0L
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done % (512L * 1024) < buf.size) onProgress(done, total)
                    }
                }
            }
            onProgress(total, total)
            val dest = rootPath(target)
            FileInputStream(tmp).use { extractTar(it, archiveExt, dest) }
            tmp.delete()
            InstalledRoot(target, distro, "auto", dest.absolutePath, dirSize(dest), false)
        }.also { downloading.set(false) }
    }

    fun delete(root: String): Boolean {
        val f = rootPath(root)
        if (!f.exists()) return false
        return f.deleteRecursively()
    }

    private fun resolveUrl(distro: String, mirror: String, customUrl: String): String {
        if (customUrl.isNotBlank()) return customUrl.trim()
        val base = MIRRORS[mirror] ?: MIRRORS["tuna"]!!
        return when (distro.lowercase()) {
            "alpine" -> "$base/alpine/v3.21/releases/aarch64/alpine-minirootfs-3.21.0-aarch64.tar.gz"
            // Best-effort templates; if a mirror 404s, use the 自定义下载地址 field instead.
            "arch" -> "$base/archlinux/relarch/aarch64/2024.12.01-aarch64-linux.tar.gz"
            "ubuntu" -> "$base/ubuntu-base/noble/ubuntu-base-24.04-base-arm64.tar.gz"
            "debian" -> "$base/debian-base/bookworm-12.12-arm64.tar.gz"
            else -> throw IllegalArgumentException("未知发行版: $distro")
        }
    }

    private fun extensionOf(url: String): String {
        val lower = url.substringAfterLast('/')
        return when {
            lower.endsWith(".tar.xz") || lower.endsWith(".xz") -> "xz"
            lower.endsWith(".tar.bz2") || lower.endsWith(".bz2") -> "bz2"
            else -> "gz"
        }
    }

    private fun openDecompressed(input: InputStream, ext: String): InputStream = when (ext) {
        "xz" -> XZCompressorInputStream(input)
        "bz2" -> BZip2CompressorInputStream(input)
        else -> GzipCompressorInputStream(input)
    }

    private fun extractTar(input: InputStream, ext: String, dest: File) {
        dest.parentFile?.mkdirs()
        openDecompressed(input, ext).use { decompressed ->
            TarArchiveInputStream(decompressed).use { tar ->
                var next = tar.nextEntry
                while (next != null) {
                    val entry = next
                    val out = File(dest, entry.name)
                    val canon = runCatching { out.canonicalFile }.getOrNull()
                    if (canon != null && !canon.path.startsWith(dest.canonicalFile.path)) {
                        next = tar.nextEntry
                        continue
                    }
                    when {
                        entry.isDirectory -> out.mkdirs()
                        entry.isSymbolicLink -> runCatching {
                            out.parentFile?.mkdirs()
                            out.delete()
                            createSymlink(out, entry.linkName)
                        }
                        else -> {
                            out.parentFile?.mkdirs()
                            FileOutputStream(out).use { o ->
                                val buf = ByteArray(65536)
                                var n = tar.read(buf)
                                while (n > 0) { o.write(buf, 0, n); n = tar.read(buf) }
                            }
                        }
                    }
                    next = tar.nextEntry
                }
            }
        }
    }

    private fun createSymlink(target: File, link: String) {
        // android.system.Os.symlink(path, link) is the on-Android way to create symlinks
        // inside a (non-root) app's private storage.
        runCatching {
            val os = Class.forName("android.system.Os").getMethod("symlink", String::class.java, String::class.java)
            os.invoke(null, link, target.absolutePath)
        }
        // Best-effort: if symlink fails, drop a text stub so the tree is still traversable.
        runCatching {
            if (!target.exists()) target.writeText(link)
        }
    }

    private fun guessDistro(root: File): String {
        if (File(root, "etc/alpine-release").exists()) return "Alpine"
        if (File(root, "etc/debian_version").exists()) return "Debian"
        if (File(root, "etc/os-release").exists()) {
            return runCatching {
                val id = File(root, "etc/os-release").readLines().firstOrNull { it.startsWith("ID=") }
                    ?.substringAfter("=")?.trim('"') ?: "Linux"
                id
            }.getOrDefault("Linux")
        }
        return "Linux"
    }

    private fun guessArch(root: File): String {
        val lib = File(root, "lib")
        return when {
            File(root, "usr/lib/lsb").exists() -> "amd64"
            File(root, "lib64").exists() -> "aarch64"
            lib.exists() -> "auto"
            else -> "auto"
        }
    }

    private fun dirSize(dir: File): Long {
        var sum = 0L
        dir.walkTopDown().filter { it.isFile }.forEach { sum += it.length() }
        return sum
    }

    companion object {
        /** Distros offered in the download UI, with the arch they're intended for. */
        val DISTROS = listOf("Alpine", "Arch", "Ubuntu", "Debian")
        val MIRROR_NAMES = listOf("tuna" to "清华大学", "aliyun" to "阿里云")
    }
}

/** Tool: list installed proot rootfs and which one is active. */
object ListRootsTool : Tool {
    override val name = "list_roots"
    override val description = "列出已安装的 proot rootfs 及当前默认。"
    override val parameters = Schema.obj()

    override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput {
        val m = RootfsManager(ctx.appContext)
        val active = ctx.settings.activeRoot
        val roots = m.listInstalled()
        if (roots.isEmpty()) return ToolOutput("尚未安装任何 rootfs，可在设置里下载。")
        val sb = StringBuilder()
        roots.forEach { r ->
            sb.append("- ").append(r.name).append(" [").append(r.distro)
                .append("/").append(r.arch).append("]")
            if (r.name == active) sb.append(" (默认)")
            sb.append("  ").append(r.path).append('\n')
        }
        return ToolOutput("已安装 rootfs:\n" + sb.toString())
    }
}

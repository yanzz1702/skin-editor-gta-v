package com.gtaskin.editor

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestStorageAccessIfNeeded()

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            addJavascriptInterface(StorageBridge(), "AndroidBridge")
            loadUrl("file:///android_asset/www/index.html")
        }

        setContentView(webView)
    }

    private fun requestStorageAccessIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:${this@MainActivity.packageName}")
                    }
                    startActivity(intent)
                } catch (_: Exception) {
                    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(fallback)
                }
            }
        }
    }

    inner class StorageBridge {
        private val workRoot = File(Environment.getExternalStorageDirectory(), "SKIN_EDITOR_WORK")
        private val preparedDir = File(workRoot, "prepared")
        private val outputRoot = File(workRoot, "output")
        private var lastTargetPath: String = ""

        @JavascriptInterface
        fun listDir(dirPath: String): String {
            val arr = JSONArray()
            try {
                val target = File(dirPath)
                if (target.exists() && target.isDirectory) {
                    val items = target.listFiles()?.sortedWith(
                        compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }
                    ) ?: emptyList()

                    for (f in items) {
                        val obj = JSONObject()
                        obj.put("name", f.name)
                        obj.put("is_dir", f.isDirectory)
                        arr.put(obj)
                    }
                }
            } catch (_: Exception) {
            }
            return arr.toString()
        }

        @JavascriptInterface
        fun scanRpf(rpfPath: String): String {
            val out = JSONObject()
            val entries = linkedSetOf<String>()
            var scannedFiles = 0
            try {
                val target = File(rpfPath.trim())
                if (!target.exists()) {
                    out.put("ok", false)
                    out.put("error", "Jalur target tidak ditemukan: $rpfPath")
                    out.put("entries", JSONArray())
                    return out.toString()
                }

                if (target.isFile) {
                    FileInputStream(target).use { fis ->
                        val maxBytes = 4 * 1024 * 1024
                        val buf = ByteArray(minOf(maxBytes.toLong(), target.length()).toInt())
                        var totalRead = 0
                        while (totalRead < buf.size) {
                            val r = fis.read(buf, totalRead, buf.size - totalRead)
                            if (r <= 0) break
                            totalRead += r
                        }
                        val sb = StringBuilder()
                        for (i in 0 until totalRead) {
                            val b = buf[i].toInt() and 0xFF
                            if (b in 32..126 || b == 95 || b == 46) {
                                sb.append(b.toChar())
                            } else {
                                if (sb.length in 4..90) {
                                    val tok = sb.toString().trim()
                                    val allowedExt = listOf(".yft", ".ytd", ".ydd", ".ymt", ".rpf", ".xml")
                                    val isAsset = allowedExt.any { ext -> tok.endsWith(ext, ignoreCase = true) } &&
                                        tok.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == '.' }
                                    if (isAsset) {
                                        entries.add(tok)
                                        val baseName = tok.substringBeforeLast(".")
                                        if (baseName.isNotBlank()) entries.add(baseName)
                                    }
                                }
                                sb.setLength(0)
                            }
                        }
                    }
                    scannedFiles = 1
                } else if (target.isDirectory) {
                    val queue = ArrayDeque<Pair<File, Int>>()
                    queue.add(target to 0)
                    var dirsChecked = 0
                    while (queue.isNotEmpty() && dirsChecked < 150) {
                        val (dir, depth) = queue.removeFirst()
                        dirsChecked++
                        val children = dir.listFiles() ?: continue
                        for (child in children) {
                            val clean = child.name.substringBeforeLast(".")
                            if (clean.isNotBlank() && !clean.startsWith(".")) {
                                entries.add(clean)
                            }
                            if (child.isFile) scannedFiles++
                            if (child.isDirectory && depth < 3) {
                                queue.add(child to (depth + 1))
                            }
                        }
                    }
                }

                val arr = JSONArray()
                entries.sortedBy { it.lowercase() }.take(300).forEach { arr.put(it) }
                out.put("ok", true)
                out.put("scanned_files", scannedFiles)
                out.put("entries", arr)
            } catch (e: Exception) {
                out.put("ok", false)
                out.put("error", e.message ?: "Gagal memindai target")
                out.put("entries", JSONArray())
            }
            return out.toString()
        }

        @JavascriptInterface
        fun prepareSkin(jsonStr: String): String {
            return try {
                val obj = JSONObject(jsonStr)
                val sourcePath = obj.optString("sourcePath", "").trim()
                val ped = obj.optString("ped", "").trim()
                val prefix = obj.optString("prefix", "").trim()
                val targetCode = if (prefix.isNotEmpty()) prefix else ped

                if (sourcePath.isEmpty()) return "Gagal: Jalur file/folder mod kosong"
                if (targetCode.isEmpty()) return "Gagal: Pilih atau isi nama karakter target dulu"

                val src = File(sourcePath)
                if (!src.exists()) return "Gagal: File/folder mod tidak ditemukan"

                if (preparedDir.exists()) preparedDir.deleteRecursively()
                preparedDir.mkdirs()

                var copiedCount = 0
                val validSkinExts = listOf(".ydd", ".yft", ".ymt", ".ytd")

                if (src.isFile) {
                    val rawExt = if ('.' in src.name) "." + src.name.substringAfterLast(".").lowercase() else ""
                    val finalName = if (rawExt in validSkinExts) {
                        "${targetCode}${rawExt}"
                    } else {
                        "${targetCode}_${src.name}"
                    }
                    copyFileStream(src, File(preparedDir, finalName))
                    copiedCount = 1
                } else if (src.isDirectory) {
                    val files = src.walkTopDown().filter { it.isFile }.toList()
                    for (f in files) {
                        val ext = if ('.' in f.name) "." + f.name.substringAfterLast(".").lowercase() else ""
                        val destName = if (ext in validSkinExts) {
                            "${targetCode}${ext}"
                        } else {
                            "${targetCode}_${f.name}"
                        }
                        copyFileStream(f, File(preparedDir, destName))
                        copiedCount++
                    }
                }

                "Siap ($copiedCount file) di ${preparedDir.absolutePath} dengan nama target '$targetCode'"
            } catch (e: Exception) {
                "Gagal menyiapkan file: ${e.message}"
            }
        }


        @JavascriptInterface
        fun autoInstallMod(jsonStr: String): String {
            return try {
                val obj = JSONObject(jsonStr)
                val sourcePath = obj.optString("sourcePath", "").trim()
                val modName = obj.optString("modName", "").trim()
                val targetPath = obj.optString("targetPath", "").trim()

                if (modName.isEmpty()) return "Gagal: Ketik dulu nama mod/karakter (contoh: furina)"
                if (sourcePath.isEmpty()) return "Gagal: Pilih dulu folder atau file mod"

                val src = File(sourcePath)
                if (!src.exists()) return "Gagal: Sumber mod tidak ditemukan"

                lastTargetPath = targetPath

                // 1. Cadangan .bak otomatis jika target ada
                var bakMsg = "tanpa file target .bak"
                if (targetPath.isNotEmpty()) {
                    val tFile = File(targetPath)
                    if (tFile.exists() && tFile.isFile) {
                        val bakFile = File(tFile.parentFile, "${tFile.name}.bak")
                        if (!bakFile.exists()) {
                            copyFileStream(tFile, bakFile)
                            bakMsg = "cadangan ${bakFile.name} dibuat"
                        } else {
                            bakMsg = "cadangan ${bakFile.name} sudah ada"
                        }
                    }
                }

                // 2. Siapkan folder kerja & folder dlcpacks tujuan
                val dlcpacksDir = File(
                    Environment.getExternalStorageDirectory(),
                    "GAME/GTA V/com.thegwchr.fuzzy/files/game/mods/update/android/dlcpacks/$modName"
                )
                val outModDir = File(outputRoot, modName)

                if (preparedDir.exists()) preparedDir.deleteRecursively()
                if (outModDir.exists()) outModDir.deleteRecursively()
                preparedDir.mkdirs()
                outModDir.mkdirs()
                dlcpacksDir.mkdirs()

                val skinExts = listOf(".ydd", ".yft", ".ymt", ".ytd")
                var count = 0

                if (src.isFile) {
                    val ext = if ('.' in src.name) "." + src.name.substringAfterLast(".").lowercase() else ""
                    val finalName = if (ext in skinExts) "${modName}${ext}" else "${modName}_${src.name}"
                    copyFileStream(src, File(preparedDir, finalName))
                    copyFileStream(src, File(outModDir, finalName))
                    copyFileStream(src, File(dlcpacksDir, finalName))
                    count = 1
                } else if (src.isDirectory) {
                    val files = src.walkTopDown().filter { it.isFile }.toList()
                    for (f in files) {
                        val ext = if ('.' in f.name) "." + f.name.substringAfterLast(".").lowercase() else ""
                        val finalName = if (ext in skinExts) "${modName}${ext}" else f.name
                        copyFileStream(f, File(preparedDir, finalName))
                        copyFileStream(f, File(outModDir, finalName))
                        copyFileStream(f, File(dlcpacksDir, finalName))
                        count++
                    }
                }

                "Selesai ($count file) untuk '$modName' -> dlcpacks/$modName ($bakMsg)"
            } catch (e: Exception) {
                "Gagal pasang otomatis: ${e.message}"
            }
        }

        @JavascriptInterface
        fun installSkin(jsonStr: String): String {
            return try {
                val obj = JSONObject(jsonStr)
                val targetPath = obj.optString("targetPath", "").trim()
                val ped = obj.optString("ped", "skin_target").trim().ifEmpty { "skin_target" }
                lastTargetPath = targetPath

                if (!preparedDir.exists() || preparedDir.walkTopDown().none { it.isFile }) {
                    return "Gagal: Tidak ada file di folder siapan (${preparedDir.absolutePath})"
                }

                var backupInfo = "tidak ada file target untuk dicadangkan"
                if (targetPath.isNotEmpty()) {
                    val targetFile = File(targetPath)
                    if (targetFile.exists() && targetFile.isFile) {
                        val bakFile = File(targetFile.parentFile, "${targetFile.name}.bak")
                        if (!bakFile.exists()) {
                            copyFileStream(targetFile, bakFile)
                            backupInfo = "cadangan baru dibuat: ${bakFile.name}"
                        } else {
                            backupInfo = "cadangan ${bakFile.name} sudah tersedia"
                        }
                    }
                }

                val outDir = File(outputRoot, ped)
                if (outDir.exists()) outDir.deleteRecursively()
                outDir.mkdirs()

                var exported = 0
                preparedDir.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(preparedDir).path
                    val outFile = File(outDir, rel)
                    outFile.parentFile?.mkdirs()
                    copyFileStream(f, outFile)
                    exported++
                }

                "Terekspor $exported file ke ${outDir.absolutePath} ($backupInfo). Gunakan file output ini untuk repack/injeksi ke RPF7."
            } catch (e: Exception) {
                "Gagal memasang/mengekspor: ${e.message}"
            }
        }

        @JavascriptInterface
        fun clearPrepared(): String {
            return try {
                if (preparedDir.exists()) {
                    preparedDir.deleteRecursively()
                }
                "Folder siapan (${preparedDir.absolutePath}) dibersihkan"
            } catch (e: Exception) {
                "Gagal membersihkan siapan: ${e.message}"
            }
        }

        @JavascriptInterface
        fun restoreBackup(): String {
            return try {
                if (lastTargetPath.isEmpty()) {
                    return "Tidak ada jalur target terakhir yang tercatat"
                }
                val targetFile = File(lastTargetPath)
                val bakFile = File(targetFile.parentFile, "${targetFile.name}.bak")
                if (!bakFile.exists()) {
                    return "File cadangan ${bakFile.name} tidak ditemukan"
                }
                copyFileStream(bakFile, targetFile)
                "Berhasil memulihkan ${targetFile.name} dari ${bakFile.name}"
            } catch (e: Exception) {
                "Gagal memulihkan .bak: ${e.message}"
            }
        }

        private fun copyFileStream(src: File, dst: File) {
            dst.parentFile?.mkdirs()
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
        }
    }
}

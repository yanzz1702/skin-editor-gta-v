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
        fun prepareSkin(jsonStr: String): String {
            return "Siapan dicatat di perangkat"
        }

        @JavascriptInterface
        fun installSkin(jsonStr: String): String {
            return "Proses pasang dicatat di perangkat"
        }

        @JavascriptInterface
        fun clearPrepared(): String {
            return "Siapan dibersihkan"
        }

        @JavascriptInterface
        fun restoreBackup(): String {
            return "Cadangan dipulihkan"
        }
    }
}

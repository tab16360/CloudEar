package com.storybox.launcher.cloud

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.storybox.launcher.StoryBoxApp
import com.storybox.launcher.databinding.ActivityQuarkLoginBinding
import com.storybox.launcher.model.SourceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class QuarkLoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQuarkLoginBinding
    private val cloudStore by lazy { StoryBoxApp.instance.cloudStore }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQuarkLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnQuarkBack.setOnClickListener { finish() }
        binding.btnExtractCookie.setOnClickListener { extractAndVerifyCookie() }
        binding.btnManualCookie.setOnClickListener { showManualCookieDialog() }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(binding.webViewQuark, true)

        binding.webViewQuark.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            // 使用桌面端 UA，避免夸克识别为手机浏览器而强制提示“立即下载 App”
            userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        }
        binding.webViewQuark.webChromeClient = WebChromeClient()
        binding.webViewQuark.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val c = collectQuarkCookies()
                if (c.contains("__pus=") || c.contains("__puus=")) {
                    binding.tvQuarkHint.text = "✅ 已检测到夸克登录态！请点击右上角「完成导入」"
                }
            }
        }
        binding.webViewQuark.loadUrl("https://pan.quark.cn/")
    }

    private fun collectQuarkCookies(): String {
        val cm = CookieManager.getInstance()
        cm.flush()
        val parts = listOfNotNull(
            cm.getCookie("https://pan.quark.cn"),
            cm.getCookie("https://drive-pc.quark.cn"),
            cm.getCookie("https://quark.cn")
        )
        val map = linkedMapOf<String, String>()
        for (raw in parts) {
            raw.split(";").forEach { kv ->
                val idx = kv.indexOf('=')
                if (idx > 0) {
                    map[kv.substring(0, idx).trim()] = kv.substring(idx + 1).trim()
                }
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun extractAndVerifyCookie() {
        val cookie = collectQuarkCookies()
        if (cookie.isBlank()) {
            Toast.makeText(this, "暂未检测到夸克登录 Cookie，请先完成登录", Toast.LENGTH_SHORT).show()
            return
        }
        verifyAndSaveCookie(cookie)
    }

    private fun showManualCookieDialog() {
        val et = EditText(this).apply {
            hint = "粘贴从浏览器复制的夸克 Cookie（含 __pus / __puus）"
            setPadding(40, 28, 40, 28)
        }
        AlertDialog.Builder(this)
            .setTitle("手动导入夸克 Cookie")
            .setView(et)
            .setPositiveButton("验证并导入") { _, _ ->
                val raw = et.text.toString().trim()
                if (raw.isNotEmpty()) verifyAndSaveCookie(raw)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun verifyAndSaveCookie(cookie: String) {
        binding.tvQuarkHint.text = "⏳ 正在验证夸克网盘连接..."
        CoroutineScope(Dispatchers.Main).launch {
            try {
                withContext(Dispatchers.IO) {
                    QuarkClient.listFolder(cookie, "0")
                }
                val cfg = CloudSourceConfig(
                    id = UUID.randomUUID().toString(),
                    type = SourceType.QUARK,
                    name = "我的夸克网盘",
                    cookie = cookie
                )
                cloudStore.saveSource(cfg)
                Toast.makeText(this@QuarkLoginActivity, "✅ 夸克网盘绑定成功！", Toast.LENGTH_SHORT).show()
                startActivity(
                    Intent(this@QuarkLoginActivity, CloudBrowserActivity::class.java)
                        .putExtra("source_id", cfg.id)
                )
                finish()
            } catch (e: Exception) {
                binding.tvQuarkHint.text = "❌ 验证失败：${e.message}"
                Toast.makeText(this@QuarkLoginActivity, e.message ?: "验证失败", Toast.LENGTH_LONG).show()
            }
        }
    }
}

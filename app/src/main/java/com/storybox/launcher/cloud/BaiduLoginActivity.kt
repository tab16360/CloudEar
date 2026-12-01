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
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.storybox.launcher.StoryBoxApp
import com.storybox.launcher.databinding.ActivityBaiduLoginBinding
import com.storybox.launcher.model.SourceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class BaiduLoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBaiduLoginBinding
    private val cloudStore by lazy { StoryBoxApp.instance.cloudStore }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBaiduLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBaiduBack.setOnClickListener { finish() }
        binding.btnBaiduExtract.setOnClickListener { extractAndVerifyCookie() }
        binding.btnBaiduManual.setOnClickListener { showManualDialog() }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(binding.webViewBaidu, true)

        binding.webViewBaidu.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString =
                "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        }
        binding.webViewBaidu.webChromeClient = WebChromeClient()
        binding.webViewBaidu.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val c = collectBaiduCookies()
                if (c.contains("BDUSS=")) {
                    binding.tvBaiduHint.text = "✅ 已检测到百度网盘登录态！请点击右上角「完成导入」"
                }
            }
        }
        // 直达百度移动端纯净登录页（避免落地宣传页找不到登录框）
        binding.webViewBaidu.loadUrl(
            "https://wappass.baidu.com/passport/?login&tpl=netdisk&u=https%3A%2F%2Fpan.baidu.com%2Fdisk%2Fmain"
        )
    }

    private fun collectBaiduCookies(): String {
        val cm = CookieManager.getInstance()
        cm.flush()
        val parts = listOfNotNull(
            cm.getCookie("https://pan.baidu.com"),
            cm.getCookie("https://baidu.com"),
            cm.getCookie("https://passport.baidu.com")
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
        val cookie = collectBaiduCookies()
        if (!cookie.contains("BDUSS=")) {
            Toast.makeText(this, "尚未检测到登录态（BDUSS），请先完成百度账号登录", Toast.LENGTH_LONG).show()
            return
        }
        verifyAndSave(cookie = cookie, accessToken = "")
    }

    private fun showManualDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 24, 44, 12)
        }
        val etCookie = EditText(this).apply {
            hint = "方式A：粘贴百度网盘 Cookie（含 BDUSS 和 STOKEN）"
        }
        val etToken = EditText(this).apply {
            hint = "方式B（可选）：或填入开放平台 AccessToken"
        }
        box.addView(etCookie)
        box.addView(etToken)

        AlertDialog.Builder(this)
            .setTitle("手动导入百度网盘凭据")
            .setView(box)
            .setPositiveButton("验证并导入") { _, _ ->
                val cookie = etCookie.text.toString().trim()
                val token = etToken.text.toString().trim()
                if (cookie.isEmpty() && token.isEmpty()) {
                    Toast.makeText(this, "请至少填写 Cookie 或 AccessToken", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                verifyAndSave(cookie = cookie, accessToken = token)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun verifyAndSave(cookie: String, accessToken: String) {
        binding.tvBaiduHint.text = "⏳ 正在验证百度网盘连接..."
        val cfg = CloudSourceConfig(
            id = UUID.randomUUID().toString(),
            type = SourceType.BAIDU,
            name = "我的百度网盘",
            cookie = cookie,
            accessToken = accessToken
        )
        CoroutineScope(Dispatchers.Main).launch {
            try {
                withContext(Dispatchers.IO) {
                    BaiduPanClient.listFolder(cfg, "/")
                }
                cloudStore.saveSource(cfg)
                Toast.makeText(this@BaiduLoginActivity, "✅ 百度网盘绑定成功！", Toast.LENGTH_SHORT).show()
                startActivity(
                    Intent(this@BaiduLoginActivity, CloudBrowserActivity::class.java)
                        .putExtra("source_id", cfg.id)
                )
                finish()
            } catch (e: Exception) {
                binding.tvBaiduHint.text = "❌ 验证失败：${e.message}"
                Toast.makeText(this@BaiduLoginActivity, e.message ?: "验证失败", Toast.LENGTH_LONG).show()
            }
        }
    }
}

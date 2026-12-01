package com.storybox.launcher

import android.app.ActivityManager
import android.app.TimePickerDialog
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.storybox.launcher.cloud.CloudSourcesActivity
import com.storybox.launcher.databinding.ActivityParentControlBinding
import com.storybox.launcher.update.ReleaseInfo
import com.storybox.launcher.update.UpdateManager
import java.io.File
import kotlin.concurrent.thread

class ParentControlActivity : AppCompatActivity() {

    companion object {
        private const val REQ_ROLE_HOME = 201
    }

    private lateinit var binding: ActivityParentControlBinding
    private val prefs by lazy { StoryBoxApp.instance.prefs }
    private var latestRelease: ReleaseInfo? = null
    private var pendingInstallApk: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityParentControlBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnParentBack.setOnClickListener { finish() }
        binding.btnSetDefaultHome.setOnClickListener {
            if (isDefaultHomeApp()) {
                openHomeSettings()
            } else {
                requestDefaultHomeApp()
            }
        }
        binding.btnToggleScreenPin.setOnClickListener {
            if (isScreenPinned()) {
                try {
                    stopLockTask()
                    Toast.makeText(this, "已解除屏幕固定", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "请使用系统手势/按键解除屏幕固定", Toast.LENGTH_SHORT).show()
                }
                binding.root.postDelayed({ refreshUi() }, 300)
            } else if (!isSystemAppPinningEnabled()) {
                AlertDialog.Builder(this)
                    .setTitle("需要先开启系统「应用固定」")
                    .setMessage(
                        "当前手机尚未打开系统的「应用固定 / 屏幕固定」开关。\n\n" +
                            "请点击「去开启」→ 在安全设置中打开「应用固定」（建议同时勾选「取消固定前要求验证密码」），返回后再点一次即可固定！"
                    )
                    .setPositiveButton("去开启") { _, _ ->
                        try {
                            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                        } catch (_: Exception) {
                            startActivity(Intent(Settings.ACTION_SETTINGS))
                        }
                    }
                    .setNeutralButton("直接尝试固定") { _, _ ->
                        launchMainAndPin()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            } else {
                launchMainAndPin()
            }
        }
        binding.tvPinHint.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        binding.btnManageCloudSources.setOnClickListener {
            startActivity(Intent(this, CloudSourcesActivity::class.java))
        }

        // 1. 每日时长控制
        binding.switchDailyLimit.setOnCheckedChangeListener { _, isChecked ->
            prefs.dailyLimitEnabled = isChecked
            refreshUi()
        }
        binding.btnLimit30.setOnClickListener { applyDailyLimit(30) }
        binding.btnLimit60.setOnClickListener { applyDailyLimit(60) }
        binding.btnLimit90.setOnClickListener { applyDailyLimit(90) }
        binding.btnLimit120.setOnClickListener { applyDailyLimit(120) }
        binding.btnLimitCustom.setOnClickListener { showCustomLimitDialog() }

        binding.btnBonus15.setOnClickListener {
            prefs.todayBonusMinutes += 15
            Toast.makeText(this, "已临时加时 15 分钟", Toast.LENGTH_SHORT).show()
            refreshUi()
        }
        binding.btnBonus30.setOnClickListener {
            prefs.todayBonusMinutes += 30
            Toast.makeText(this, "已临时加时 30 分钟", Toast.LENGTH_SHORT).show()
            refreshUi()
        }
        binding.btnResetToday.setOnClickListener {
            prefs.resetTodayUsage()
            Toast.makeText(this, "今日已听时长已清零", Toast.LENGTH_SHORT).show()
            refreshUi()
        }

        // 2. 夜间禁听时段
        binding.switchBedtime.setOnCheckedChangeListener { _, isChecked ->
            prefs.bedtimeEnabled = isChecked
            refreshUi()
        }
        binding.tvBedtimeRange.setOnClickListener {
            pickBedtimeRange()
        }

        // 3. 最大音量保护
        binding.switchMaxVolume.setOnCheckedChangeListener { _, isChecked ->
            prefs.maxVolumeEnabled = isChecked
            refreshUi()
        }
        binding.seekMaxVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = 30 + progress
                prefs.maxVolumePercent = pct
                binding.tvMaxVolumeLabel.text = "最高音量限制：$pct%"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // 4. 修改 PIN、检查更新与退出桌面
        val (_, curVerName) = UpdateManager.getCurrentVersionInfo(this)
        binding.tvAppVersion.text = "当前版本：v$curVerName"
        binding.btnCheckUpdate.setOnClickListener {
            val cached = latestRelease
            val (curCode, curName) = UpdateManager.getCurrentVersionInfo(this)
            if (cached != null && UpdateManager.isNewer(cached, curCode, curName)) {
                showUpdateAvailableDialog(cached)
            } else {
                checkForUpdates(silent = false)
            }
        }
        binding.btnChangePin.setOnClickListener { showChangePinDialog() }
        binding.btnOpenSystemSettings.setOnClickListener {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
        binding.btnExitToHuaweiHome.setOnClickListener {
            openHomeSettings()
        }

        refreshUi()
        checkForUpdates(silent = true)
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
        val pending = pendingInstallApk
        if (pending != null && pending.exists() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls())
        ) {
            pendingInstallApk = null
            UpdateManager.installApk(this, pending)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ROLE_HOME) {
            refreshUi()
            if (isDefaultHomeApp()) {
                Toast.makeText(this, "已将小云朵设为默认儿童桌面", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun isDefaultHomeApp(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val res = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return res?.activityInfo?.packageName == packageName
    }

    private fun requestDefaultHomeApp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(
                        roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME),
                        REQ_ROLE_HOME
                    )
                    return
                } catch (_: Exception) {
                }
            }
        }
        openHomeSettings()
    }

    private fun openHomeSettings() {
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            Toast.makeText(this, "在默认主屏幕应用中选择即可切换桌面", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun launchMainAndPin() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_REQUEST_PIN, true)
        }
        startActivity(intent)
        finish()
    }

    private fun isSystemAppPinningEnabled(): Boolean {
        val sysVal = try {
            Settings.System.getInt(contentResolver, "lock_to_app_enabled", 0)
        } catch (_: Exception) {
            0
        }
        if (sysVal == 1) return true
        val secVal = try {
            Settings.Secure.getInt(contentResolver, "lock_to_app_enabled", 0)
        } catch (_: Exception) {
            0
        }
        return secVal == 1
    }

    private fun isScreenPinned(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
        } else {
            @Suppress("DEPRECATION")
            am.isInLockTaskMode
        }
    }

    private fun refreshUi() {
        val isHome = isDefaultHomeApp()
        val isPinned = isScreenPinned()
        val homeLine = if (isHome) {
            "✅ 默认桌面：已设为默认桌面（上滑不退出）"
        } else {
            "⚠️ 默认桌面：尚未设为默认桌面（上滑会返回原桌面）"
        }
        val pinLine = if (isPinned) {
            "✅ 屏幕固定：已固定（已锁住上滑/多任务/下拉栏）"
        } else {
            "○ 屏幕固定：未开启（可锁住上滑和多任务）"
        }
        binding.tvLockStatus.text = "$homeLine\n$pinLine"
        binding.btnSetDefaultHome.text = if (isHome) {
            "已设为默认桌面（点击切换）"
        } else {
            "设为默认儿童桌面"
        }
        binding.btnToggleScreenPin.text = if (isPinned) {
            "解除屏幕固定"
        } else {
            "开启屏幕固定（防上滑）"
        }

        val usedMin = (prefs.todayUsedSeconds / 60).toInt()
        if (!prefs.dailyLimitEnabled) {
            binding.tvUsageSummary.text = "今日已听 $usedMin 分钟 · 当前不限时长"
        } else {
            val remMin = ((prefs.getRemainingSecondsToday() + 59) / 60).toInt()
            val totalLimit = prefs.dailyLimitMinutes + prefs.todayBonusMinutes
            val bonusTag = if (prefs.todayBonusMinutes > 0) "（含加时 ${prefs.todayBonusMinutes}）" else ""
            binding.tvUsageSummary.text =
                "今日已听 $usedMin 分钟 · 限额 $totalLimit 分钟$bonusTag · 剩余 $remMin 分钟"
        }
        binding.switchDailyLimit.isChecked = prefs.dailyLimitEnabled

        binding.switchBedtime.isChecked = prefs.bedtimeEnabled
        binding.tvBedtimeRange.text = String.format(
            "当前禁听时段：%02d:%02d - %02d:%02d（点击修改）",
            prefs.bedtimeStartHour, prefs.bedtimeStartMinute,
            prefs.bedtimeEndHour, prefs.bedtimeEndMinute
        )

        binding.switchMaxVolume.isChecked = prefs.maxVolumeEnabled
        binding.seekMaxVolume.progress = (prefs.maxVolumePercent - 30).coerceIn(0, 70)
        binding.tvMaxVolumeLabel.text = "最高音量限制：${prefs.maxVolumePercent}%"
    }

    private fun applyDailyLimit(minutes: Int) {
        prefs.dailyLimitMinutes = minutes
        prefs.todayBonusMinutes = 0
        prefs.dailyLimitEnabled = true
        refreshUi()
        Toast.makeText(this, "每日时长已设为 $minutes 分钟", Toast.LENGTH_SHORT).show()
    }

    private fun showCustomLimitDialog() {
        val input = EditText(this).apply {
            hint = "请输入分钟数（1 - 600）"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.dailyLimitMinutes.toString())
            setSelection(text.length)
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("自定义每日时长（分钟）")
            .setView(input)
            .setPositiveButton("确定") { _, _ ->
                val mins = input.text.toString().trim().toIntOrNull()
                if (mins != null && mins in 1..600) {
                    applyDailyLimit(mins)
                } else {
                    Toast.makeText(this, "请输入 1 到 600 之间的数字", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pickBedtimeRange() {
        TimePickerDialog(this, { _, sh, sm ->
            prefs.bedtimeStartHour = sh
            prefs.bedtimeStartMinute = sm
            TimePickerDialog(this, { _, eh, em ->
                prefs.bedtimeEndHour = eh
                prefs.bedtimeEndMinute = em
                refreshUi()
                Toast.makeText(this, "夜间禁听时段已更新", Toast.LENGTH_SHORT).show()
            }, prefs.bedtimeEndHour, prefs.bedtimeEndMinute, true).apply {
                setTitle("选择结束时间")
                show()
            }
        }, prefs.bedtimeStartHour, prefs.bedtimeStartMinute, true).apply {
            setTitle("选择开始禁听时间")
            show()
        }
    }

    private fun checkForUpdates(silent: Boolean) {
        if (!silent) {
            binding.btnCheckUpdate.isEnabled = false
            binding.btnCheckUpdate.text = "正在检查更新..."
        }
        val (curCode, curName) = UpdateManager.getCurrentVersionInfo(this)
        thread {
            val release = UpdateManager.checkLatestRelease()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                binding.btnCheckUpdate.isEnabled = true
                if (release == null) {
                    binding.btnCheckUpdate.text = "检查应用更新（国内加速线路）"
                    if (!silent) {
                        Toast.makeText(this, "暂时连不上更新服务器，请稍后再试", Toast.LENGTH_LONG).show()
                    }
                    return@runOnUiThread
                }
                latestRelease = release
                if (UpdateManager.isNewer(release, curCode, curName)) {
                    binding.btnCheckUpdate.text = "✨ 发现新版本 v${release.versionName}（点击更新）"
                    if (!silent) {
                        showUpdateAvailableDialog(release)
                    }
                } else {
                    binding.btnCheckUpdate.text = "检查应用更新（已是最新 v$curName）"
                    if (!silent) {
                        Toast.makeText(
                            this,
                            "当前已是最新版本 v$curName（${release.sourceLabel}）",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun showUpdateAvailableDialog(release: ReleaseInfo) {
        val msg = buildString {
            append("最新版本：v${release.versionName}\n")
            append("检测线路：${release.sourceLabel}\n")
            if (release.notes.isNotBlank()) {
                append("\n更新内容：\n")
                append(release.notes.take(400))
            }
        }
        AlertDialog.Builder(this)
            .setTitle("☁️ 发现新版本 v${release.versionName}")
            .setMessage(msg)
            .setPositiveButton("立即下载安装") { _, _ ->
                startDownloadAndInstall(release)
            }
            .setNegativeButton("暂不更新", null)
            .show()
    }

    private fun startDownloadAndInstall(release: ReleaseInfo) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 36, 56, 24)
        }
        val tvStatus = TextView(this).apply {
            text = "正在连接国内加速线路..."
            textSize = 14f
        }
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 24 }
        }
        container.addView(tvStatus)
        container.addView(progressBar)

        val dialog = AlertDialog.Builder(this)
            .setTitle("正在下载 CloudEar v${release.versionName}")
            .setView(container)
            .setCancelable(false)
            .show()

        thread {
            val result = UpdateManager.downloadApk(this, release) { downloaded, total, mirrorLabel ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val dlMb = downloaded / (1024.0 * 1024.0)
                    if (total > 0) {
                        val totalMb = total / (1024.0 * 1024.0)
                        val pct = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                        progressBar.isIndeterminate = false
                        progressBar.progress = pct
                        tvStatus.text = String.format(
                            "线路：%s · %.1f / %.1f MB (%d%%)",
                            mirrorLabel, dlMb, totalMb, pct
                        )
                    } else {
                        progressBar.isIndeterminate = true
                        tvStatus.text = String.format("线路：%s · 已下载 %.1f MB", mirrorLabel, dlMb)
                    }
                }
            }
            runOnUiThread {
                dialog.dismiss()
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { apkFile ->
                    val started = UpdateManager.installApk(this, apkFile)
                    if (!started) {
                        pendingInstallApk = apkFile
                        Toast.makeText(
                            this,
                            "请允许「安装未知应用」，授权后返回将自动继续安装",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.onFailure { err ->
                    AlertDialog.Builder(this)
                        .setTitle("下载失败")
                        .setMessage(err.message ?: "请检查网络后重试")
                        .setPositiveButton("重试") { _, _ -> startDownloadAndInstall(release) }
                        .setNegativeButton("关闭", null)
                        .show()
                }
            }
        }
    }

    private fun showChangePinDialog() {
        val input = EditText(this).apply {
            hint = "请输入新 PIN（4-8位数字）"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("修改家长 PIN 密码")
            .setView(input)
            .setPositiveButton("保存") { _, _ ->
                val newPin = input.text.toString().trim()
                if (newPin.length in 4..8) {
                    prefs.parentPin = newPin
                    Toast.makeText(this, "PIN 密码已更新", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "请输入 4-8 位数字", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }
}

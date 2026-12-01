package com.storybox.launcher

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.IBinder
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.storybox.launcher.data.StoryRepository
import com.storybox.launcher.databinding.ActivityMainBinding
import com.storybox.launcher.databinding.ItemAlbumCardBinding
import com.storybox.launcher.model.StoryAlbum
import com.storybox.launcher.service.StoryPlaybackService
import java.util.Calendar

class MainActivity : AppCompatActivity(), StoryPlaybackService.Listener {

    companion object {
        const val EXTRA_REQUEST_PIN = "extra_request_pin"
    }

    private lateinit var binding: ActivityMainBinding
    private val prefs by lazy { StoryBoxApp.instance.prefs }
    private var albums: List<StoryAlbum> = emptyList()
    private var playbackService: StoryPlaybackService? = null
    private var bound = false
    private var pendingPinRequest = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as StoryPlaybackService.LocalBinder
            playbackService = binder.getService().also { it.addListener(this@MainActivity) }
            bound = true
            refreshUi()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            playbackService = null
            bound = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val spanCount = if (resources.configuration.screenWidthDp >= 600) 3 else 2
        binding.rvAlbums.layoutManager = GridLayoutManager(this, spanCount)

        binding.btnParentLock.setOnClickListener {
            Toast.makeText(this, "请爸爸妈妈长按锁图标进入家长设置", Toast.LENGTH_SHORT).show()
        }
        binding.btnParentLock.setOnLongClickListener {
            showParentPinDialog()
            true
        }
        binding.btnRestParentUnlock.setOnClickListener {
            showParentPinDialog()
        }

        binding.continueCard.setOnClickListener {
            openOrResumeLastTrack()
        }
        binding.btnContinuePlay.setOnClickListener {
            val svc = playbackService
            if (svc != null && svc.currentTrack != null) {
                svc.togglePlayPause()
            } else {
                openOrResumeLastTrack()
            }
        }

        ensureStoragePermission()
        val intent = Intent(this, StoryPlaybackService::class.java)
        startService(intent)
        bindService(intent, connection, Context.BIND_AUTO_CREATE)

        // Android 13-17 预测性返回手势适配：儿童桌面首页屏蔽返回键，避免误退出
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // 留在儿童首页
            }
        })

        if (getIntent()?.getBooleanExtra(EXTRA_REQUEST_PIN, false) == true) {
            pendingPinRequest = true
            getIntent()?.removeExtra(EXTRA_REQUEST_PIN)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra(EXTRA_REQUEST_PIN, false) == true) {
            pendingPinRequest = true
            intent.removeExtra(EXTRA_REQUEST_PIN)
        }
    }

    override fun onResume() {
        super.onResume()
        loadAlbums()
        refreshUi()
        if (pendingPinRequest) {
            pendingPinRequest = false
            binding.root.post {
                try {
                    startLockTask()
                } catch (_: Exception) {
                    Toast.makeText(
                        this,
                        "请在系统设置 → 安全 中开启「应用固定 / 屏幕固定」",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onDestroy() {
        if (bound) {
            playbackService?.removeListener(this)
            unbindService(connection)
            bound = false
        }
        super.onDestroy()
    }

    private fun ensureStoragePermission() {
        val perms = mutableListOf<String>()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        if (perms.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, perms.toTypedArray(), 100)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        loadAlbums()
        refreshUi()
    }

    private fun loadAlbums() {
        albums = StoryRepository.scanAlbums(prefs, StoryBoxApp.instance.cloudStore)
        if (albums.isEmpty()) {
            binding.rvAlbums.visibility = View.GONE
            binding.tvEmptyHint.visibility = View.VISIBLE
        } else {
            binding.rvAlbums.visibility = View.VISIBLE
            binding.tvEmptyHint.visibility = View.GONE
            binding.rvAlbums.adapter = AlbumAdapter(albums) { album ->
                val intent = Intent(this, AlbumActivity::class.java).apply {
                    putExtra("album_path", album.dirPath)
                    putExtra("album_name", album.name)
                }
                startActivity(intent)
            }
        }
    }

    private fun refreshUi() {
        // 问候语
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greet = when (hour) {
            in 5..11 -> "早上好，宝贝 ☀️"
            in 12..17 -> "下午好，宝贝 ☁️"
            else -> "晚上好，宝贝 🌙"
        }
        binding.tvGreeting.text = greet

        // 剩余时长胶囊
        if (!prefs.dailyLimitEnabled || prefs.dailyLimitMinutes <= 0) {
            binding.tvRemainingBadge.text = "☁️ 自由收听模式"
        } else {
            val remSec = prefs.getRemainingSecondsToday()
            val remMin = ((remSec + 59) / 60).toInt()
            binding.tvRemainingBadge.text = "⏳ 今日还可听 $remMin 分钟"
        }

        // 继续收听卡片
        val svc = playbackService
        val activeTrack = svc?.currentTrack
        val lastPath = activeTrack?.filePath ?: prefs.lastPlayedTrackPath
        val lastTitle = activeTrack?.title ?: prefs.lastPlayedTrackTitle
        val lastAlbum = activeTrack?.albumName ?: prefs.lastPlayedAlbumName

        if (!lastPath.isNullOrEmpty() && !lastTitle.isNullOrEmpty()) {
            binding.continueCard.visibility = View.VISIBLE
            binding.tvContinueTitle.text = lastTitle
            binding.tvContinueAlbum.text = lastAlbum ?: "故事集"
            val playing = svc?.isPlaying == true
            binding.tvContinueLabel.text = if (playing) "🎵 正在播放" else "✨ 继续上次收听"
            binding.btnContinuePlay.text = if (playing) "❚❚" else "▶"
        } else {
            binding.continueCard.visibility = View.GONE
        }

        // 检查是否处于休息/超时锁定
        if (prefs.isInBedtimeNow()) {
            showRestOverlay("现在是晚安休息时间啦 🌙", "明天早上我们再一起听好听的故事吧 ☁️")
        } else if (prefs.isDailyLimitReached()) {
            showRestOverlay("小耳朵要休息啦 ☁️", "今天听故事的时间已经用完啦，明天再听吧")
        } else {
            binding.restOverlay.visibility = View.GONE
        }
    }

    private fun openOrResumeLastTrack() {
        val svc = playbackService
        if (svc != null && svc.currentTrack != null) {
            startActivity(Intent(this, PlayerActivity::class.java))
            return
        }
        val lastAlbumPath = prefs.lastPlayedAlbumPath ?: return
        val lastTrackPath = prefs.lastPlayedTrackPath ?: return
        val album = albums.firstOrNull { it.dirPath == lastAlbumPath } ?: return
        val idx = album.tracks.indexOfFirst { it.filePath == lastTrackPath }.coerceAtLeast(0)
        svc?.playPlaylist(album.tracks, idx, resumeSavedPos = true)
        startActivity(Intent(this, PlayerActivity::class.java))
    }

    private fun showRestOverlay(title: String, desc: String) {
        binding.tvRestTitle.text = title
        binding.tvRestDesc.text = desc
        binding.restOverlay.visibility = View.VISIBLE
    }

    private fun showParentPinDialog() {
        val input = EditText(this).apply {
            hint = "请输入家长 PIN 码"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("🔒 家长验证")
            .setView(input)
            .setPositiveButton("进入") { _, _ ->
                if (input.text.toString() == prefs.parentPin) {
                    startActivity(Intent(this, ParentControlActivity::class.java))
                } else {
                    Toast.makeText(this, "PIN 码不正确", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    override fun onStateChanged() {
        runOnUiThread { refreshUi() }
    }

    override fun onRestRequired(reason: String) {
        runOnUiThread {
            showRestOverlay("小耳朵要休息啦 🌙", reason)
        }
    }

    private class AlbumAdapter(
        private val items: List<StoryAlbum>,
        private val onClick: (StoryAlbum) -> Unit
    ) : RecyclerView.Adapter<AlbumAdapter.VH>() {

        inner class VH(val b: ItemAlbumCardBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemAlbumCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val album = items[position]
            holder.b.tvAlbumEmoji.text = album.emoji
            holder.b.tvAlbumName.text = album.name
            val cloudPrefix = if (album.sourceType != com.storybox.launcher.model.SourceType.LOCAL) {
                "${album.sourceType.badge} "
            } else {
                ""
            }
            holder.b.tvAlbumCount.text = if (album.completedCount > 0) {
                "$cloudPrefix${album.tracks.size} 集 · 已听 ${album.completedCount}"
            } else {
                "$cloudPrefix${album.tracks.size} 集"
            }

            val bg = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(album.cardColorStart, album.cardColorEnd)
            )
            bg.cornerRadius = 24f * holder.itemView.resources.displayMetrics.density
            holder.b.cardContainer.background = bg

            holder.itemView.setOnClickListener { onClick(album) }
        }
    }
}

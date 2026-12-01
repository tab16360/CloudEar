<div align="center">
  <img src="docs/assets/logo.png" alt="CloudEar Logo" width="140" style="border-radius: 28px;" />
  <h1>☁️ CloudEar · 小云朵故事机</h1>
  <p><strong>把抽屉里吃灰的旧安卓手机，变成一台高颜值、无广告、支持本地与主流网盘的专属儿童故事机。</strong></p>

  <p>
    <a href="https://github.com/tab16360/CloudEar/releases/latest"><img src="https://img.shields.io/badge/Download-APK%20Release-FF8A4C?logo=android&logoColor=white" alt="Download APK" /></a>
    <a href="https://developer.android.com"><img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+" /></a>
    <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-1.9-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 1.9" /></a>
    <a href="https://developer.android.com/media/media3"><img src="https://img.shields.io/badge/Media3-ExoPlayer%201.2-FF8A4C" alt="Media3" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-blue.svg" alt="GPL-3.0 License" /></a>
  </p>
</div>

---

## 📖 背景故事（Origin Story）

几乎每个家庭的抽屉里，都躺着一两台退役的旧安卓手机——屏幕完好、电池还能撑一整天、扬声器清晰，只是跑不动如今臃肿的日常 App 了。

与此同时，家里的孩子每天睡前都想听故事（《西游记》《童话故事》《儿歌》《成语故事》……），而家长手里往往已经在本地或各大网盘存了大量优质的早教音频。可真要给孩子听故事时，总会遇到三个难题：

1. **买专用实体故事机**：动辄几百元，内容生态封闭、常需额外开通会员，往里面导自己存的 MP3 更是麻烦；
2. **直接把普通手机给孩子**：孩子很容易误点短视频、浏览器、系统设置或各种广告弹窗；
3. **用现有 Kiosk 锁机 + 通用播放器拼凑**：不仅界面冰冷难看、不符合儿童审美，强锁定模式还经常导致**无法按电源键正常锁屏**，也没有顺手的儿童使用时长控制。

于是，**CloudEar（小云朵故事机）** 诞生了——最初在一台 2016 年发布、运行 Android 8.0 的老旧 **华为 P9** 上完整跑通并日常服役。我们把「儿童桌面」与「故事播放器」合二为一：**旧手机开机就是柔和护眼的暖色绘本故事机**，没有广告、没有无关应用，既能让孩子自由选听本地和云端网盘里的故事，又让家长能够安心控制每天的听故事时长、夜间休息时间与最大音量。

> **让旧手机重新发光，给孩子一朵装满童年故事的温柔小云朵。**

---

## 📱 真机实拍预览

| 儿童故事机首页 | 故事剧集列表 | 绘本风沉浸播放器 |
| :---: | :---: | :---: |
| ![儿童首页](docs/screenshots/01_home.png) | ![剧集列表](docs/screenshots/02_album.png) | ![播放器](docs/screenshots/03_player.png) |

| 家长控制中心 | 网盘故事源管理 |
| :---: | :---: |
| ![家长控制中心](docs/screenshots/04_parent_control.png) | ![网盘管理](docs/screenshots/05_cloud_sources.png) |

---

## 🌟 核心功能

### 1. 桌面即故事机（暖色绘本风 Launcher）
- **护眼大卡片设计**：奶油暖白底色 + 马卡龙渐变大卡片，大号汉字与童趣图标，小朋友一看就懂、不易误触。
- **自动扫描本地故事**：自动读取 `/sdcard/Music/Stories/` 下各子文件夹，自然数字排序（`001` → `146`），自动清洗文件名重复编号，新增文件夹即自动生成新卡片。
- **继续收听大横幅**：首页顶部展示上次听到的剧集与位置，一点即续播。
- **防误退出且可正常锁屏**：设为默认 Home 桌面并拦截首页返回键，同时**完全保留电源键正常锁屏与熄屏播放体验**。

### 2. Media3 (ExoPlayer) 熄屏连播与边播边缓存
- **熄屏后台自动连播**：基于前台服务 + `MediaSession` + `WakeLock`，按电源键锁屏熄屏后依然稳定自动连播下一集，锁屏界面可直接切集/暂停。
- **断点记忆**：每 3 秒自动持久化播放进度，专辑卡片自动统计已听集数。
- **睡眠定时关闭**：支持「不定时 / 播完本集 / 15 / 30 / 45 / 60 分钟」，播放器顶部实时显示倒计时。
- **512MB 边播边缓存（`SimpleCache`）**：云端网盘音频边听边缓存到本地，听过的故事即使之后断网也能离线播放。
- **倍速与循环**：支持 `0.8x / 1.0x / 1.2x / 1.5x` 倍速，以及顺序连播 / 单集循环切换。

### 3. 内置家长控制中心
- **防误触家长锁**：首页右上角小锁图标需**长按**并输入家长 PIN 码进入（初始默认 `1234`，可在后台修改）。
- **每日使用时长限制**：支持设定每日上限（30 / 60 / 90 / 120 分钟），支持一键临时加时（+15 / +30 分钟）与今日清零；到时自动暂停并弹出「小耳朵要休息啦 🌙」全屏温柔休息页。
- **夜间禁听时段**：自定义起止时间（如 `21:30 - 07:00`），到点自动休息。
- **儿童听力音量上限保护**：实时监控并限制最大媒体音量（30%–100%），保护孩子听力。
- **随时切回普通手机**：家长后台提供一键退出儿童桌面入口，绝不锁死手机。

### 4. 主流网盘与私有云挂载
- **夸克网盘**：内置网页登录自动提取 Cookie（同时支持手动粘贴 Cookie），一键挂载任意故事文件夹到儿童桌面。
- **百度网盘**：支持内置登录 Cookie 直连与官方开放平台 `AccessToken` 双模式。
- **标准 WebDAV**：支持坚果云、群晖 / 飞牛 / 极空间 NAS，以及通过 **AList / OpenList** 聚合挂载阿里云盘、115、天翼云盘、OneDrive 等 30+ 网盘。
- **阿里云盘（API）**：已预留官方开放平台凭据配置入口。

---

## 🚀 快速开始

### 1. 环境要求
- **设备**：任意闲置 Android 8.0+ (API 26 及以上) 旧手机或平板
- **编译**：JDK 17 / 21、Android SDK (Compile SDK 34)

### 2. 编译 APK
```bash
git clone https://github.com/tab16360/CloudEar.git
cd CloudEar

# 指向你的本地 Android SDK 路径（或配置 ANDROID_HOME 环境变量）
echo "sdk.dir=/path/to/your/android-sdk" > local.properties

# 一键编译 Debug APK
./gradlew assembleDebug
```
编译产物位于：`app/build/outputs/apk/debug/app-debug.apk`

### 3. 将旧手机改造成儿童故事机
通过 USB 连接旧手机（开启开发者选项与 USB 调试）：
```bash
# 1. 安装并自动授予存储权限
adb install -r -g app/build/outputs/apk/debug/app-debug.apk

# 2. 设为默认主屏幕桌面（开机即进入小云朵故事机）
adb shell cmd package set-home-activity com.storybox.launcher/.MainActivity

# 3. （推荐）加入电池优化白名单，防止系统后台杀掉熄屏播放服务
adb shell dumpsys deviceidle whitelist +com.storybox.launcher
```

### 4. 导入本地故事
将 MP3 / M4A / FLAC / WAV 按文件夹放入手机内部存储即可：
```text
/sdcard/Music/Stories/
├── 西游记/
│   ├── 001 大闹天宫1.mp3
│   └── 002 大闹天宫2.mp3
├── 睡前故事/
├── 童话故事/
└── 儿歌/
```

### 5. 挂载网盘故事
1. 在首页右上角 **长按小锁 🔒**，输入默认密码 **`1234`** 进入家长控制中心（建议首次进入后修改 PIN）。
2. 点击 **「管理网盘与挂载云端故事」**。
3. 选择 **夸克网盘 / 百度网盘 / WebDAV** 登录或填入地址。
4. 浏览并进入目标故事文件夹，点击顶部 **「✓ 将当前文件夹挂载为儿童故事卡片」** 即可。

### 6. 恢复普通手机
- **手机端**：长按右上角小锁 → 输入家长 PIN → 点击底部 **「退出儿童桌面」** 切回原厂桌面。
- **ADB 恢复**（以华为手机为例）：
  ```bash
  adb shell cmd package set-home-activity com.huawei.android.launcher/.unihome.UniHomeLauncher
  ```

---

## 🗺️ Roadmap

- [ ] 阿里云盘官方开放平台 OAuth2 扫码直连
- [ ] 云端整套专辑「一键离线预缓存」与缓存空间管理
- [ ] 夜间护眼暗色主题（跟随日落 / 一键切换）
- [ ] 自定义专辑封面图支持（读取 `cover.jpg` / 内嵌 ID3 封面）

---

## ⚖️ 免责声明

**CloudEar（小云朵故事机）** 是一款纯本地及个人私有云 / 网盘音频播放器工具，不内置、不提供、不分发任何音频或第三方版权资源。所有音频均来源于用户自有本地文件或个人网盘，请遵守相关法律法规与版权规定。

---

## 📄 开源协议

本项目基于 [GNU GPL-3.0](LICENSE) 开源协议发布。任何基于本项目的修改或衍生分发，均须同样以 GPL-3.0 协议开源。

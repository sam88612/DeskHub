# DeskHub — 旧安卓手机桌面智能中枢

把闲置旧安卓手机改造成类似 Nest Hub / iOS StandBy 的全天候桌面智能显示屏（支持 Android 8.0+ / API 26+）。

## 核心功能

1. **横屏常亮 & OLED 防烧屏**
   - 横屏自动保持屏幕常亮（竖屏自动恢复系统休眠），可选强制横屏与沉浸式全屏。
   - 内置 OLED 防烧屏每分钟轻微像素微移，延长旧屏幕寿命。
2. **三种桌面显示模式**
   - **电子时钟**：提供「翻页时钟」「大字极简」「侧栏状态」三种风格，支持 24/12 小时制与秒数显示。
   - **电子相簿**：平滑淡入淡出 + 轻柔 Ken Burns 缩放动画，支持**本地相册/本地文件夹**与 **Google Photos Picker API**（OAuth 2.0 PKCE 授权挑图并本地缓存，避免 60 分钟链接过期）。
   - **时钟 + 相簿双栏**：左侧电子相簿、右侧大字时钟与设备状态。
3. **关灯自动息屏 / 开灯唤醒**
   - 实时读取手机环境光传感器（`Sensor.TYPE_LIGHT`）并显示当前 Lux 数值。
   - 支持双模式：
     - **OLED 纯黑待机（推荐）**：最低亮度 + 纯黑 `#000000` 遮罩，开灯或轻触立即唤醒。
     - **系统物理熄屏（适合 LCD）**：释放 `FLAG_KEEP_SCREEN_ON`，交由系统定时彻底关闭背光。
   - 内置防抖迟滞（关灯阈值 vs 唤醒阈值）与延迟倒计时。
4. **双模 Gemini 语音助手**
   - **App 内置 Gemini API + Function Calling**：语音（`SpeechRecognizer`）或文字对话，支持自动调用系统时钟设闹钟（`ACTION_SET_ALARM`）、设倒计时（`ACTION_SET_TIMER`）、切换桌面模式、控制息屏/唤醒、播报电量与温度，并配 TTS 语音朗读回复。
   - **App 内语音唤醒监听（实验性）** + **一键唤起系统 Gemini / 搭配系统原生「Hey Google」**免手唤醒。
5. **电池守护、高温保护 & 智能插座防过充**
   - **实时电池健康监测**：电量、充电方式、电池温度（°C）、电压（mV）。
   - **过热保护**：达到警告温度自动降低屏幕亮度；超过安全温度上限自动进入黑屏休眠保护并触发断电 Webhook。
   - **系统充电保护快捷跳转**：一键跳转 Pixel / 三星 / 小米 / 华硕等自带的「80% 充电上限」设置页。
   - **智能插座 Webhook 联动（免 Root 物理断电）**：80% 自动断电 / 40% 自动通电（可自定义阈值与冷却防抖），内置 Home Assistant、IFTTT、Shelly/局域网插座一键模板、手动测试按钮与触发日志，并可选后台前台服务持续守护。

## 构建与安装

```bash
./gradlew testDebugUnitTest assembleDebug
```

生成的 APK 位于：
`app/build/outputs/apk/debug/app-debug.apk`

使用 ADB 安装到旧安卓手机：
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Google Photos Picker API 配置步骤

1. 打开 [Google Cloud Console](https://console.cloud.google.com/) 创建项目并启用 **Google Photos Picker API**。
2. 在「凭据」中创建 **OAuth 2.0 客户端 ID**（选择 Android 或桌面应用，重定向 URI：`com.deskhub.app:/oauth2redirect`）。
3. 打开 DeskHub →「设置 → 电子相簿」，填入 Client ID → 点击 **1. 登录授权 Google** → 点击 **2. 从 Google Photos 选图**。

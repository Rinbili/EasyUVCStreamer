# UVC 立传 · Cymple 单目嘴捕版

基于 [EasyUVCStreamer 1.7](https://github.com/ShirasawaSama/EasyUVCStreamer/tree/1.7)，包名 `com.omoai.simpleuvcstreamer.cymple`。沿用上游 UVC 采集，直接从 JNI 的最新 JPEG 帧向 PC 发送 [Cymple V2 图像包](https://github.com/Dominocs/Project_Cymple/tree/main/esp%E6%BA%90%E4%BB%A3%E7%A0%81/src)。只发送通道 1，设备标志为 2。无需 PC 转发脚本或 CympleLink。暂未在 Quest 3 和具体 GC0308 模组上实测。

1. PC 端开启 Cymple 的单目嘴捕，头显和 PC 接入同一可信局域网。请使用支持 UVC 的摄像头板。
2. 在头显打开应用，允许 USB 摄像头访问。先打开 **Cymple 单目嘴捕 · 通道 1**，再选择通道 1 的摄像头、分辨率和帧率，开启采集。首次建议尝试 320×240、30 FPS，以相机实际支持为准。
3. PC 地址留空时，应用监听 239.255.0.100:23302，使用首个符合格式的私网心跳来源。5 秒无心跳则停止发送并重新发现。也可在开启直连前填写 PC 私网 IPv4，固定发送到该地址 UDP 23303，无需等待心跳。
4. 发送 FPS 仅反映本机发包，请在 PC 预览确认画面。单帧超过 65535 字节或 JPEG 不完整会被跳过，可调低分辨率。若只有发送计数，请核对 PC 地址和网络是否允许 Cymple 接收 UDP。
5. 直连默认关闭，设置会保留。启用时暂停上游全部 HTTP 串流，关闭直连会恢复 HTTP 服务。要完全停发画面，请先停止各通道采集。视频和发现协议均无加密或身份验证，多台 PC 时建议手动填写目标地址。

## 构建 Quest ARM64 测试版

使用 JDK 25、Android SDK Platform 37.0 和 Build Tools 37。设置 ANDROID_HOME，Windows 用 gradlew.bat。下面的脚本会校验上游发布 APK 的 SHA-256，只提取未修改的 ARM64 采集库和 C++ 运行库，不需要本地 NDK。若改动 C++ 或 JNI 接口，请改用上游完整原生构建。

```sh
python scripts/prepare-quest.py
./gradlew -PquestPrebuilt=true :app:testDebugUnitTest :app:assembleDebug
```

测试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`，使用本机调试签名。以下为上游 HTTP 模式说明。

# EasyUVCStreamer（UVC 立传）

用 Android 手机当 USB Host，把 UVC 摄像头的 **原始 MJPEG** 低延迟推到局域网。

桌面显示名：**UVC 立传** · 工程名：**EasyUVCStreamer**

<p align="center">
  <img src="images/1.jpg" width="280" alt="采集与本机预览" />
  <img src="images/2.jpg" width="280" alt="推流地址与端口" />
</p>

## 能做什么

- 枚举 / 打开 USB UVC 设备，协商 MJPEG 分辨率并开流
- **HTTP MJPEG 直推**（`multipart/x-mixed-replace`），浏览器或播放器直接打开
- 启动后自动开 HTTP 服务；可改端口；按网卡列出可访问地址（点按复制）
- 本机预览默认关闭（避免解码费电）；需要时再开
- 可选：插入摄像头时由系统唤起 App 并尝试开流

主线不做转码：摄像头 → 原始 JPEG → 网络。没有订阅客户端时，采集回调里尽量不额外拷贝帧。

## 环境要求

- Android **8.0+**（`minSdk 28`），设备需支持 **USB Host**
- Android Studio + NDK（可通过 `ANDROID_NDK_HOME` 指定路径）
- [vcpkg](https://vcpkg.io/)，并设置环境变量 `VCPKG_ROOT`（未设置时默认 `~/vcpkg`）

Native 依赖（manifest 模式，构建时自动拉取）：

- libusb / libuvc（含 Android isoch 相关 overlay）
- libhv（HTTP 服务）

## 构建

```bash
# 确认 VCPKG_ROOT
echo $VCPKG_ROOT

# Android Studio 打开工程，或：
./gradlew :app:assembleDebug
```

CI 或自定义环境可通过 `ANDROID_NDK_HOME` 指定 NDK 路径。

ABI：`arm64-v8a`、`x86_64`。

### GitHub Release

发布 GitHub Release 后，Actions 会从 Release Tag（如 `v1.2.3`）读取 `versionName`，调用
`scripts/build-release.sh` 构建，并把 APK 上传到该 Release。仓库需要配置以下 Actions Secrets：

- `RELEASE_KEYSTORE_BASE64`：release keystore 的 Base64 内容
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

## 使用

1. 授权 USB 摄像头 / 录音（部分机型插 UVC 会提示麦克风；视频主线仍可用）
2. 插入 UVC 摄像头并授予 USB 权限
3. 选择分辨率，打开「开始采集」
4. 在「推流」区查看地址，例如：

   `http://<手机局域网IP>:8080/stream.mjpg`

5. 同网电脑用浏览器、VLC 等打开上述 URL

可选页面：`http://<IP>:8080/`（简单预览页）· `http://<IP>:8080/status`（JSON 状态）

## 结构概览

```
app/src/main/
  java/.../          # UI、USB、会话、HTTP 控制器
  cpp/               # JNI、libuvc 采集、帧管线、libhv MJPEG 服务
  cpp/overlay-ports/ # libuvc Android 补丁（iso transfer 等）
images/              # 截图
```

## 许可

本项目以 [AGPL-3.0](LICENSE) 发布。若你基于本项目提供网络服务，需遵守 AGPL 对源码公开的要求。

## 三路采集

默认只显示一路。点击采集设置旁的「+」添加通道，最多三路。选中新增的通道后，点击「−」并确认即可删除。应用会记住通道和上次选中的通道；删除第二路后，原第三路继续采集，地址变为第二路的 /stream/2.mjpg。再次添加的通道排在最后。
切换配置通道只切换界面和本机预览，不停止正在运行的其它通道。
同型号相机显示 USB 地址尾号用于区分；同一设备不能同时分配给多路。「未选择（停用）」释放该路相机。

- 一路：`http://<IP>:8080/stream/1.mjpg`
- 二路：`http://<IP>:8080/stream/2.mjpg`
- 三路：`http://<IP>:8080/stream/3.mjpg`
- 原有 `/stream.mjpg` 保留为一路的兼容地址。
- 浏览器首页只显示已添加的通道，手机上的预览显示当前所选通道。
- 三路独立缓冲、订阅、计数和 USB 句柄；通知中的停止按钮停止全部通道。
- USB 带宽不足时尝试降低当前通道的帧率/分辨率，实际模式显示在界面中。
- 断开设备保留通道分配；同型号多台同时断开且无法唯一识别时，请重新选择，避免通道对应错误。
- 当前通道分配保留在服务生命周期内；完全退出应用后需重新选择。

本地原生回归目标 `channel_isolation_test` 不打进 APK，覆盖三路帧隔离、清空一路不影响其它通道、计数和并发订阅。

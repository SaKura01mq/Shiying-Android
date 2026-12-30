# 拾影 · Android

Android 2.17，支持 Android 10 及以上 ARM64 设备。原生 Java 界面，Python 3.12 解析引擎。

粘贴公开链接或分享文案，选择自动识别、视频、图集、封面或动态照片视频。预览后可勾选并保存到相册。仅用于有权下载的内容。平台登录、地域和下载限制会影响结果，视频是否带水印取决于来源。

## 代码

- Main.java 管理原生界面、视频播放、图片缩放、历史、缓存和相册写入。
- save.py 调度解析与下载。resolver.py、douyin.py、bili.py、preview.py 处理平台和页面数据。
- media_net.py 和 sitecustomize.py 处理网络及分享地址。
- res 包含应用图标和首页插画。

## 本地构建

在 Windows 上设置 JAVA_HOME 指向 JDK 21，并将其 bin 目录加入 PATH。使用 Python 3.12 和 PowerShell。准备以下本地依赖，路径相对于仓库根目录。

- ../sdk/android-34/android.jar 使用 Android SDK Platform 34。
- ../android-15/ 放置 Android Build Tools 35，包含 aapt2、lib/d8.jar、zipalign 和 apksigner。
- ../fast.aar 使用 Maven Central 的 io.github.junkfood02.youtubedl-android:library:0.18.1。
- ../../runtime/ 放置 yt-dlp 2026.12.12、yt-dlp-ejs 0.9.0、gallery-dl 1.32.23、requests 2.34.2 及 apk.py 列出的依赖目录。

运行以下命令生成未签名安装包。发布前需使用自己的密钥签名并验证。仓库不包含签名材料、编译产物和第三方运行库。

```powershell
.\android.ps1
python apk.py
..\android-15\zipalign.exe -f 4 raw.apk aligned.apk
```

## 调试摘要

1. 分享入口统一处理短链和重复分享。增加公开页面解析与媒体类型校验，过滤无效占位图。
2. 为 HEIF 图片、分离音视频轨和多图预览补充兼容处理。增加手动停止和 45 秒无进展超时。
4. 2.17 修复抖音单图笔记同时带视频地址时自动模式误选视频的问题，保留手动视频模式。
3. 增加 HTTPS MP4 直链下载和单视频缓存。缓存上限 128 MiB，30 分钟后再次查询失效。首次联网耗时受平台和网络影响，未达到通用 100 毫秒目标。部分小红书短链仍会跳转到受限页。

在仓库根目录按需运行 test_*.py。脚本覆盖链接解析、预览、批量下载的模拟响应、停止和缓存。测试通过不代表平台线上可用。

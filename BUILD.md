# H-Viewer Embed 源码

包名 ml.puredark.hviewer.embed，基于 H-Viewer 开源 fork。

## 构建 APK
需要 JDK 8 + Gradle 4.4（gradle/wrapper 已含）+ Android SDK。
local.properties 自行建：sdk.dir=<你的 SDK 路径>（签名 dummy 即可 debug）。
```
./gradlew assembleGithubDebug --offline
```
产物 app/build/outputs/apk/github/debug/。

## 目录
- app/ httpdns/：Android 源码（含 jniLibs/libwarp.so 预编译）
- warp/：用户态 WARP Go 源码（app/ 主程序 + wg/ wireguard-go 补丁版），重编见 warp/README.md
- market/：凯琳市场源（deploy.py + sites/*.json 规则 + worker.js），部署到 Cloudflare Worker
- .git：完整提交历史

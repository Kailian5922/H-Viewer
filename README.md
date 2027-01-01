<div align="center">

<img src="app/src/main/ic_launcher-web.png" width="96" alt="H-Viewer 图标">

# H-Viewer

通用规则引擎驱动的 Android 图集与视频浏览下载器

CSS 选择器 / JSONPath / 正则 / 管道解码，一套引擎适配任意站点，零站点硬编码

![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Package](https://img.shields.io/badge/io.github.kailian5922.hviewer-1ABC9C)

</div>

---

## 下载

| 版本 | 大小 | 说明 |
| :--- | :---: | :--- |
| full | 约 19.6 MiB | 带内置 WARP / VLESS 代理，无需系统 VPN |
| lite | 约 5.4 MiB | 无内置代理，走系统网络或外部代理 |

两版同包名、同签名，可覆盖互换，数据保留。安装包在 [Releases](https://github.com/Kailian5922/H-Viewer/releases) 或 Actions 产物中下载。

## 特性

- 站点规则引擎：静态 HTML、JSON / POST 接口、script 内嵌数据、游标翻页（nextPage）、动态分类（categoryRule）、链式解码（Selector.transform）、WebView JS 渲染
- 视频播放与下载：mp4 / m3u8 / webm / mpd 直链播放，自动透传 Referer、Cookie 等请求头；sniffVideo 嗅探 JS 播放器背后的真实流地址；HLS 下载支持多码率选最高清、AES-128 解密、断点续传
- Cloudflare 过盾：自动识别 403 / 503 / 429 拦截并弹出交互验证，通过后写入 cf_clearance 并重试
- 站点市场：内置官方市场，一键批量更新站点并保留本地登录 Cookie；站点编辑器带规则实时调试器

拉取官方市场时会向市场服务器发送版本号用于统计活跃版本分布，不收集其他信息。
- 收藏与同步：收藏夹分组与跨组移动、多任务下载、全量备份还原（站点 / 收藏 / 历史 / 下载记录 / Cookie / 代理 / WebDAV 配置）与 WebDAV 同步
- 内置代理（full 版）：用户态 WARP 与 VLESS，按需分流，不占系统 VPN

## 快速上手

1. 添加站点：侧滑打开左侧抽屉 → 站点市场 → 选择站点添加；有新版本时点顶栏「更新」一键同步
2. 导入规则：抽屉点「+」→ 顶栏 JSON 图标粘贴规则解析到表单，或扫码导入
3. 验证规则：添加 / 编辑站点页点顶栏测试按钮，真实请求查看解析结果，确认无误再保存

## 站点规则

自定义站点规则的完整指南（JSON 结构、Selector、分页、动态分类、视频嗅探等）见 [docs/site-rules.md](docs/site-rules.md)。

## 编译

环境：JDK 21、Android SDK（compileSdk 37 / targetSdk 36 / minSdk 24），local.properties 配置 sdk.dir。

```bash
# Debug（full 版）
./gradlew :app:assembleGithubFullDebug --no-daemon

# Release（full + lite 双包）
./gradlew :app:assembleGithubFullRelease :app:assembleGithubLiteRelease --no-daemon
```

推送 master 或打 Tag 时，GitHub Actions 自动签名构建双包，产物为 H-Viewer-full / H-Viewer-lite。

## 致谢与协议

- 原项目：[PureDark/H-Viewer](https://github.com/PureDark/H-Viewer)，本项目在其基础上深度重构与演进
- 开源协议：见仓库根目录 [License](License)

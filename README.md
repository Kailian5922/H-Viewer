# H-Viewer

一个基于**通用规则引擎（CSS 选择器 / JSONPath / 正则 / 管道解码）**的 Android 图集与视频浏览下载器（基于开源 [PureDark/H-Viewer](https://github.com/PureDark/H-Viewer) 深度重构与演进）。

- **应用包名**：`io.github.kailian5922.hviewer`
- **系统要求**：Android 7.0+（`minSdk 24` / `targetSdk 36`）
- **界面架构**：100% 原生 Jetpack Compose + Material 3

---

## 核心特性

- **通用站点规则引擎**：零站点硬编码，同一套规则引擎支持静态 HTML、JSON/POST 接口、`<script>` 内嵌数据、游标/Next 翻页（`nextPage`）、动态分类抓取（`categoryRule`）、链式解码变换（`Selector.transform`）以及 WebView JS 渲染/滚动加载。
- **完整视频播放与下载**：
  - 直链 `.mp4` / `.m3u8` / `.webm` / `.mpd` 由 Media3 ExoPlayer 直接播放，自动透传站点 Header、`Referer`、`Origin`、`User-Agent` 与 WebView Cookie。
  - 新增 **`sniffVideo`** 通用流嗅探，自动捕获 JS 播放器背后的真实 `.m3u8` / `.mp4` 地址。
  - 内置通用 **HLS（`.m3u8`）下载器**：支持 Master 多码率自动选最高清、标准 `AES-128` 分片解密、fMP4 `#EXT-X-MAP` 与断点续传。
- **Cloudflare 过盾闭环**：自动识别 Cloudflare `403/503/429` 拦截页并弹出交互式验证窗口，通过后自动写入 `cf_clearance` Cookie 并重试原请求。
- **内置应用级代理**：集成用户态 WARP 与 VLESS 代理，无需系统 VPN 权限即可按需分流访问目标站点。
- **站点市场与实时调试**：
  - 站点市场顶栏自动提示可更新数量，一键批量更新并**自动保留本地已登录 Cookie**。
  - 站点编辑器内置 **规则实时调试器**（▶ 按钮），支持直接实测列表、搜索、动态分类、`nextPage` 与详情页解析结果。
- **收藏、下载与同步**：支持自定义收藏夹分组与跨组移动、多任务下载、本地备份还原与 WebDAV 同步。

---

## 快速上手

1. **从站点市场添加站点**：侧滑打开左侧抽屉 → 点击 **站点市场** → 选择站点点击 **添加**；已有站点有新版本时，点顶栏 **`更新(N)`** 一键同步。
2. **手动导入规则**：侧滑抽屉 → 点击 **`+`** 添加站点 → 顶栏点击 **`</>`（JSON）** 粘贴规则 JSON 并点击 **解析到表单**，或点击 **二维码** 图标扫码导入。
3. **保存前实时验证**：在添加/编辑站点页面，点击顶栏 **`▶`（测试规则）** 即可直接发起真实请求并查看解析出的条目、图片和视频，确认无误再保存。

---

## 站点规则

自定义站点规则的完整指南（JSON 结构、Selector、分页、动态分类、视频嗅探等）见 [docs/site-rules.md](docs/site-rules.md)。

---

## 本地编译与 GitHub Actions 构建

### 环境要求
- JDK 21
- Android SDK（`compileSdk 37` / `targetSdk 36` / `minSdk 24`）
- `local.properties` 配置 `sdk.dir=<你的 Android SDK 路径>`

### 本地构建命令
```bash
# Debug 构建
./gradlew :app:assembleGithubDebug --no-daemon

# Release 构建（R8 压缩与资源优化）
./gradlew :app:assembleGithubRelease --no-daemon
```

### GitHub Actions 自动签名构建
仓库已配置 `.github/workflows/android-release.yml`：推送至 `master` 或打 Tag 时会自动使用仓库 Secrets（`RELEASE_KEYSTORE_BASE64`、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`）编译并校验固定签名 Release APK，产物在 Actions 的 **`H-Viewer-github-release`** Artifact 中下载。

---

## 致谢与协议

- 原项目：[PureDark/H-Viewer](https://github.com/PureDark/H-Viewer)
- 开源协议：详见仓库根目录 [License](License)

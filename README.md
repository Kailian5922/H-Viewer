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

## 如何自定义站点新规则（完整指南）

H-Viewer 的每条站点规则本质上是一个标准 JSON 对象。所有新增能力均**完全向后兼容**旧版规则，按需填写即可。

### 1. 站点顶层 JSON 结构

```json
{
  "title": "示例站点",
  "indexUrl": "https://example.com/list?page={page:1}",
  "galleryUrl": "https://example.com/post/{idCode:}",
  "searchUrl": "https://example.com/search?q={keyword:}&page={page:1}",
  "loginUrl": "https://example.com/login",
  "header": "Referer: https://example.com/\nUser-Agent: Mozilla/5.0 ...",
  "cookie": "",
  "flag": "noRating|preloadGallery|singlePageBigPicture",
  "categories": [
    { "cid": 1, "title": "最新", "url": "https://example.com/list?page={page:1}" }
  ],
  "categoryRule": { },
  "indexRule": { },
  "galleryRule": { },
  "searchRule": { },
  "extraRule": { },
  "versionCode": 2026123001
}
```

| 字段 | 必填 | 说明 |
| :--- | :---: | :--- |
| `title` | 是 | 站点名称 |
| `indexUrl` | 是 | 首页列表 URL 模板 |
| `galleryUrl` | 否 | 画册/视频详情页 URL 模板（若设 `onePicGallery` 且在 `indexRule.pictureRule` 直接出图可留空） |
| `searchUrl` | 否 | 搜索页 URL 模板，需包含 `{keyword:}` |
| `loginUrl` | 否 | 登录页 URL，用于在应用内 WebView 登录并自动同步 Cookie |
| `header` | 否 | 自定义请求头，每行一条 `Key: Value`（用 `\n` 分隔） |
| `cookie` | 否 | 固定 Cookie；运行时会自动与 WebView 登录态合并（WebView 同名 Cookie 优先） |
| `flag` | 否 | 行为标记，多个用 `\|` 分隔（详见第 6 节） |
| `categories` | 否 | 静态分类列表（`cid`, `title`, `url`） |
| `categoryRule` | 否 | **新增**：动态分类解析规则，从页面自动抓取分类并写入侧边抽屉（详见第 5 节） |
| `indexRule` | 是 | 首页/分类列表解析规则 |
| `galleryRule` | 否 | 详情页解析规则（图片、视频、标签、评论、简介等） |
| `searchRule` | 否 | 搜索页解析规则；留空时默认复用 `indexRule` |
| `extraRule` | 否 | 二级页面/大图页解析规则（配合 `singlePageBigPicture` 或 `extraIndexInfo` 使用） |
| `versionCode` | 否 | 整数版本号，用于站点市场检测更新 |

---

### 2. URL 模板占位符语法

可用于 `indexUrl`、`galleryUrl`、`searchUrl` 及 `categories[].url`：

| 占位符 | 含义 | 示例 |
| :--- | :--- | :--- |
| `{page:start}` | 页码，从 `start` 开始每次 +1 | `page={page:1}` → 第1页为 `1`，第2页为 `2`；`offset={page:0}` → `0, 1, 2...` |
| `{page:start:step}` | 步长翻页，值为 `start + (页序号 - 1) * step` | `skip={page:0:20}` → `0, 20, 40...` |
| `{pageStr:...}` | **仅第 2 页及以上才拼入**（第 1 页为空字符串） | `https://ex.com/{pageStr:page/{page:1}/}` → 第1页 `/`，第2页 `/page/2/` |
| `{idCode:}` | 列表项提取出的 `idCode` | `https://ex.com/g/{idCode:}/` |
| `{keyword:}` | 搜索关键词（自动 URL 编码） | `https://ex.com/search?q={keyword:}&p={page:1}` |
| `{date:yyyy-MM-dd}` | 当前日期格式化 | `https://ex.com/daily/{date:yyyy/MM/dd}` |
| `{time:HH:mm}` | 当前时间格式化 | — |
| `{json:{...}}` | 配合 `postIndex` / `postGallery` / `postAll` 使用，自动剥离后缀并以 `application/json` POST 发送 | `https://api.ex.com/list{json:{"page":{page:1},"size":20}}` |

> **提示**：URL 中如果带有固定中文查询参数（如 `filter=壁纸`），建议预先写成 URL 编码形式（`filter=%E5%A3%81%E7%BA%B8`），避免部分 HTTP 客户端或代理报错。

---

### 3. `Selector` 选择器详解（含新特性）

规则中每个字段（如 `title`、`cover`、`idCode`、`url`、`nextPage` 等）都是一个 `Selector` 对象：

```json
{
  "selector": "a.cover > img",
  "path": "",
  "fun": "attr",
  "param": "data-src",
  "regex": "^(.+)_thumb\\.jpg$",
  "replacement": "$1.jpg",
  "transform": "base64Decode|urlDecode|trim"
}
```

#### 3.1 字段说明

| 字段 | 适用数据源 | 说明 |
| :--- | :---: | :--- |
| `selector` | HTML | Jsoup CSS 选择器；填 `"this"` 表示当前节点本身（支持 `:eq(0)` 等 Jsoup 伪类） |
| `path` | JSON | JSONPath 表达式，如 `"$.data.items"`、`"$.url"`、`"$"` |
| `fun` | HTML | 取值方式：<br>• `"attr"`：取属性（配合 `param`，如 `"href"` / `"src"` / `"data-src"`）<br>• `"text"`：取节点及子孙纯文本<br>• `"html"`：取节点内部 HTML<br>• **`"ownText"`**（新增）：仅取当前节点自身直接文本，忽略子标签<br>• **`"data"`**（新增）：取 `<script>` / `<style>` 标签内的原始脚本文本 |
| `param` | HTML | `fun: "attr"` 时的属性名 |
| `regex` | 通用 | Java 正则表达式（启用 `DOTALL`） |
| `replacement` | 通用 | 正则替换模板，使用 `$1`、`$2`... 引用捕获组 |
| `transform` | 通用 | **新增**：管道式字符串后处理链，多个操作用 `\|` 串联（详见 3.3） |

> **⚠️ 重要避坑（`regex` 捕获组规则）**：
> 在 [`RuleParser.java`](app/src/main/java/ml/puredark/hviewer/core/RuleParser.java) 中，只要填写了 `regex`，就**必须至少包含一对捕获括号 `(...)`**（`groupCount >= 1`），否则即使匹配成功也会返回空字符串！
> - ❌ 错误：`"regex": "_m\\.jpg", "replacement": "_b.jpg"`（0 个捕获组，结果全空）
> - ✅ 正确：`"regex": "^(.+)_m\\.jpg$", "replacement": "$1_b.jpg"`

#### 3.2 HTML 与 JSON 混合提取

同一个 `Selector` 可以同时配置 `selector` 和 `path`：
- **HTML 中嵌 JSON**（常见于 SSR 页面 `<script id="__NEXT_DATA__">`）：先用 `selector` + `fun: "data"`（配合可选 `regex`）抠出 JSON 字符串，再用 `path` 按 JSONPath 取值，最后执行 `transform`。
- **JSON 中嵌 HTML**（常见于 API 返回 HTML 片段）：先用 `path` 取出字段，再用 `selector` + `fun` 解析 DOM。

#### 3.3 `transform` 管道算子一览（新增）

按从左到右顺序依次执行，用 `|` 分隔，例如：`"jsonUnescape|base64Decode|trim|prepend:https://cdn.example.com/"`。

| 算子 | 作用 | 示例 |
| :--- | :--- | :--- |
| `trim` | 去除首尾空白 | `"  abc  "` → `"abc"` |
| `lower` / `upper` | 转小写 / 转大写 | `"AbC"` → `"abc"` / `"ABC"` |
| `reverse` | 字符串反转 | `"gpj.1/a"` → `"a/1.jpg"` |
| `base64Decode` | 标准 Base64 解码（UTF-8） | `"aHR0cHM6Ly9..."` → `"https://..."` |
| `base64UrlDecode` | URL-Safe Base64 解码（无 `=` 填充） | JWT/混淆参数解码 |
| `base64Encode` | Base64 编码（无换行） | 构造编码参数 |
| `urlDecode` / `urlEncode` | UTF-8 URL 解码 / 编码 | `"https%3A%2F%2F..."` → `"https://..."` |
| `htmlUnescape` | HTML 实体反转义 | `"&amp;"` → `"&"` |
| `jsonUnescape` | 反转义 `\/`、`\"`、`\\`、`\n`、`\uXXXX` | `"https:\/\/a.com\/1.m3u8"` → `"https://a.com/1.m3u8"` |
| `md5` | 计算 32 位小写 MD5 | 计算路径哈希 |
| `prepend:<字符串>` | 在开头拼接固定前缀 | `prepend:https:` |
| `append:<字符串>` | 在末尾拼接固定后缀 | `append:.jpg` |
| `replace:<旧>=><新>` | 字面量替换（无需写正则捕获组） | `replace:/thumb/=>/full/` |
| `split:<分隔符>:<索引>` | 按分隔符切分并取第 N 段（支持负数倒数索引） | `split:,:0`（取首段）、`split:/:-1`（取末段） |

---

### 4. `Rule` 对象与子规则

`indexRule`、`galleryRule`、`searchRule`、`extraRule` 共用同一套 `Rule` 结构：

```json
{
  "item": { "selector": "article.card" },
  "idCode": { "selector": "a", "fun": "attr", "param": "href", "regex": "/post/(\\d+)" },
  "title": { "selector": "h2", "fun": "text" },
  "cover": { "selector": "img", "fun": "attr", "param": "data-src" },
  "uploader": { "selector": ".author", "fun": "text" },
  "category": { "selector": ".cat", "fun": "text" },
  "datetime": { "selector": "time", "fun": "text" },
  "rating": { "selector": ".score", "fun": "text" },
  "description": { "selector": ".desc", "fun": "text" },
  "nextPage": { "selector": "a.next-page", "fun": "attr", "param": "href" },
  "pictureRule": { },
  "videoRule": { },
  "tagRule": { },
  "commentRule": { },
  "js": ""
}
```

#### 4.1 游标 / 下一页链接翻页：`nextPage`（新增）
当网站不按固定页码翻页，而是返回 `next_cursor`、`next_url` 或页面中的 `<a rel="next">` 时：
- 在 `indexRule` / `searchRule` / `galleryRule` 中添加 `nextPage` 选择器即可。
- 首页（第 1 页）仍按 `indexUrl` / `galleryUrl` 请求，后续翻页自动使用上一页提取出的 `nextPage` URL；提取为空或与当前 URL 相同时自动停止翻页。

#### 4.2 图片子规则：`pictureRule`
```json
"pictureRule": {
  "item": { "selector": "div.gallery > a" },
  "thumbnail": { "selector": "img", "fun": "attr", "param": "src" },
  "url": { "selector": "this", "fun": "attr", "param": "href" },
  "highRes": { "selector": "this", "fun": "attr", "param": "href" }
}
```
- **清晰度最佳实践（防糊图）**：
  - `thumbnail` 填**缩略图**，供画册网格快速预览、省流；
  - `url` 填**默认大图/原图**（点开大图和默认下载均使用 `url`）；
  - `highRes` 填**无损原图**（若站点区分高清图与无损 PNG，可分别填 `url` 和 `highRes`；若无区分建议直接与原图一致）。
- 若图集详情页里每张图片只给了一个“看图页 HTML 链接”，而不是直接图片 URL：不要加 `singlePageBigPicture`，改为在 `extraRule.pictureRule` 中配置看图页里提取真图的规则（或为单页直出大图加上 `singlePageBigPicture`）。

#### 4.3 视频子规则：`videoRule`（新增 `title`）
```json
"videoRule": {
  "item": { "selector": "div.video-item" },
  "title": { "selector": ".episode-name", "fun": "text" },
  "thumbnail": { "selector": "img", "fun": "attr", "param": "src" },
  "content": { "selector": "a.play", "fun": "attr", "param": "href" }
}
```
- `title`（新增）：显示在详情页视频卡片上的标题（如分集名、清晰度），留空自动回退为“视频 1 / 2...”。
- `content`：支持三种形态：
  1. **直接媒体流**（`.m3u8` / `.mp4` / `.webm` / `.mpd`）：点击直接由 ExoPlayer 播放，下载直走直链或 HLS 下载器。
  2. **普通视频播放页（推荐配 `flag` 中的 `sniffVideo`）**：播放和下载时自动通过 WebView 嗅探真实 `.m3u8` / `.mp4` 并携带捕获到的 `Referer` / `Origin` / `Cookie` / `User-Agent` 转交原生播放器与下载器。
  3. **强交互 iframe 播放器页（配 `embedVideo` + `embedHost:xxx`）**：保留 iframe 内嵌播放。
- 只要 `galleryRule.videoRule` 提取到至少 1 条视频，详情页就会自动显示 **“视频”** 标签页。

#### 4.4 标签与评论子规则：`tagRule` / `commentRule`
```json
"tagRule": {
  "item": { "selector": ".tags a" },
  "title": { "selector": "this", "fun": "text" },
  "url": { "selector": "this", "fun": "attr", "param": "href" }
},
"commentRule": {
  "item": { "selector": ".comment-list li" },
  "avatar": { "selector": "img.avatar", "fun": "attr", "param": "src" },
  "author": { "selector": ".user", "fun": "text" },
  "datetime": { "selector": ".time", "fun": "text" },
  "content": { "selector": ".body", "fun": "text" }
}
```

#### 4.5 自定义页面脚本：`js`
在启用 `jsNeededAll` / `jsNeededIndex` / `jsNeededGallery` 时，可在对应 `Rule` 中填写 `"js": "..."`，WebView 页面加载完毕后会自动执行该 JS 再抓取 DOM HTML（可用于点击“展开全部”、关闭遮罩、触发懒加载等）。

---

### 5. `categoryRule` 动态分类规则（新增）

对于分类经常变动、或分类很多的站点，不必在 `categories` 中手动写死所有 URL，只需配置 `categoryRule`：

```json
"categoryRule": {
  "item": { "selector": "nav.categories > a" },
  "title": { "selector": "this", "fun": "text", "transform": "trim" },
  "url": { "selector": "this", "fun": "attr", "param": "href", "transform": "append:?page={page:1}" }
}
```

加载首页（第 1 页）时，H-Viewer 会自动提取分类并更新侧边抽屉的分类列表（支持 HTML 与 JSON 数据源）。

---

### 6. `flag` 标记大全

多个标记用竖线 `|` 连接，例如 `"noRating|preloadGallery|singlePageBigPicture|imageHost:cdn.example.com"`。

#### 展示与布局
| Flag | 说明 |
| :--- | :--- |
| `noCover` / `noTitle` / `noRating` / `noTag` | 隐藏对应卡片字段 |
| `waterfallAsList` / `waterfallAsGrid` | 默认列表视图 / 默认网格视图 |
| `coverLeft` / `coverRight` / `coverCenter` | 封面裁切对齐方向 |
| `shuffleIndex` | 首页列表随机打乱顺序 |

#### 图集加载策略
| Flag | 说明 |
| :--- | :--- |
| `singlePageBigPicture` | 详情页 `pictureRule.url` 已经是最终图片直链，无需再请求二级看图页 |
| `onePicGallery` | 列表卡片即单张图片（点击直接进入大图阅读器） |
| `preloadGallery` | 进入详情页时预加载图片列表 |
| `secondLevelGallery` | 画册存在二级目录结构 |
| `repeatedThumbnail` | 缩略图为雪碧图（如 E-Hentai），禁用普通单图裁切缓存复用 |
| `extraIndexInfo` | 首页列表解析后，再使用 `extraRule` 补充填充空字段 |

#### 请求方式、防盗链与登录
| Flag | 说明 |
| :--- | :--- |
| `postAll` / `postIndex` / `postGallery` / `postPicture` | 对应阶段改用 HTTP POST（配合 URL 中的 `{json:...}` 可发 JSON Body） |
| `loginRequired` | 提示站点需要登录后浏览 |
| `imageHost:<域名后缀>` | **推荐**：把本规则的 `header`（如 `Referer`）和 `cookie` 自动应用到指定跨域名图床（例如 `imageHost:pximg.net`），解决防盗链 403 |

#### JS 渲染与视频
| Flag | 说明 |
| :--- | :--- |
| `jsNeededAll` / `jsNeededIndex` / `jsNeededGallery` / `jsNeededPicture` | 使用 WebView 渲染对应页面后再提取 HTML |
| `jsScroll` | 配合 `jsNeeded*` 使用，翻页时自动执行页面滚到底部触发瀑布流加载 |
| `iframeGallery` | 详情页内容嵌套在 `<iframe>` 内 |
| `sniffVideo` | **新增**：通用视频流嗅探——用 WebView 加载视频页并拦截真实 `.m3u8`/`.mp4` 及请求头转交 ExoPlayer 播放 |
| `embedVideo` | 视频为内嵌 iframe 播放页，保持 WebView 播放 |
| `embedHost:<域名>` | 配合 `embedVideo` 指定允许样式注入的 embed 域名 |

---

### 7. 可直接套用的完整规则示例

#### 示例 A：常规 HTML 图集站（含缩略图/原图分离 + `nextPage` + 动态分类）

```json
{
  "title": "示例图站",
  "indexUrl": "https://gallery.example.com/",
  "galleryUrl": "https://gallery.example.com/album/{idCode:}",
  "searchUrl": "https://gallery.example.com/search?q={keyword:}&page={page:1}",
  "header": "Referer: https://gallery.example.com/",
  "flag": "noRating|preloadGallery|singlePageBigPicture|imageHost:img.example-cdn.com",
  "categoryRule": {
    "item": { "selector": "header nav a.cat-link" },
    "title": { "selector": "this", "fun": "ownText", "transform": "trim" },
    "url": { "selector": "this", "fun": "attr", "param": "href" }
  },
  "indexRule": {
    "item": { "selector": "div.post-list > article" },
    "idCode": { "selector": "a.post-link", "fun": "attr", "param": "href", "regex": "/album/([^/]+)" },
    "title": { "selector": "h3.title", "fun": "text" },
    "cover": { "selector": "img", "fun": "attr", "param": "data-src" },
    "nextPage": { "selector": "a[rel='next']", "fun": "attr", "param": "href" }
  },
  "galleryRule": {
    "description": { "selector": ".album-desc", "fun": "text" },
    "nextPage": { "selector": "a.page-next", "fun": "attr", "param": "href" },
    "pictureRule": {
      "item": { "selector": "div.photos > a:has(img)" },
      "thumbnail": { "selector": "img", "fun": "attr", "param": "src" },
      "url": { "selector": "this", "fun": "attr", "param": "href" },
      "highRes": { "selector": "this", "fun": "attr", "param": "href" }
    }
  },
  "versionCode": 2026123001
}
```

#### 示例 B：JSON API + POST JSON + `transform` 解码

```json
{
  "title": "示例 JSON 站",
  "indexUrl": "https://api.example.com/v1/feed{json:{\"page\":{page:1},\"limit\":20}}",
  "galleryUrl": "https://api.example.com/v1/detail?id={idCode:}",
  "flag": "postIndex|noRating|singlePageBigPicture",
  "indexRule": {
    "item": { "path": "$.data.list" },
    "idCode": { "path": "$.id" },
    "title": { "path": "$.name", "transform": "trim" },
    "cover": { "path": "$.thumb_b64", "transform": "base64Decode|urlDecode" },
    "nextPage": {
      "path": "$.data.next_cursor",
      "transform": "prepend:https://api.example.com/v1/feed?cursor="
    }
  },
  "galleryRule": {
    "pictureRule": {
      "item": { "path": "$.data.images" },
      "thumbnail": { "path": "$.small" },
      "url": { "path": "$.small", "transform": "replace:/small/=>/original/" },
      "highRes": { "path": "$.original" }
    }
  },
  "versionCode": 2026123001
}
```

#### 示例 C：视频站（支持 `videoRule.title` + `sniffVideo` 嗅探与 HLS 下载）

```json
{
  "title": "示例视频站",
  "indexUrl": "https://video.example.com/latest/{pageStr:page/{page:1}/}",
  "galleryUrl": "https://video.example.com/watch/{idCode:}",
  "flag": "noRating|sniffVideo|waterfallAsGrid",
  "indexRule": {
    "item": { "selector": "div.video-card" },
    "idCode": { "selector": "a", "fun": "attr", "param": "href", "regex": "/watch/([^/]+)" },
    "title": { "selector": ".title", "fun": "text" },
    "cover": { "selector": "img", "fun": "attr", "param": "data-src" }
  },
  "galleryRule": {
    "videoRule": {
      "item": { "selector": "div.player-sources a" },
      "title": { "selector": "this", "fun": "text", "transform": "trim" },
      "thumbnail": { "selector": "meta[property='og:image']", "fun": "attr", "param": "content" },
      "content": { "selector": "this", "fun": "attr", "param": "href" }
    }
  },
  "versionCode": 2026123001
}
```

---

### 8. 使用内置规则调试器 & 常见排错

在 **添加站点 / 编辑站点** 界面点击顶栏 **`▶`（测试规则）**（表单模式与 JSON 模式均可用）：
1. 输入测试页码（默认 `1`）或搜索词，点击 **测试列表**，即可看到请求 URL、耗时、响应类型（HTML/JSON）、解析条数、动态分类数、`nextPage` 以及前 5 条预览。
2. 点击任意一条预览右侧的 **`测详情`**，即可实时验证 `galleryRule` 的图片数、视频数（含标题与流地址）、评论数、标签数与详情翻页。

**常见问题速查**：
- **列表或图片解析为 0**：先检查 `regex` 是否漏了捕获组 `(...)`；若页面是前端 JS 渲染，加上 `jsNeededIndex` / `jsNeededGallery`。
- **点开大图还是糊的**：检查 `pictureRule.url` 是否误写了缩略图属性（如 `img[src]` 而不是外层 `a[href]` 或高清字段），把缩略图放到 `thumbnail`，原图放到 `url` 与 `highRes`。
- **图片加载 403**：在 `header` 中添加 `Referer: https://站点域名/`，并在 `flag` 中加入 `imageHost:图床域名`。
- **提示触发 Cloudflare 验证**：属于正常拦截提示，保存后回到主界面浏览该站点时会自动弹出人机验证窗口，通过一次后自动缓存 Cookie。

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

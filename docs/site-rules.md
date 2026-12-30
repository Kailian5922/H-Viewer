# 站点规则编写指南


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
  "favoriteAction": {
    "addUrl": "https://example.com/api/fav/add?id={idCode:}",
    "removeUrl": "https://example.com/api/fav/remove?id={idCode:}",
    "listUrl": "https://example.com/api/fav/list?page={page:1}"
  },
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
| `favoriteAction` | 否 | **新增**：收藏同步到源站 / 云收藏拉取合并（`addUrl` / `removeUrl` / `listUrl`，详见第 8 节）；不写则收藏纯本地 |
| `versionCode` | 否 | 整数版本号，用于站点市场检测更新 |

> **搜索入口分工**：主界面 FAB 是**当前单站搜索**（走该站 `searchUrl` + `searchRule`，`searchRule` 留空复用 `indexRule`）；三点菜单里的**多源搜索**默认勾选当前站点所属分组的全部站点。两个入口共用同一套 `searchUrl` / `searchRule`，规则写对一处、两处都生效；站点分组划得准，多源默认勾选才准。

---

### 2. URL 模板占位符语法

可用于 `indexUrl`、`galleryUrl`、`searchUrl`、`categories[].url` 及 `favoriteAction` 三个 URL（第 8 节）：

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

### 8. 收藏同步 `favoriteAction` 与收藏自动分类（新增）

站点规则可声明顶层对象 `favoriteAction`，把应用内收藏与源站账号的云收藏双向打通。三个字段都是 URL 模板字符串，全部可选，留空/不写即关闭对应方向；整站不声明时收藏行为与旧版完全一致（纯本地）。

```json
"favoriteAction": {
  "addUrl": "https://example.com/api/fav/add?id={idCode:}",
  "removeUrl": "https://example.com/api/fav/remove?id={idCode:}",
  "listUrl": "https://example.com/api/fav/list?page={page:1}"
}
```

#### 8.1 `addUrl` / `removeUrl`：本地收藏同步到云端

- 在应用内收藏 / 取消收藏时，后台发一个 **GET** 请求到对应 URL（fire-and-forget）：不阻塞操作，失败只记日志（`favsync`），**不回滚本地收藏**。所以端点应做成幂等 GET；源站若需要 POST、CSRF token 或请求签名，不要硬塞规则，走第 9 节的服务端中转。
- 占位符与 `galleryUrl` 同一套（第 2 节）：主要用 `{idCode:}`（被收藏条目的 idCode），`{date:...}` / `{time:...}` 也可用；`{keyword:}` 为空，不要用。替换后 URL 必须以 `http` 开头、且条目 `idCode` 非空，否则静默跳过。
- 请求自动带上该站的 `header` 与 `cookie`（含 WebView 登录同步回来的 Cookie），所以「登录后点收藏接口」这类站点只要 `loginUrl` 登录态有效即可直连。

#### 8.2 `listUrl`：云收藏拉取合并到本地

- 打开收藏页时，应用遍历所有已装站点中声明了 `listUrl` 的站（同名站点只拉一次），逐站拉取账号云收藏并合并进本地收藏；站点还必须有可用的 `indexRule`。
- 响应**用该站 `indexRule` 解析**（`item` / `idCode` / `title` / `cover` 等选择器），所以 `listUrl` 返回的页面/JSON 结构应与列表页一致，或让 `indexRule` 能同时解析两种结构；解析出的条目必须有 `idCode`，没有的跳过。
- 分页占位符与列表相同：URL 含 `{page...}`（如 `{page:1}`、`{page:0:20}` 步长、`{pageStr:...}`）时从第 1 页逐页拉；不含 `{page` 则只请求一次。停止条件：响应为空/失败、某页解析出 0 条、或某页没有新 `idCode`（防端点忽略分页时死循环）；上限 50 页 / 2000 条。
- 请求同样带站点头与登录 Cookie；单站失败只记日志跳过，不影响其他站，也不弹错（失败静默）。

**合并规则（写规则时按此预期行为）**：

| 情形 | 结果 |
| :--- | :--- |
| 云端条目本地已有（按**站点名 + idCode** 去重） | 原样保留，**不覆盖**用户手动挪到的收藏分组 |
| 云端新条目 | 新增进本地：自动分类开 → 进站点所属分类的同名收藏夹；关 → 进「未分类」 |
| 云端已删除、本地还有 | **不删本地**（云删不删本地，本地收藏以用户在应用内的操作为准） |
| 拉取失败 / 未登录 / 解析为空 | 静默跳过，下次打开收藏页再试 |

#### 8.3 收藏自动分类与站点分组的关系

- 设置里有「收藏自动分类」开关，**默认开**。开着时收藏条目自动归入**与站点所属分类同名的收藏夹**（即该站在市场/站点列表里所属的分组名，如「ACG」「写真」），收藏夹不存在则自动创建；站点无分组或已删除时归入「其他」。打开收藏页时，「未分类」里的旧收藏也会按此规则回填归位；用户手动建的分组不动。
- 开关关掉后：收藏时恢复旧行为（弹窗选分组），已有收藏不迁移；`listUrl` 拉到的新条目进「未分类」。
- 对写市场规则的含义：**站点在市场源里挂的分类名就是用户收藏夹的名字**。分类命名要稳定、一致——改分类名等于给用户新建一个收藏夹，旧夹里的收藏不会自动跟过去。

---

### 9. 私用市场源与服务端中转模式

通用规则引擎解不了的站点差异，**不要往软件里塞站点特判**，放服务端中转：

- **适合中转的情形**：请求签名（HMAC/时间戳/nonce）、响应解密、图片切图/拼图还原（雪碧图重排、防盗切分）、账号登录与会话维持（超出 Cookie 同步能解决的范围）、收藏接口要 POST/CSRF 等。
- **中转形态**：服务端持有密钥/账号凭据，对上游站点完成签名、解密、切图、登录，对外只暴露**干净的 JSON 接口**（列表/详情/收藏增删/收藏列表）。站点规则的 `indexUrl` / `galleryUrl` / `favoriteAction` 只指向中转接口，用普通 `path` 选择器解析，不感知上游的脏活。
- **私用源**：这类带中转的规则通过**带密钥的 `source.json` URL**（密钥放 URL 路径或查询参数里）在应用内作为自定义市场源添加，**不进公开市场**的 manifest；密钥只存在于服务端与用户自己添加的源 URL 中，**不写进软件、不进公开仓库/文档**。轮换密钥 = 换一条源 URL，旧 URL 作废即可。
- 公开市场里的站点规则只能指向公开可达、无需私密凭据的接口；一旦需要私密凭据或中转，整站移入私用源，不要把带密钥的 URL 混进公开 manifest。

---

### 10. 使用内置规则调试器 & 常见排错

在 **添加站点 / 编辑站点** 界面点击顶栏 **`▶`（测试规则）**（表单模式与 JSON 模式均可用）：
1. 输入测试页码（默认 `1`）或搜索词，点击 **测试列表**，即可看到请求 URL、耗时、响应类型（HTML/JSON）、解析条数、动态分类数、`nextPage` 以及前 5 条预览。
2. 点击任意一条预览右侧的 **`测详情`**，即可实时验证 `galleryRule` 的图片数、视频数（含标题与流地址）、评论数、标签数与详情翻页。

**常见问题速查**：
- **列表或图片解析为 0**：先检查 `regex` 是否漏了捕获组 `(...)`；若页面是前端 JS 渲染，加上 `jsNeededIndex` / `jsNeededGallery`。
- **点开大图还是糊的**：检查 `pictureRule.url` 是否误写了缩略图属性（如 `img[src]` 而不是外层 `a[href]` 或高清字段），把缩略图放到 `thumbnail`，原图放到 `url` 与 `highRes`。
- **图片加载 403**：在 `header` 中添加 `Referer: https://站点域名/`，并在 `flag` 中加入 `imageHost:图床域名`。
- **提示触发 Cloudflare 验证**：属于正常拦截提示，保存后回到主界面浏览该站点时会自动弹出人机验证窗口，通过一次后自动缓存 Cookie。

---


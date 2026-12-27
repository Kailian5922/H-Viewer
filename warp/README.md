# H-Viewer Embed 用户态 WARP

进程内 wireguard-go + gVisor netstack + 本地 SOCKS5，不占 Android VpnService 槽，与 FlClash 共存。

## 组成
- `app/main.go`：SOCKS5 服务（CONNECT，域名在隧道内解析）；配置 JSON 路径 argv[1]；
  stdout 打印 `READY <port>`（握手成功）/ `READY_NOHS <port>`；stdin EOF（父进程死）自动退出。
- `wg/`：wireguard-go 上游克隆 + 两处补丁：
  1. `device/reserved.go` + noise-protocol/send/receive：WARP reserved 3 字节（client_id 前缀），
     上游不支持；收包 type 掩码 `& 0xff`。
  2. `conn/bind_std.go`：sendmmsg/recvmmsg 失败时逐包回退。
- 二进制以 `app/src/main/jniLibs/<abi>/libwarp.so` 打包（deflate 压缩，安装时解包到
  nativeLibraryDir 后 exec；Android 10+ W^X 下唯一可执行位置）。arm64 为 GOOS=android；
  armeabi-v7a 为 GOOS=linux 静态（android/arm 需 cgo/NDK，未验证）。
- Java：`ml.puredark.hviewer.warp`（WarpManager 注册/进程/出口 IP、WarpProxySelector、
  WebViewProxy 反射 ProxyController、X25519 纯 Java）。androidx.webkit 1.4.0 classes.jar
  vendored 在 `app/libs/`，仅反射调用。
- 覆盖：HViewerHttpClient、Fresco ImagePipeline、EmbedVideoDownloader、OkGo 均挂
  WarpProxySelector（动态开关，无需重建 client）；WebView 经 ProxyController socks5 规则。
  不覆盖：ijkplayer 直拉流、外部播放器。

## 重编 libwarp.so
```
export PATH=$PWD/go/bin:$PATH GOPATH=$PWD/gopath GOCACHE=$PWD/gocache CGO_ENABLED=0
cd app
GOOS=android GOARCH=arm64 go build -trimpath -ldflags="-s -w" -o ../../src/app/src/main/jniLibs/arm64-v8a/libwarp.so .
GOOS=linux GOARCH=arm GOARM=7 go build -trimpath -ldflags="-s -w" -o ../../src/app/src/main/jniLibs/armeabi-v7a/libwarp.so .
go test -run TestSocksThroughTunnel .   # channel-bind 回环：隧道+SOCKS+远程DNS+reserved
```

## 注册
wgcf 方式：POST https://api.cloudflareclient.com/v0a2158/reg（CF-Client-Version a-6.33-3596），
再 PATCH warp_enabled=true。账号 JSON 存 SharedPreferences `warp_account`。
端点用注册返回的 v4 IP（避开 FlClash fake-ip DNS），依次试 2408/4500/162.159.192.1:2408。
设置里可导入 wgcf 配置 / 重新注册（429 时备选）。

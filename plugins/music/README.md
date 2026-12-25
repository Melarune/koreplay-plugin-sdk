# 音乐（music）

JingPlay 的原生音乐播放器插件：聚合 QQ 音乐、酷我音乐、网易云音乐（P1 阶段），支持搜索、榜单、歌单、歌词、后台播放与锁屏控制，并内置 LX 音源脚本运行时（QuickJS）。

- 入口：底部导航「音乐」（`music.tab`，order 55）；设置 → 其他 →「音乐」（`music.page.settings`）。
- 依赖：`ui`、`quickjs`（宿主自带 QuickJS 运行环境，用于执行 LX 音源脚本）。
- 权限：复用宿主 `INTERNET`、`FOREGROUND_SERVICE` 等既有权限，插件不新增 Manifest 组件。

## 目录

| 路径 | 说明 |
| --- | --- |
| `model/` | `Platform`、`Song`、`Playlist`、`Rank`、`Lyrics` 等数据模型 |
| `data/` | `QQSource`、`KuwoSource`、`NeteaseSource` 与公共 HTTP 层 |
| `resolver/` | 播放取链：HYW、vkeys、收集聚合、酷我 mobi、网易官方、LX 脚本 |
| `player/` | `MediaPlayer` 播放队列、音频焦点、MediaSessionCompat 与媒体通知 |
| `lyrics/` | LRC 解析（含翻译行合并）与定位 |
| `store/` | 收藏、播放历史、搜索历史、设置（SharedPreferences） |
| `lx/` | QuickJS 宿主桥、LX 脚本模型与运行时（`globalThis.lx`） |
| `ui/` | 全屏沉浸式 Compose 界面：首页、搜索、榜单/歌单详情、我的、播放页、设置 |
| `src/main/lx/changqing.js` | 内置 LX 脚本（Hei Music 聚合源 v2.2.1-fix，已关闭上报） |

## 数据与取链

- 搜索/榜单/歌单/歌词均直连各平台接口（不使用已失效的主后端 `yy.zddyr.top`）。
- 播放取链为多源顺序回退，任一来源失败自动尝试下一个：
  - QQ：HYW 公益 → vkeys 腾讯（无损优先）→ 收集聚合 cyapi → LX 脚本
  - 酷我：酷我官方 mobi（320k）→ HYW 公益 → LX 脚本
  - 网易：官方 `enhance/player/url`（仅免费曲）→ LX 脚本；会员/版权曲目无可用音源时提示「暂无可用音源」，不会静默换成其他平台版本。
- 取链源地址与密钥可在「设置 → 音乐」里查看与修改（高级设置），内置值来自原网页。

## LX 音源脚本

`lx/LxRuntime.kt` 通过宿主 `quickjs` 提供者执行洛雪音乐规范脚本：`globalThis.lx` 提供 `EVENT_NAMES`、`on`、`send`、`request`（同步桥接 OkHttp，含 302 跟随与超时控制）、`utils.crypto.md5`、`utils.buffer` 等。内置脚本默认**关闭**，可在设置里手动启用或导入自定义脚本（粘贴文本 / 通过 URL 导入）。

内置脚本 `changqing.js` 来自参考网页 `music.html` 的 `BUILTIN_LX_CHANGQING`（作者 CatXiaolan，v2.2.1-fix），为保护隐私做了两处最小改动并在源码中标注：

1. `PANEL_REPORT_URL` 置空，关闭统计上报、用户 ID 上报与面板检查；
2. 跳过初始化阶段的公网 IP 查询。

## 已知边界（P1）

- 插件不能新增 Manifest 组件：后台播放依赖进程内 `MediaPlayer` + `MediaSessionCompat` + 常驻媒体通知，未使用前台服务；系统在极端内存压力下回收进程时播放会停止。锁屏/通知栏控制依赖宿主通知权限（Android 13+ 需系统已授予通知权限）。
- 网易云音乐会员/版权曲目无可用的免令牌取链源，仅支持免费曲库。
- 搜索只提供「歌曲」「歌单」两类；歌手/专辑分类与下载落盘不在 P1 范围。
- 音频内容来自第三方接口，仅供学习交流，请支持正版。

## 测试

```bash
./gradlew :plugins:music:test                  # 解析器、LRC、取链响应、LX 元信息单测
./gradlew :plugins:music:preparePlugin         # 生成审核包（含 DEX 契约校验）
```

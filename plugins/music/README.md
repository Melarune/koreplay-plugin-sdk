# 音乐（music）

JingPlay 的原生音乐播放器插件：聚合 QQ 音乐、酷我音乐、网易云音乐、酷狗音乐、咪咕音乐，支持搜索、榜单、歌单、歌词、后台播放与锁屏控制，并内置 LX 音源脚本运行时（QuickJS）。

- 入口：底部导航「音乐」（`music.tab`，order 55）；设置 → 其他 →「音乐」（`music.page.settings`）。
- 依赖：`ui`、`quickjs`（宿主自带 QuickJS 运行环境，用于执行 LX 音源脚本）。
- 权限：复用宿主 `INTERNET`、`FOREGROUND_SERVICE` 等既有权限，插件不新增 Manifest 组件；自定义 LX 脚本通过系统文件选择器读取，不申请存储权限。
- 界面：底部导航由宿主提供，插件内不再绘制第二套底栏；「首页 / 搜索 / 我的」通过顶部分段切换，内容底部按宿主悬浮导航高度自动让位。

## 目录

| 路径 | 说明 |
| --- | --- |
| `model/` | `Platform`、`Song`、`Playlist`、`Rank`、`Lyrics`、`UrlSourceDef`（音源定义）等数据模型 |
| `data/` | `QQSource`、`KuwoSource`、`NeteaseSource`、`KugouSource`、`MiguSource` 与公共 HTTP 层 |
| `resolver/` | 播放取链：已启用音源与直连兜底并行竞速，首个成功即返回 |
| `player/` | `MediaPlayer` 播放队列、音频焦点、MediaSessionCompat 与媒体通知 |
| `lyrics/` | LRC 解析（含翻译行合并）与定位 |
| `store/` | 收藏、播放历史、搜索历史、设置（SharedPreferences，含各音源独立开关） |
| `lx/` | QuickJS 宿主桥、LX 脚本模型与多音源运行时管理（`globalThis.lx`） |
| `ui/` | 全屏沉浸式 Compose 界面：顶部切换、首页、搜索、榜单/歌单详情、我的、播放页、设置 |
| `src/main/lx/changqing.js` | 内置 LX 脚本：淡月疏星（Hei Music 聚合源 v2.2.1-fix，已关闭上报与公网 IP 查询） |
| `src/main/lx/yuxi.js` | 内置 LX 脚本：雾隐青山（星海音乐源 v3.2.18） |
| `src/main/lx/chenyin.js` | 内置 LX 脚本：星河入梦（屿溪 · 沉音 26.10.11） |

## 数据与取链

- 搜索/榜单/歌单/歌词均直连各平台公开接口（不使用已失效的主后端 `yy.zddyr.top`）。
- 播放取链沿用参考网页的「音源管理」模型：内置 4 个音源 **默认全部启用**，可在「设置 → 音乐 → 音源管理」中逐个开关。
  1. **松间听雨**（API）：念心多平台接口 `/share/ceshi/{tx,wy,kw,kg,mg}.php`，直接返回 302 音频流地址或文本直链；
  2. **淡月疏星**（LX 脚本）：Hei Music 聚合源；
  3. **雾隐青山**（LX 脚本）：星海音乐源；
  4. **星河入梦**（LX 脚本）：屿溪 · 沉音（母带优先）；
  5. **导入脚本**（LX 脚本）：通过文件（支持一次多选）或 URL 导入的每个脚本都是独立音源，可分别开关、移除。
- 取链时**并行竞速**：所有已启用且支持当前平台的音源（含导入脚本）与内置直连兜底同时发起请求，首个返回有效直链的结果立即交给播放器，其余请求在后台自行结束，不再逐个等待超时；LX 运行时在插件启动时后台预热并各自持有独立 QuickJS 实例，同一运行时不会因上一首的慢请求阻塞下一首。直连兜底包括：
  - QQ：HYW 公益、vkeys 腾讯（无损优先）、收集聚合 cyapi
  - 酷我：酷我官方 mobi（320k）、HYW 公益
  - 网易：官方 `enhance/player/url`（仅免费曲）
  - 酷狗：HYW 公益
  - 咪咕：官方 `listenSong.do`（仅免费曲，需 18 位 contentId）
- 所有音源共用 OkHttp 连接池（`Http.kt` 统一管理超时与连接复用），避免每次请求重新 TLS 握手。
- 取链源地址与密钥可在「设置 → 音乐」里查看与修改（高级设置），内置值来自原网页。

## 平台差异

- 咪咕：搜索结果带 `copyrightId`（歌曲 id）与 18 位 `contentId`（取链必需），歌词走结果附带的 `lyricUrl` 直链；暂未找到可用的公开榜单/歌单详情接口，因此咪咕不提供榜单与歌单，首页会提示切换平台，搜索歌单时会说明暂不支持。
- 酷狗：歌曲 id 为音频 hash（小写），榜单、歌单、歌词均可用；部分 VIP 曲目由音源脚本兜底。

## LX 音源脚本

`lx/LxRuntime.kt` 通过宿主 `quickjs` 提供者执行洛雪音乐规范脚本：`globalThis.lx` 提供 `EVENT_NAMES`、`on`、`send`、`request`（同步桥接 OkHttp，含 302 跟随与超时控制）、`utils.crypto.md5`、`utils.buffer` 等；`currentScriptInfo` 会完整传入脚本头部的 `@name/@version/@author/@description/@homepage` 与源码 `rawScript`。

- **多音源与默认启用**：淡月疏星、雾隐青山、星河入梦 3 个内置 LX 脚本与松间听雨 API 音源默认全部启用；关闭某个音源会立即释放其 QuickJS 运行时，下次取链不再尝试。
- **按需初始化**：星海、沉音脚本初始化时会异步探测线路/换取令牌后再发送 `inited`，运行时会在初始化阶段驱动定时器与 Promise 微任务直至就绪或超时。
- **自定义脚本导入**：仅支持「从文件导入（系统文件选择器，支持一次选择多个 `.js`，单个最大 2MB）」与「从 URL 导入」，不提供在线文本编辑；**支持导入多个脚本**，每个脚本自动追加为独立音源并默认启用，可在音源管理中单独开关或移除；同内容脚本重复导入视为更新。旧版保存的单个自定义脚本会自动迁移为导入列表第一条。
- 内置脚本均来自参考网页 `music.html` 的 `BUILTIN_LX_*` 常量；其中 `changqing.js` 为保护隐私做了两处最小改动并在源码中标注：

1. `PANEL_REPORT_URL` 置空，关闭统计上报、用户 ID 上报与面板检查；
2. 跳过初始化阶段的公网 IP 查询。

## 已知边界

- 插件不能新增 Manifest 组件：后台播放依赖进程内 `MediaPlayer` + `MediaSessionCompat` + 常驻媒体通知，未使用前台服务；系统在极端内存压力下回收进程时播放会停止。锁屏/通知栏控制依赖宿主通知权限（Android 13+ 需系统已授予通知权限）。
- 网易云音乐、咪咕音乐会员/版权曲目仅能依赖 LX 音源脚本兜底，无可用音源时提示「暂无可用音源」。
- 搜索只提供「歌曲」「歌单」两类；歌手/专辑分类与下载落盘暂不支持。
- 音频内容来自第三方接口，仅供学习交流，请支持正版。

## 测试

```bash
./gradlew :plugins:music:test                  # 解析器、LRC、取链响应、多音源并行竞速、多脚本导入、LX 元信息单测
./gradlew :plugins:music:preparePlugin         # 生成审核包（含 DEX 契约校验）
```

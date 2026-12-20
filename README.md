# AllMusicAggregateApi

AllMusic 的聚合音乐源插件：在单个音乐 API 中同时接入网易云与哔哩哔哩（B 站）音乐源，点歌时依据输入形态自动路由至对应的子源处理。

> **服主部署指南**：零基础分步安装 AllMusic、聚合源、网易云源与 B 站源，请参见 [安装手册](安装手册.md)。

AllMusic 主体每次点歌仅将输入交给单个音乐 API（`config.json` 中的 `defaultApi`，或命令中显式指定的 API 名称）。由于官方 `netapi` 仅识别纯数字 ID，而部分 B 站子源会将纯数字归一化为 av 号，二者无法直接共存。本插件在不修改 AllMusic 主体的前提下，将多个子源聚合为一个统一入口，并同时保留各子源原有的独立 ID。

> **宿主版本要求**：需 AllMusic 4.3.3 及以上（[Coloryr/AllMusic](https://github.com/Coloryr/AllMusic)，PR #138 合并后的 main 分支）。4.3.2 及更早版本缺少 `IMusicApi.getPlayHeaders` 与 `getPlayBackupUrls`，无法转发播放请求头与备用地址。

## 功能

| 能力 | 说明 |
|---|---|
| 自动分流 | `/music BV1GJ411x7h7` 路由至 B 站源，`/music 33894312` 路由至网易云源，无需记忆各源格式差异 |
| 显式指定 | 仍可使用 `/music bilibili BV1xx` 与 `/music netapi 186016`（各子源仍以自身 ID 注册） |
| 合并搜索 | `/music search 晴天` 同时检索全部已启用子源，结果行按来源标注 `[网易云] ` 或 `[B站] ` 前缀 |
| 播放与歌词 | 播放地址解析、歌词获取、歌单处理与忙状态查询均按歌曲 ID 所属子源转发 |
| 播放请求头转发 | 将子源声明的播放请求头（如 B 站 CDN 的来源校验头）经宿主下发客户端 |
| 备用地址回落 | 转发子源声明的备用播放地址，由宿主在起播失败时依次尝试 |
| 无侵入集成 | 全部逻辑封装于本 API JAR 内，无需修改 AllMusic 主体及其他插件 |

## 识别规则

路由判定仅依据输入的原始形态，不将判定权下放给子源。由于官方 `netapi` 仅接受纯数字，而 B 站子源会将任意字符串中的首段数字提取为 av 号（例如 `https://space.bilibili.com/123456` 会被误判为 `av123456`），直接交由子源互相试探必然产生误判。

| 输入形态 | 目标音乐源 | 示例 |
|---|---|---|
| 纯数字 | 网易云 | `33894312` |
| 网易云域名（含 `y.music.163.com`、`163cn.tv` 短链） | 网易云 | `https://music.163.com/song?id=33894312` |
| `BV` 号、`av` 号、B 站视频链接 | B 站 | `BV1GJ411x7h7`、`https://www.bilibili.com/video/av170001?p=3` |
| B 站短链 `b23.tv`、`bili2233.cn` | 先展开再判定 | `https://b23.tv/BV1GJ411x7h7` |
| 番剧 / 剧集地址 | 忽略，并在日志提示改用单集 BV 号 | `https://www.bilibili.com/bangumi/play/ep309892` |
| 个人空间、直播间、专栏等非稿件页 | 忽略 | `https://space.bilibili.com/123456` |

网易云链接同时支持查询参数与路径两种形式：`/song?id=1`、`/#/song?id=1`、`/song/1`、`/#/song/1`、`/program?id=1`、`/program/1`（播客）、`/dj?id=1`、`/radio?id=1`、`/mv?id=1`、`/discover/toplist?id=1` 均可提取其中的数字 ID。播客（`program`）与电台（`dj`）的点歌解析由 `netapi` 自身处理，提取数字 ID 后即可正常播放。

短链（`163cn.tv` / `b23.tv` / `bili2233.cn`）在判定前会先跟随 HTTP 重定向获取目标地址，要求代理节点可访问外网；关闭 `resolveShortLinks` 后，短链将按普通字符串处理（通常无法识别，不会误路由至其他源）。

## 安装

1. 将 `AllMusicAggregateApi.jar` 放入 `plugins/AllMusic/api/`；
2. 将子源 JAR（`netapi-*.jar`、[AllMusicBilibiliApi](https://github.com/Huaxidesu/AllMusicBilibiliApi) 的 `bilibili-source-*.jar`）放入 `plugins/AllMusic/api/libs/`；
3. 将 `plugins/AllMusic/config.json` 中的 `defaultApi` 修改为 `allmusic`；
4. 重启代理。

`api/libs/` 为二级子目录：AllMusic 仅扫描 `api/` 根目录下的 JAR，将子源放入子目录可避免被宿主重复注册。

首次启动将生成 `plugins/AllMusic/aggregate.json`：

```json
{
  "subDirectory": "api/libs",
  "defaultSource": "netapi",
  "sources": ["netapi", "bilibili"],
  "searchPerSource": 8,
  "resolveShortLinks": true
}
```

| 键 | 说明 |
|---|---|
| `subDirectory` | 子源 JAR 目录，相对 `plugins/AllMusic` |
| `defaultSource` | 输入形态无法判定来源时交由的默认子源（纯数字默认路由至此） |
| `sources` | 参与自动分流与合并搜索的子源列表，顺序决定回退顺序与搜索结果排列顺序 |
| `searchPerSource` | 合并搜索时每个子源返回的结果条数上限 |
| `resolveShortLinks` | 是否在判定前展开 `163cn.tv` / `b23.tv` 短链（需要外网访问能力） |

未指定 API 名称的 `/music search` 会交由 `config.json` 中的 `defaultApi`（即本聚合源）处理，因此会**同时检索全部子源**并合并结果；如需仅检索单一子源，请执行 `/music searchapi netapi <关键词>` 或 `/music searchapi bilibili <关键词>`。

## 命令

全部沿用 AllMusic 原生命令，未新增自定义指令：

| 命令 | 效果 |
|---|---|
| `/music <ID 或链接>` | 按输入形态自动分流 |
| `/music bilibili <ID>` | 显式指定 B 站音乐源 |
| `/music netapi <ID>` | 显式指定网易云音乐源 |
| `/music search <关键词>` | 合并搜索（来源见每行方括号前缀） |
| `/music searchapi allmusic <关键词>` | 同上，显式指定聚合源 |
| `/music select <序号>` | 选中搜索结果 |
| `/music list` | 查看当前队列 |

## 构建

```powershell
./build.ps1                       # 生成 AllMusicAggregateApi.jar 并复制到 BC 的 api 目录
./build.ps1 -NoDeploy             # 仅生成构建产物，不执行复制
```

构建依赖：JDK 8（默认使用 `D:/Library/DevelopmentKit/Java/Zulu/zulu8`）与 AllMusic 服务端插件 JAR（默认读取 `BC/plugins/[bungeecord]AllMusic_Server-4.3.3.jar`，仅用于编译期引用，不打入产物），均可通过 `-JavaHome` 与 `-AllMusicJar` 参数覆盖。

构建产物根目录会写入单字节内容为 `'2'` 的 `version` 条目：当 AllMusic 的 API 加载器读取不到该条目或首字节不为 `'2'` 时，会输出「旧版API，跳过加载」并忽略该插件。

## 实现

| 类 | 职责 |
|---|---|
| `AggregateApi` | 注册 ID 为 `allmusic` 的聚合源，按判定结果将 `IMusicApi` 方法转发至对应子源 |
| `ShellNetapiApi` / `ShellBilibiliApi` | 与子源同名的占位实现，使插件初始化阶段即在映射表中注册 `netapi` 与 `bilibili` |
| `SourceRegistry` | 扫描子目录、使用 `URLClassLoader` 加载子源并按 `getId()` 建立索引 |
| `Router` | 输入形态判定与歌曲 ID 提取 |
| `ShortLinks` | `163cn.tv` / `b23.tv` 短链重定向解析（带缓存） |
| `AggregateConfig` | `aggregate.json` 配置文件读写 |

关键实现机制：

- **子源采用独立类加载器加载**：以 `IMusicApi.class` 的类加载器作为父加载器，使子源与宿主共享 `IMusicApi`、`SongInfoObj` 与 Gson 等类型，无需通过反射构造对象。
- **注册仅替换既有键值**：由于宿主在遍历 `AllMusic.MUSIC_APIS` 执行 `reload` 期间新增键值会触发 `ConcurrentModificationException`，占位类可确保 `netapi` 与 `bilibili` 键值在初始化时已存在；配置中额外声明的子源将延迟至下一 tick 注册。
- **保留子源自身构造的 `SongInfoObj`**：其 `api` 字段仍指向 `netapi` 或 `bilibili`，占位类同时将该 ID 转发至真实子源实例，播放阶段按 `SongInfoObj.getApi()` 获取播放地址时可直接命中对应实现，无需改写对象。

## 说明

- 本仓库仅包含接口适配与路由逻辑，**不内联、不重打包任何第三方音乐 API**，子源 JAR 需由部署者自行准备。
- 子源 JAR 须兼容代理端所使用的 Java 运行时版本。在 Java 8 代理环境下加载基于 Java 21 编译的子源会抛出 `UnsupportedClassVersionError`，需使用目标 Java 版本重新编译对应子源。
- 搭配 [AllMusicBilibiliApi](https://github.com/Huaxidesu/AllMusicBilibiliApi) 使用时，B 站音频采用客户端直连播放（不经过代理转发或重封装），服务端与客户端均需使用 AllMusic 4.3.3 及以上版本（含 PR #138 的播放请求头下发与客户端分片 MP4 解码）。
- `/music <序号>`、`/music select <序号>` 等命令行为由上游宿主版本决定，请以所用的 AllMusic 版本为准。

## 来源与致谢

本插件依赖或对接以下开源项目：

- [Coloryr/AllMusic](https://github.com/Coloryr/AllMusic)（GPL-3.0）—— 宿主插件，本插件实现其提供的 `IMusicApi` 接口。
- [Coloryr/netapi](https://github.com/Coloryr/netapi)（AGPL-3.0）—— 网易云音乐源。
- [Huaxidesu/AllMusicBilibiliApi](https://github.com/Huaxidesu/AllMusicBilibiliApi)（GPL-3.0-only）—— 哔哩哔哩音乐源。

后两者以独立 JAR 形式置于 `api/libs/` 目录，由本插件动态加载调用；本仓库不包含上述项目的源码与构建产物。

再分发或对外提供本插件时，请同时遵守上述项目的开源许可证要求。

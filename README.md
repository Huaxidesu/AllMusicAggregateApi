# AllMusicAggregateApi

AllMusic 的聚合音乐源：一个 API 同时挂网易云与哔哩哔哩，点歌时按输入形态自动判定走哪个源。

AllMusic 本体一次点歌只把输入交给一个音乐 API（`config.json` 的 `defaultApi`，或命令里显式写的 API 名），
官方 netapi 只认纯数字 ID，B 站的 netapi 又会把纯数字归一化成 av 号，两者无法共存。本插件在不修改
AllMusic 的前提下把多个子源聚合成一个音乐源，并额外保留每个子源自己的 ID。

## 功能

| 能力 | 说明 |
|---|---|
| 自动分流 | `/music BV1GJ411x7h7` 走 B 站，`/music 33894312` 走网易云，无需记 ID 格式 |
| 显式指定 | `/music bilibili BV1xx`、`/music netapi 186016` 仍然可用（子源以自身 ID 一并注册） |
| 合并搜索 | `/music search 晴天` 同时查两个源，结果按来源打 `[网易云] ` / `[B站] ` 前缀 |
| 播放与歌词 | 播放链接、歌词、歌单、忙状态都按 ID 形态回落到对应子源 |
| 不改本体 | 全部逻辑在 API jar 内，AllMusic 本体与其它插件不动 |

## 识别规则

判定只看输入的原始形态，不把判定权交给子源 —— 官方 netapi 只认纯数字，B 站子源却会把任意字符串里
的第一段数字当作 av 号（`https://space.bilibili.com/123456` 会变成 `av123456`），互相判定必然误伤。

| 输入形态 | 交给 | 示例 |
|---|---|---|
| 纯数字 | 网易云 | `33894312` |
| 网易云域名（含 `y.music.163.com`、`163cn.tv` 短链） | 网易云 | `https://music.163.com/song?id=33894312` |
| `BV` 号、`av` 号、B 站视频链接 | B 站 | `BV1GJ411x7h7`、`https://www.bilibili.com/video/av170001?p=3` |
| B 站短链 `b23.tv`、`bili2233.cn` | 先展开再判定 | `https://b23.tv/BV1GJ411x7h7` |
| 番剧 / 剧集地址 | 不处理，日志提示改用单集 BV 号 | `https://www.bilibili.com/bangumi/play/ep309892` |
| 个人空间、直播间、专栏等非稿件页 | 不处理 | `https://space.bilibili.com/123456` |

网易云链接同时支持查询串与路径两种写法：`/song?id=1`、`/#/song?id=1`、`/song/1`、`/#/song/1`、
`/program?id=1`、`/program/1`（播客）、`/dj?id=1`、`/radio?id=1`、`/mv?id=1`、`/discover/toplist?id=1`
都能取出其中的数字 ID。播客（`program`）与电台（`dj`）的点歌由 netapi 自身处理，只要取出数字 ID 即可播放。

短链（`163cn.tv` / `b23.tv` / `bili2233.cn`）在判定前先跟随跳转拿到最终地址，需要代理能访问外网；
关闭 `resolveShortLinks` 后短链会按普通字符串处理（通常判定失败，不会误判成另一个源）。

## 安装

1. 把 `AllMusicAggregateApi.jar` 放进 `plugins/AllMusic/api/`；
2. 把子源 jar（`netapi-*.jar`、[AllMusicBilibiliApi](https://github.com/Huaxidesu/AllMusicBilibiliApi) 的 `bilibili-source-*.jar`）放进 `plugins/AllMusic/api/libs/`；
3. 把 `plugins/AllMusic/config.json` 的 `defaultApi` 改成 `allmusic`；
4. 重启代理。

`api/libs/` 是子目录：AllMusic 只扫描 `api/` 下一层的 jar，子源放在子目录里就不会被它再单独注册一次。

首次启动会生成 `plugins/AllMusic/aggregate.json`：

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
| `subDirectory` | 子源 jar 目录，相对 `plugins/AllMusic` |
| `defaultSource` | 输入形态判不出源时交给哪个子源（纯数字默认走这里） |
| `sources` | 参与自动判定与合并搜索的子源，顺序即回退顺序与搜索结果的排列顺序 |
| `searchPerSource` | 合并搜索时每个源取回的条数 |
| `resolveShortLinks` | 是否在判定前展开 `163cn.tv` / `b23.tv` 短链（需要外网） |

不带 API 名的 `/music search` 走 `config.json` 的 `defaultApi`，也就是本聚合源，因此会**同时查两个源**并合并；
想只查某一个源用 `/music searchapi netapi <关键词>` 或 `/music searchapi bilibili <关键词>`。

## 命令

命令全部沿用 AllMusic 自带的，没有新增：

| 命令 | 效果 |
|---|---|
| `/music <ID 或链接>` | 按形态自动分流 |
| `/music bilibili <ID>` | 显式走 B 站 |
| `/music netapi <ID>` | 显式走网易云 |
| `/music search <关键词>` | 合并搜索（来源见每行的方括号前缀） |
| `/music searchapi allmusic <关键词>` | 同上，显式指定聚合源 |
| `/music select <序号>` | 选中搜索结果 |
| `/music list` | 当前队列 |

## 构建

```powershell
./build.ps1                       # 产物 AllMusicAggregateApi.jar，并复制到 BC 的 api 目录
./build.ps1 -NoDeploy             # 只出包
```

依赖：JDK 8（默认取 `D:/Library/DevelopmentKit/Java/Zulu/zulu8`）、目标机器上的 AllMusic 插件 jar
（默认 `BC/plugins/[bungeecord]AllMusic_Server-4.2.9.jar`，仅编译期引用，不打包）。参数 `-JavaHome`
与 `-AllMusicJar` 可覆盖。

jar 根会写入单字节内容为 `2` 的 `version` 条目：AllMusic 的 API 装载器读不到该条目或首字节不是
`'2'` 时会打印「旧版API，跳过加载」，这是最容易出错的一步。

## 实现

| 类 | 职责 |
|---|---|
| `AggregateApi` | ID 为 `allmusic` 的聚合源，12 个接口方法按判定结果转发 |
| `ShellNetapiApi` / `ShellBilibiliApi` | 与子源同名的占位实现，让插件装载时就把 `netapi` / `bilibili` 两个 ID 注册进映射表 |
| `SourceRegistry` | 扫描子目录、用 URLClassLoader 装载子源并按 `getId()` 建索引 |
| `Router` | 输入形态判定与 ID 提取 |
| `ShortLinks` | `163cn.tv` / `b23.tv` 短链展开（带缓存） |
| `AggregateConfig` | `aggregate.json` 读写 |

三点实现细节：

- **子源用独立类加载器装载**，父加载器取 `IMusicApi.class` 的加载器，因此子源与插件共享
  `IMusicApi`、`SongInfoObj`、gson 等类型，不需要反射拼装对象。
- **注册只替换已存在的键**：插件正在遍历 `AllMusic.MUSIC_APIS` 逐个 `reload`，此时新增键会抛
  `ConcurrentModificationException`。占位类保证了 `netapi` / `bilibili` 两个键必然已存在，
  配置里额外的子源排到下一 tick 注册。
- **子源自己构造 `SongInfoObj`**，其 `api` 字段就是 `netapi` / `bilibili`；占位类同时把这两个
  ID 指向真实子源，所以播放期按 `SongInfoObj.getApi()` 取播放链接时仍然命中正确实现，
  不需要改写对象。

## 说明

- 本仓库只包含胶水代码，**不内联、不重打包任何第三方音乐 API**；子源 jar 由使用者自行准备。
- 子源 jar 必须能在代理所用的 Java 版本上加载。Java 8 代理上跑 Java 21 字节码的子源会抛
  `UnsupportedClassVersionError`，这与本插件无关，需要用对应版本重新编译子源。
- 搭配 [AllMusicBilibiliApi](https://github.com/Huaxidesu/AllMusicBilibiliApi) 使用时，B 站音频采用客户端直连播放（不经过代理转发或重封装），客户端需支持 fMP4 解码（如 [Huaxidesu/AllMusic](https://github.com/Huaxidesu/AllMusic)）。
- AllMusic 版本差异：已装的 4.1.8 中 `/music <序号>` 不生效（结果行上的「点我选择」链接会点成歌曲 ID），
  需要用 `/music select <序号>`。这与本插件无关，是上游该版本的行为。

## 来源与致谢

本插件依赖或对接以下开源项目：

- [Coloryr/AllMusic](https://github.com/Coloryr/AllMusic)（GPL-3.0）—— 宿主插件，本插件实现它提供的 `IMusicApi` 接口。
- [Coloryr/netapi](https://github.com/Coloryr/netapi)（AGPL-3.0）—— 网易云音乐源。
- [Huaxidesu/AllMusicBilibiliApi](https://github.com/Huaxidesu/AllMusicBilibiliApi)（GPL-3.0-only）—— 哔哩哔哩音乐源。

后两个以独立 jar 的形式放在 `api/libs/` 目录，由本插件加载调用；本仓库不包含这三个项目的源码与 jar 文件。

再分发或对外提供本插件时，请同时遵守上述项目的许可证。

# Bills 弹幕重构与 BiliPai 迁移方案

2026-12-24 提案 · 2026-12-31 修订 · 在线点播、离线播放和直播 · 待实现与实测

**Bills 管播放和数据，BiliPai 引擎管排轨和绘制。** 保留 Media3 视频 `SurfaceView`，移植 BiliPai 的 `danmaku-engine`，通过验收后完整替换 DanmakuFlameMaster（DFM）。首版交付普通 View 和独立 SurfaceView 两种弹幕后端，每个播放会话只运行一种。“设置 → 弹幕设置”提供独立的渲染方式和刷新率偏好，均默认自动，三端共用选择策略。

| 场景 | 保留 Bills 的能力 | 采用或验证 BiliPai 的做法 | 判定组合是否值得保留 |
| --- | --- | --- | --- |
| 点播起播与跨段 | 在途请求复用、预取晋升、取消隔离 | 当前段优先、相邻窗口增量推进 | 首条有效弹幕不更晚，跨段不闪空，减少无用请求或整窗重建 |
| 跳转与暂停 | 播放器事件、暂停防回退和迟到数据回归用例 | 时间轴游标、排轨、空白休眠 | 先通过在屏位置恢复，暂停稳定后无连续绘制 |
| 离线与直播 | 旧缓存兼容、消息身份和入口过滤 | 按窗口处理、批量追加 | 减少重读或提交次数，不牺牲显示量与首绘延迟 |
| 画面与交互 | 播放器复用、全屏与小窗交接 | 双后端、文字缓存、帧调度 | 同等显示量下比较长帧、视频掉帧、内存和功耗 |

**决策顺序：正确性 → 播放稳定 → 性能收益 → 维护成本。** 先用第 4 节的固定样本验证引擎，再按第 7 节逐项对照。表中是目标，不是实测结论。组合不占优时采用该场景更好的一方；差异落在测量波动内时保留简单实现，不叠加两套执行路径。

## 1. 移植的具体版本和边界

以重构开始时 Bills 的最新代码为基线。现有行为参考[弹幕渲染与生命周期](danmaku-rendering.md)和[播放器状态与性能](player-performance.md)。[问题 #18 评论区](https://github.com/dhs0319/Bills/issues/18) 的遮挡现象仍纳入回归；旧尺寸的黑色绘制残留是排查方向，尚未在反馈机型上确认根因。

锁定 [BiliPai 0dd692c](https://github.com/jay3-yy/BiliPai/tree/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine)，其 [UPSTREAM.md](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/UPSTREAM.md) 记录了[字节上游 577d3f4](https://github.com/bytedance/DanmakuRenderEngine/tree/577d3f4e170283a5bdb198af3ca924b8c32d1ab4)。后续升级按提交审查差异，避免直接跟随主分支。

| 源码范围 | Bills 的处理 |
| --- | --- |
| [字节引擎及 BiliPai 对它的修改](https://github.com/jay3-yy/BiliPai/tree/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/bytedance/danmaku/render/engine) | 复用控制器、数据游标、测量排轨、绘制缓存、缓冲准入和帧调度。保留原目录，方便对照后续修复。 |
| [BiliPai 引擎适配层](https://github.com/jay3-yy/BiliPai/tree/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/android/purebilibili/danmaku/engine) | 一起移植 `DanmakuRenderView`、`ByteDanceDanmakuEngine`、模型和反向轨道。两套包在同一个模块编译，保留内部可见性。蒙版、图片等被引用的类型可保留，首版关闭相关功能。 |
| [播放器图层选择](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/danmaku/DanmakuOverlayViewPolicy.kt)及应用层 | 只参考。BiliPai 的分段管理、[合并策略](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/danmaku/DanmakuMerger.kt)、刷新率策略和播放器接线并非复制引擎就能获得。沿用 Bills 的播放会话、网络、协议、缓存、账号和设置。 |
| BiliPai 解析器和扩展弹幕 | 不接第二套 protobuf、JSON、BAS、脚本解析或额外资源请求。首版覆盖 Bills 现有常规文字弹幕。 |

**模块落点**　新增 Android Library `:infra:danmaku-engine`，由 `:infra:player` 通过 `implementation` 依赖。引擎不引用 Bills 业务模块、Compose、Hilt 或 Media3。`:infra:player` 负责把 `:core:model` 的输入转为引擎数据，页面和 `:core:danmaku` 均不导入上游类型。两个包里同名的 `DanmakuItem` 和 `DanmakuWindow` 用 Kotlin 导入别名区分。

- 在 [settings.gradle.kts](../settings.gradle.kts) 注册模块，照 [infra/player](../infra/player/build.gradle.kts) 和[版本目录](../gradle/libs.versions.toml) 配置。BiliPai 模块使用 AGP 9、compileSdk 37、minSdk 26 和 Java 21。Bills 保持 AGP 8.13.2、Kotlin 2.2.21、compileSdk 36、minSdk 24、Java/Kotlin 字节码 17 和现有协程版本。将选取的 Jupiter 用例适配到项目 JUnit 4。
- 对照[上游构建文件](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/build.gradle.kts)保留 `BuildConfig` 所需的命名空间和生成选项，或移除日志对它的依赖。逐项审查高版本 API、类加载和资源引用。API 24/25 必须冷启动、播放和退出成功。仅在 API 29+ 且硬件 Canvas 可用时使用 `RenderNode`，其余走文字绘制路径。独立 Surface 的 API 26 调用和高版本帧率请求需隔离，禁止提高最低系统版本来绕过检查。
- 在新模块记录来源提交、保留目录、排除项和 Bills 补丁。保留[模块许可证](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/LICENSE)、原文件头、修改声明及适用的 NOTICE。结合 [BiliPai 根许可证](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/LICENSE) 和 [Bills 许可证](../LICENSE) 逐项核对新增适配代码及无文件头文件，发布前检查源码和 APK 的声明归属。

### 1.1 旧实现的取舍

先查清两边的实现分别落在哪一层。BiliPai 应用层更合适的策略可以移入 Bills 对应的业务模块，优先复用现有网络和播放接口。若 Bills 的实现更合适，保留并通过新引擎接口接入。每项职责只保留一个执行入口。例如网络预取负责提前拿到下一段，`rollWindowForward` 负责把已收到的数据送入渲染时间轴，两者可以同时保留。

| 处理方式 | 具体逻辑 | 边界和验证 |
| --- | --- | --- |
| 保留在线会话优化 | `VodDanmakuSession` 复用进行中的预取和已完成分段，关闭时取消未完成请求，失败重试有冷却，换源后隔离迟到结果 | 用 [VodDanmakuSessionTest](../core/playback/src/test/java/com/dhs0319/bills/core/playback/VodDanmakuSessionTest.kt) 核对请求次数、预取晋升和取消顺序。渲染层不再请求分段或另设重试。 |
| 保留离线复用 | `OfflineDanmakuSession` 重复绑定同一任务时复用已就绪数据，切换任务时取消旧加载。屏蔽等级变化只使筛选结果失效，不清空已解码的数据 | 用 [OfflineDanmakuSessionTest](../feature/download/src/test/java/com/dhs0319/bills/feature/download/player/OfflineDanmakuSessionTest.kt) 核对读取次数和定位结果。禁止再为整部视频复制一份引擎对象。 |
| 保留直播入口过滤 | 按房间和 `localId` 只处理新增消息，隐藏时推进游标，跳过映射和提交 | 检查重开不补发、切房无残留。游标负责消息身份，内容相同但 ID 不同的消息按用户的合并设置处理。 |
| 保留宿主侧减负 | 关闭或无可用数据时避免无效初始化，已就绪的跳转避免额外清屏，配置未变时不重复提交 | 对比引擎创建次数、重复提交、首帧和空闲唤醒。若引擎已自行消除重复工作，删除等效的外层控制。 |
| 交给新引擎 | 轨道和碰撞、文字测量与缓存、时间轴游标、帧调度、空白休眠、绘制线程和释放 | 优先使用 [DanmakuEngine](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/android/purebilibili/danmaku/engine/DanmakuEngine.kt) 与宿主已有接口。每项工作只由一处驱动，避免两套计时、排轨、缓存或定时唤醒互相干扰。 |
| 只保留回归用例 | 暂停回退、暂停缩放、隐藏后重开、跳转后数据迟到、字重变化、繁忙时退出 | 在两种新后端上先跑相同场景。通过就保留测试。失败时定位数据、宿主或引擎中的具体原因，在相应层最小修复。 |
| 随 DFM 删除 | `CanvasDanmakuView`、`WindowParser`、`pendingWindows`、`PlayerDanmakuSync` 强制同步、手动刷新字形缓存、旧 Canvas 回退和 `DanmakuRelease` 线程 | 不复制 DFM 的消息顺序、缓存标志、锁或线程退出补丁。弹幕层继续禁止绘制黑边。新后端的兼容回退按第 2.3 节执行。 |

**判断收益的依据**　请求数、读取次数、是否提交过期数据等可用确定性测试证明。涉及流畅度、内存和功耗的结论按第 7.3 节对照验证。双方有重叠时对照相同输入下的结果。若 Bills 的处理确有优势，可在对应层替换上游的局部实现，保留单一执行路径和回归测试。涉及引擎内部的改动单独记录，便于后续升级复核。

## 2. 视频层与弹幕层

[DanmakuRenderView](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/android/purebilibili/danmaku/engine/DanmakuRenderView.kt) 有两条路径。`usesIndependentSurface = false` 创建普通 `DanmakuView`，`true` 创建 `DanmakuSurfaceView`。两条路径共用同一套排轨、缓存和时钟逻辑。弹幕层均不使用 TextureView。

### 2.1 建议的视图树

从底到顶，延续 Bills 现有的 `AndroidView` 和挂载位置。

```text
Compose 播放器容器（不透明黑色底，限定在播放器范围）
├─ AndroidView → PlayerView
│  ├─ exo_content_frame → SurfaceView    Media3 输出视频，按比例缩放
│  └─ exo_overlay → DanmakuRenderView   MATCH_PARENT，透明，不接管触摸
│                   └─ 二选一
│                      ├─ DanmakuView         窗口内绘制
│                      └─ DanmakuSurfaceView  独立透明层和绘制线程
└─ Compose 字幕、手势、控制栏、面板      按各页面已有顺序叠放
```

- **视频**　保留现有解码器、`resizeMode`、绑定和首帧逻辑。三个入口均保留 `setEnableComposeSurfaceSyncWorkaround(true)` 和 `setKeepContentOnPlayerReset(true)`，在线保留 `exo_content_frame` 的比例预设，避免同时改变视频时序。[Media3 的输出选择建议](https://developer.android.com/media/media3/ui/surface)支持常规播放优先使用 SurfaceView，可保留视频直出、帧时序和功耗方面的优势。只在确有视频变换需求时另测 TextureView。
- **背景**　[SurfaceView](https://developer.android.com/reference/android/view/SurfaceView) 有独立合成层。透明弹幕 Surface 覆盖整个容器时，超出视频的区域可能露出下层内容。普通 View 取消第二块独立 Surface 后，视频范围以外应显示播放器底色。保留全宽弹幕，禁止弹幕层清黑、绘制视频边界或跟踪视频矩形。若仍透出，检查宿主背景、裁剪、过渡透明度和视频 Surface 实际边界，单独定位。
- **弹幕**　复用 [PlayerView](https://developer.android.com/reference/androidx/media3/ui/PlayerView) 的 overlay，根据实际后端传入 `usesIndependentSurface`。两种后端都调用 `setRendererTouchable(false)` 并关闭焦点。普通 View 只让弹幕子 View 失效。独立 SurfaceView 使用 `setZOrderMediaOverlay(true)`，显式控制内部视图的可见性，避免仅调整 Compose 父层透明度。两者都不逐帧写 Compose 状态或请求布局。
- **全屏与小窗**　同一详情页切全屏只改约束，避免用全屏标志作 `remember` 键。尺寸稳定后按当前时间和新宽高重排，动画中每帧最多合并处理一次尺寸变更。跨宿主保留 `PlayerViewTargetBinder` 和 `PlayerView.switchTargetView`。应用内小窗沿用独立 PlayerView 和同一播放器，不带弹幕。返回时重新对齐，旧宿主释放不得解绑新宿主。

### 2.2 BiliPai 如何选择后端

BiliPai 的[播放器入口](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/ui/section/VideoPlayerSectionHosts.kt)会调用 `shouldUseIndependentDanmakuSurface`，将结果传给渲染视图。构造参数默认值为 `false`，实际播放取决于设备和场景。[用户设置](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/settings/ContentDisplayPreferencesUi.kt)提供刷新率偏好，源码中未发现直接切换弹幕后端的选项。

| BiliPai 的判断条件 | 实际弹幕后端 |
| --- | --- |
| Android 10 及以下 | 普通 View |
| 视频使用 TextureView、启用 Anime4K、进入画中画或全屏氛围光生效 | 普通 View |
| [Android 13 兼容规则](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/core/util/VideoSurfaceCompatibility.kt)命中 vivo、iQOO、小米、Redmi 或 POCO | 普通 View |
| Android 11 及以上且未命中上述条件 | 独立 SurfaceView |

独立弹幕 Surface 可以把绘制分到其他线程，也引入透明缓冲区、额外合成和独立的尺寸与销毁时序。普通 View 避开第二个 Surface 的协调成本，但 [DanmakuController](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/bytedance/danmaku/render/engine/control/DanmakuController.kt) 的查询、测量、排轨和绘制可能挤占主线程。高密度、半透明和高刷新率是重点风险。上游按兼容性选择后端，弹幕密度和持续掉帧主要影响目标帧率。Bills 的手动选择是本次新增设计。

### 2.3 Bills 如何决定实际后端

按以下优先级计算。设置选项和存储见第 5.1 节。

1. **先判断能否显示。** 无源、关闭、后台或不承载弹幕的小窗停止绘制，保留偏好。恢复可见后重新判断。
2. **排除不支持的组合。** 首版建议沿用 API 30 起点。低版本、视频使用 TextureView、图层冲突、命中已确认的兼容性问题，或本会话独立绘制失败时，使用普通 View。手动选择也遵守这些条件。BiliPai 的品牌规则作为测试线索，是否纳入 Bills 由实测决定。只检测 Bills 实际存在的播放场景。
3. **应用手动选择。** 支持两种后端时，用户选哪种就用哪种。独立 SurfaceView 暂不可用时保留原偏好，设置页说明限制，调试信息记录实际后端和原因。
4. **自动选择。** 在符合条件且第 7 节验证有明确收益的设备和场景优先独立 SurfaceView。效果相近或尚未验证时优先普通 View。把规则集中在播放器模块，避免每个页面各维护一套判断。不要根据瞬时弹幕密度、温度或掉帧频繁重建后端。

**切换与回退**　用户修改方式或场景变化时，先比较实际后端。结果相同则复用。结果变化时停止旧帧回调、撤销帧率请求、解绑并释放旧渲染器，再创建新渲染器。保留视频 PlayerView、播放意图、时钟、已准备分段和直播游标，按第 4 节恢复当前画面。切换不重新请求弹幕，不重置视频进度。全屏尺寸变化本身不触发切换。

独立 Surface 只在有效且尺寸就绪时提交。销毁时停止提交，作废旧回调。短暂失效属于正常生命周期。可捕获的创建或绘制异常触发本会话一次性回退普通 View，避免反复重试。原生驱动崩溃无法靠此路径捕获，需用兼容规则规避。

## 3. 现有调用链和改造清单

| 场景 | 现有数据流 | 迁移时保留的职责 |
| --- | --- | --- |
| 在线 | `VodDanmakuRepository` / `DanmakuProtoMapper` → `VodDanmakuSession` → `StreamPlaybackSessionImpl` → `VideoViewModel` → `VideoPlayerPane.VideoDanmakuLayer` | gRPC 分段、权重屏蔽、当前段优先、下一段预取、段首按需补前段、关闭时取消未完成请求并保留已就绪数据。 |
| 离线 | `VideoDownloadRepository.loadDanmaku` → `OfflineDanmakuSession` → `DownloadPlayerViewModel` → `DownloadPlayerPane.DownloadDanmakuLayer` | 保留下载时的 `DmSegCache` 请求和旧 `danmaku.pb` 兼容性。播放时按开关加载，按当前位置筛选和提交窗口，不联网补弹幕。磁盘分段是否采用见第 4.4 节。 |
| 直播 | `LiveRoomMessageRepository` → `LiveViewModel.roomSession` → `LivePlayerPane.LiveDanmakuEffect` → `appendDanmaku` → `appendLive` | 消息会话持有游标，过滤镜像和空文本，向渲染层批量追加。不套用点播跳转或分段预取。 |

三端共用 `rememberDanmakuOverlayState` 和 `DanmakuLayer` → `DanmakuOverlayState` → `DanmakuRenderSession`，目前最终进入 `CanvasDanmakuView` 与 DFM。保留这个页面边界，内部替换如下。

| 文件或目录 | 计划改动 |
| --- | --- |
| `VodDanmakuRepository.kt`、`VodDanmakuSession.kt`、`DanmakuSessionState.kt`、`StreamPlaybackSessionImpl.kt` | 分离分段获取与本地权重筛选；区分前段、当前段和预取段。在线会话统一管理请求，复用已有进度、跳转、倍速和配置事件。 |
| `VideoDownloadRepository.kt`、`OfflineDanmakuSession.kt`、`DownloadPlayerViewModel.kt` | 读取时保留原始权重。区分任务绑定、弹幕开关和筛选变化，去掉仅因屏蔽等级改变而强制重读的路径。 |
| `LiveRoomMessageRepository.kt`、`LiveRoomMessageModels.kt`、`LiveViewModel.kt`、`LivePlayerPane.kt` | 标识消息会话，解耦消费游标与渲染器。保留原订阅和聊天列表，不为弹幕另开连接。 |
| [播放器弹幕目录](../infra/player/src/main/java/com/dhs0319/bills/infra/player/danmaku) 内的 `DanmakuOverlay.kt` | 创建、挂载、解绑 View，收集生命周期，保留 `Segmented` 和 `LiveAppend`。进度只在需要的局部读取。 |
| `DanmakuOverlayState.kt`、`DanmakuRenderSession.kt` | 前者协调可见性、播放事件与幂等释放。后者将播放位置、配置、窗口和直播批次传给当前唯一引擎。旧类只作为定位入口，允许合并职责重复的封装。 |
| `DanmakuRenderSupport.kt`、拟新增 `DanmakuItemMapper.kt`、`DanmakuConfigMapper.kt` | 只复用与 DFM 解耦的数据转换和窗口判断，按第 4、5 节映射。新增文件限于该目录。 |
| `VideoPlayerPane.kt`、`DownloadPlayerPane.kt`、`LivePlayerPane.kt` | 保留现有播放器和事件来源，将两项偏好与实际宿主条件交给共享策略。核对三端的挂载和释放路径。`PlayerViewTargetBinder.kt`、`InAppMiniPlayer.kt` 主要做回归。 |
| `CanvasDanmakuView.java`、`infra/player/build.gradle.kts`、`gradle/libs.versions.toml`、`app/proguard-rules.pro`、`settings.gradle.kts` | 最后移除旧视图、DFM 依赖与别名、混淆规则和旧本地替换配置。 |
| [模型](../core/model/src/main/java/com/dhs0319/bills/core/model/danmaku)、`PlayerSettingsModels.kt`、`AppSettings.kt` | 用独立的渲染方式、刷新率偏好替换 `DanmakuCanvasMode`，分开读写，保留其余设置。 |
| `DanmakuSettingsScreen.kt`、`SettingsViewModel.kt`、`SettingsScreen.kt`、`SettingEntries.kt` | 复用原下拉控件，更新设置项、说明、入口副标题和搜索关键词。播放器内的 `DanmakuSettingsSection.kt` 继续显示原有常规选项。 |
| 拟新增 `DanmakuBackendPolicy.kt`、`DanmakuRefreshPolicy.kt` | 位于播放器弹幕目录。分别计算实际后端与选择原因、目标帧率与调度限制。两者都可用纯函数测试。 |

## 4. 播放行为与引擎适配

### 4.1 六分钟分段与预加载

两边都按 360000 ms 分段，从 1 开始编号。**渲染最多使用相邻三段，下载只取仍有用且尚未就绪的分段。** 以下是拟实施的组合，性能结论待第 7.4 节验证。

| 场景 | 两边的做法 | Bills 迁移选择 |
| --- | --- | --- |
| 起播、续播和跳转 | [Bills 会话](../core/playback/src/main/java/com/dhs0319/bills/core/playback/VodDanmakuSession.kt)依次启动当前段和下一段请求，无需等待当前段完成。[BiliPai 调度](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/danmaku/DanmakuManager.kt)先取当前段，再并发补齐缺失的相邻段。 | 学习 BiliPai 的当前段优先。当前段未缓存且远离段尾时先加载它，完成后再预取下一段。若接近段尾或下一段已在请求，保留 Bills 的并行和复用能力。首段失败也不能阻塞后续段。 |
| 正常跨段 | Bills 能把预取中的请求直接转为当前请求。BiliPai 保持已有时间轴，正常前进时优先增量更新。 | 复用 Bills 的请求表和已解析结果。预取晋升只更新段的角色，数据集未变时不重新提交。新段就绪后由引擎增量接入。 |
| 向前或向后跳转 | [BiliPai 窗口策略](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/danmaku/DanmakuSegmentWindowPolicy.kt)包含前、当前、后三段。Bills 连续播放保留前段，跨段跳转不主动补前段。 | 优先复用相邻段。冷跳到段首且可能仍有跨界弹幕时补前段，跳到段中不为已过期内容发起请求。前段加载独立于当前段显示。 |
| 请求失败或取消 | Bills 当前段失败后有 5 秒冷却，显式跳转可以立即重试。BiliPai 对缺失段设重试时间，并区分成功空段和请求失败。 | 只重试仍需要的失败段，不清空已就绪分段，也不阻塞视频播放。成功返回的空段不重试，已过期的前段直接放弃。下一段预取失败时，接近段尾可有限重试，晋升当前段后按当前段策略处理。沿用现有进度事件、取消和迟到结果隔离逻辑。 |
| 缓存与协议 | [BiliPai 数据层](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/core-data/src/main/java/com/android/purebilibili/data/repository/DanmakuContentRepository.kt)有 8 段、8 MiB 双上限的原始分段缓存，gRPC 不可用时可回退到 HTTP `seg.so`，返回的仍是 Protobuf 分段。[Bills 仓库](../core/danmaku/src/main/java/com/dhs0319/bills/core/danmaku/VodDanmakuRepository.kt)通过 gRPC 获取带权重的数据，在后台筛选。 | **首版在线点播只用 gRPC `DmSegMobile` 获取 Protobuf 分段，不回退到整片 XML。** 复用已解析分段；只有往返跳转或切换过滤条件确实造成重复下载时，才评估有界字节缓存。若实测 gRPC 请求失败是弹幕缺失的主要原因，再评估 HTTP `seg.so` 分段回退，并单独验证其权重筛选结果。 |

#### 请求调度：按段记录状态，按实际剩余时间预取

[当前会话](../core/playback/src/main/java/com/dhs0319/bills/core/playback/VodDanmakuSession.kt)在段号未变且当前段未失败时直接返回，只有当前段记录失败时间。改成延迟预取后，**不能把段号未变视为无事可做**。用既有播放进度、倍速变化、跳转、开关和请求完成事件重新判断；同段只比较下一触发边界和失败冷却时间，不遍历弹幕、不新增轮询。

| 每段状态 | 下一步 |
| --- | --- |
| 未请求 | 先启动当前段；前段只补仍有效的部分所需数据。远离段尾时，当前段请求结束（含失败）后再预取；若先进入段尾区，则并行启动下一段。 |
| 请求中 | 同一来源、账号会话和段号共享一个任务，预取晋升不重发。完成时按**此刻**的角色发布；旧任务只能移除自身。 |
| 已就绪 / 成功空段 | 复用结果，两者都不重试。原始空段与筛选后为空分别记录，后者降低屏蔽等级后可能恢复。 |
| 失败 | 各段独立记录失败时间和次数。当前段沿用 5 秒冷却，显式跳转可立即重试；预取失败首版在段尾冷却到期后最多额外试一次，晋升时不继承预取冷却。失败不标为空段。 |
| 取消 / 过期 | 关闭时取消在途任务，保留仍有效的已就绪段；离窗淘汰，换源或切号清空。取消不计失败。 |

播放中按 `距段尾实际毫秒 = (段尾媒体时间 − 当前媒体时间) / 播放倍速` 判断是否需要并行预取。提前量至少覆盖一次进度采样间隔和分段请求到可提交的耗时预算，按慢网回放的 P95 校准，不固定为媒体秒数。暂停或缓冲时不让墙钟推进段尾判断，显式跳转仍加载目标；恢复、变速时重算。时长已知时，定位最终段用 `durationMs - 1` 限制索引，不能请求片尾外的段。

#### 分段复用：原始数据与筛选结果分开

[在线仓库](../core/danmaku/src/main/java/com/dhs0319/bills/core/danmaku/VodDanmakuRepository.kt)目前在收到响应后读设置并过滤，[离线仓库](../core/download/src/main/java/com/dhs0319/bills/core/download/VideoDownloadRepository.kt)也在读取时过滤。迁移时把屏蔽等级作为明确的筛选输入，不让请求完成时读到的设置决定缓存内容。

- **数据层**：按来源、账号会话和段号复用一份带原始权重的不可变条目；离线用任务及资源版本标识。按需在后台建立时间顺序，同毫秒保留稳定次序。在线只留相邻三段，不同时常驻响应字节、完整协议对象和另一份历史列表。离线单文件例外见第 4.4 节。
- **筛选层**：权重变化只重筛需要的已就绪段，复用条目引用；在途请求返回后按最新等级筛选。渲染适配层再按第 5.3 节处理类型、合并和映射。区分原始数据版本、筛选版本和定位序号，旧筛选结果不能覆盖新结果，单纯跳转不作废同源原始数据。
- **采用条件**：用第 7.4 节对照当前“先过滤再映射”和“保留原始权重再筛选”。若完整条目导致峰值内存明显上升，先比较精简的带权重记录或索引；不能为了免重取而无界保留分段。额外字节缓存不与该方案同时默认开启。

#### 请求和渲染的交接

沿用 [DanmakuSessionState](../core/model/src/main/java/com/dhs0319/bills/core/model/danmaku/DanmakuSessionState.kt)，让 `windowAt(id)` 同时查 `window`、`prefetchWindow` 和新增的 `previousWindow`。适配层观察三者发布，在**提交时**按播放器实际位置确定目标段，不能把保留的旧 `window` 当作当前段。异步结果提交前核对来源、筛选版本、目标窗口和渲染器代次；引擎可变对象只由其所属线程修改。

锁定版 [ByteDanceDanmakuEngine](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/android/purebilibili/danmaku/engine/ByteDanceDanmakuEngine.kt) 的 `rollWindowForward` 按新增段号追加，按新首段起点裁剪前缀，**返回 `true` 不保证旧尾段或中间段已删除**。由适配层先判断窗口差异，不复制引擎内部的逐条裁剪。`segmentIndices` 只列已就绪段，含成功空段；不能提前占位。按 `showAtTime` 归段时核对恰在分界毫秒的条目只归属一段。

| 已提交 → 目标 | 操作与验收 |
| --- | --- |
| 段及内容未变，仅预取晋升 | 不重新映射或提交。若同时发生显式跳转，仍独立处理定位事件。 |
| `[1,2] → [1,2,3]`、`[1,2,3] → [2,3,4]` | 同源、升序连续、有重叠、重叠内容不变且只删前缀或追加尾段，才允许 `rollWindowForward`；返回 `false` 再替换。 |
| `[1,2,3] → [1,2]`、删除中段、无交集或同段内容变化 | 直接 `replaceWindow`，不得残留已删段。重新加入第 3 段时每条只出现一次。首次装载也走替换。 |
| `[6,7] → [5,6,7]`，前段迟到 | 不当作正常前进。按第 4.2 节恢复仍有效项，已在屏的条目不重新发射。先验证替换并定位；若会清轨闪空，在引擎内补入缺失项。 |

#### 边界示例与取舍

- **从 05:59.900 播到 06:00.100**　已预取的第 2 段直接晋升，保留第 1 段仍在屏的项目，缺少第 3 段才新增请求。第 3 段失败或迟到不应让第 2 段闪空。
- **冷跳到 30:02**　先显示第 6 段。若第 5 段的尾部仍可能在屏，复用或补取第 5 段，再按需预取第 7 段。假设一条弹幕从 29:59 开始、持续 8 秒，恢复时应已走过 3 秒。若到达时已过期则跳过。
- **冷跳到 33:00**　在常规弹幕最长展示时间小于 3 分钟的前提下，加载第 6、7 段即可。若随后回拖，先查已就绪数据和进行中的请求，再决定是否下载。

前段有效期按引擎支持的最长在屏时长、播放倍速和弹幕速度换算为媒体时间，避免新增一套时钟。无法确定上界时优先保证完整性。接近段尾的预取时机用慢网和高倍速回放确定，已知时长时不得请求末段之后的数据。上述网络预取只适用于在线点播。直播见第 4.3 节；离线窗口从本地数据取得，见第 4.4 节。

### 4.2 统一播放时间和在屏位置

#### 时间快照与线程边界

Media3 是点播媒体时间的唯一来源。复用 Bills 的播放事件和进度采样，通过 `setPlaybackPositionProvider` 交给引擎。区分媒体时间（何时出现）和引擎 `RenderClock` 推进的动画（走到哪里），不用两套定时任务互相校准。

1. **播放器应用线程**读取实际位置。起播、暂停、缓冲、恢复、变速、跳转、换源和既有进度校准时，整体发布不可变快照：源代次、定位序号、媒体位置、单调时间锚点、实际 `isPlaying` 和倍速。变速先在旧速率下确定切换点，再以新速率锚定。
2. **两种后端**每帧读取同一份一致快照。播放时用单调时间差推算媒体位置，暂停或缓冲时冻结。若上游已做推算，提供器只交付锚点，由一处应用倍速。独立线程不得直接访问 `Player.currentPosition`，也不逐帧切回主线程、分配新快照或写 Compose 状态。
3. **控制事件**与窗口提交在引擎所属线程按序执行。`synchronizeTo` 仅作向前校时；普通暂停不能因轻微采样滞后倒退，真实回拖必须生效。换源和释放先作废旧回调。旧 `DanmakuPlayerTimeProvider` 的等待补偿和 1000 ms 阈值不是新引擎默认值。

#### 在屏恢复是接入播放器前的必验能力

**锁定版本的静态审查结果**：`seekTo` 会清轨；[DataManager](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/bytedance/danmaku/render/engine/data/DataManager.kt) 的普通弹幕游标定位到首条 `showAtTime >= t` 的条目；[DanmakuController](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/bytedance/danmaku/render/engine/control/DanmakuController.kt) 暂停绘制分支不按播放路径查询新条目。仅追加早于当前位置的数据或请求一次重绘，不能保证恢复在屏位置。`replaceWindow` 复用相同列表与段号时可能只移动游标，换数据时则可能清轨，不能代替明确的定位操作。

**实现约束**：阶段 2 先用原生接口跑下表。缺口在引擎内最小修复，复用游标、测量和排轨，不在 Bills 再维护活动轨道。定位到 `t` 时按最长有效时长二分回查，仅处理满足 `开始时间 ≤ t < 结束时间` 的候选，按已过行程恢复滚动位置或固定弹幕剩余时长。恢复与正常游标对恰好在 `t` 的条目只消费一次，不能因去重漏掉同毫秒不同 ID。迟到数据按**提交时**的媒体时间仅补缺项；暂停时合并为一次静态排版和绘制，不临时启动连续播放。正常播放不逐帧回查。

| 固定样本 | 两种后端均须满足 |
| --- | --- |
| 1× 下第 10 秒出现、持续 8 秒，跳到第 14 秒 | 缓存命中、延迟到达和暂停到达均在行程中点；到第 18 秒已过期。与连续播放到同一时刻的无冲突样本对照坐标。 |
| 回到 0、同段回拖、连续跳转、暂停换窗 | 旧定位不覆盖新定位，零时刻不沿用上一位置；暂停补绘后仍暂停，恢复播放不二次发射。 |
| 第 5 段迟到、第 6 段已有在屏项；同毫秒多条消息 | 只补仍有效的跨界项，原项目不闪空、不重新起跑；记录逐条 ID 和首绘次数。 |
| 0.5×、1×、2× 视频倍速与三档弹幕速度交叉 | 分开核对发射时机、走完一屏的时间和变速连续性。暂停开关保持原位置；切换后端或刷新率不重复应用倍速。 |

| 事件 | 执行动作 |
| --- | --- |
| 默认关闭、无源、全空窗 | 避免无效初始化。判断空窗时考虑前段残留和下一段。已有引擎通过原生可见性、暂停与空白休眠机制停止无效绘制，由引擎负责下一次唤醒。 |
| 正常播放、缓冲、暂停 | 按实际 `isPlaying` 驱动，不重复发送相同状态。缓冲或暂停期间冻结，恢复后应连续前进。明确的向后跳转不受暂停防回退逻辑限制。 |
| 主动前后跳、换源 | 新 `seekEventId` 精确定位，允许小幅回退。清旧画面，数据迟到后按最新时间恢复。换源先递增代次、取消任务、`stop()` 并清窗，不能只 `clear()`。 |
| 隐藏、后台、再显示 | 立即隐藏并停绘，保留有效数据。媒体继续走时重新对齐，已过期的项目不补播。暂停重开或调整尺寸只按需补画静态帧。 |
| 宿主解绑、页面销毁 | 临时解绑只停止调度，最终销毁取消转换、延时唤醒和监听，置空时间提供器，在主线程移除 View 并一次性调用 `releaseRenderer()`。它内部会 `close()`，无需复制旧 DFM 的释放线程。 |

### 4.3 直播单独处理

**保留 Bills 的收消息和过滤逻辑，借鉴 BiliPai 的批量上屏：聊天记录可以保留，积压的屏幕弹幕不追播。** 直播消费实时消息，不走第 4.1 节的点播分段。

[现有入口](../feature/live/src/main/java/com/dhs0319/bills/feature/live/player/LivePlayerPane.kt)把 `lastHandledMessageId` 放在以 `overlayState` 为键的 `LaunchedEffect` 内，重建渲染器会归零。[消息仓库](../core/live/src/main/java/com/dhs0319/bills/core/live/LiveRoomMessageRepository.kt)在一次 `observeRoomSession` 收集内跨重连复用计数器，但重新收集会从零编号。[LiveViewModel](../feature/live/src/main/java/com/dhs0319/bills/feature/live/LiveViewModel.kt) 停止订阅后可能重建同房间消息流，不能只用房间号区分。

- **游标归属。** 由 `LiveViewModel` 随现有消息会话持有消费位置，以房间、消息会话代次和 `localId` 确认新增范围。渲染器只接收批次，不拥有游标。切换后端、异常回退、旋转和同一收集内断线重连保留游标；切房或新消息会话重置。仅直播时钟重置时清轨和待提交批次，不回退消息游标。不新增常驻收集来阻止原订阅释放。
- **隐藏与重挂。** 过滤镜像和空文本。关闭或隐藏期间只推进游标，不映射、不提交；没有消费者时，恢复先以隐藏期间最后一条为界跳过积压，再接收新增批次。首次订阅不能误丢首条新消息。用“已消费 100 → 换后端 → 新增 101”和“同房间新会话从 1 开始”分别验证不重播、不漏播。
- **区分接收和渲染损失。** 聊天 `StateFlow` 是快照，列表最多 200 条。压测覆盖两次消费间超过 200 条的突发，用回放输入的有效消息 ID 对照仓库接收、消费、入轨和首绘，不以 `localId` 差值推算丢失。若快照截断确为瓶颈，再评估从同一连接直接分发有界增量批次，不扩大聊天历史或再开连接。
- **上屏时机。** 参考 [BiliPai 的直播批量追加](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/ui/overlay/LiveDanmakuOverlay.kt#L348-L378)，把本次到达的有效消息一次交给引擎 `append`。用接收时的直播时钟设置 `showAtTime`，不用可能为 0 的 `progressMs`。不为凑批延迟首条，也不沿用 DFM 固定的 1200 ms 提前量；仅在复现首条漏显后，用实测确定是否需要补偿。
- **突发与积压。** 优先复用引擎现有的缓冲和容量限制，不另设常驻队列。若压测发现待上屏消息持续堆积，只在积压处设上限，满时先淘汰最旧的待上屏消息，不改聊天记录，也不截断仍在屏的弹幕。已过展示期的数据用 `trimBefore` 清理，不逐帧扫描历史。

### 4.4 离线弹幕：先按需加载，再评估磁盘分段

**下载接口和本地布局分开选。** Bills 用一次 `DmSegCache` 请求保存 `danmaku.pb`。现有[仓库](../core/download/src/main/java/com/dhs0319/bills/core/download/VideoDownloadRepository.kt)读取整个文件，解码并按权重过滤；[离线会话](../feature/download/src/main/java/com/dhs0319/bills/feature/download/player/OfflineDanmakuSession.kt)再按六分钟分组、段内排序，保存在 `cachedWindows`。因此，拖动时只提交目标窗口，不代表首次加载只读了目标段。BiliPai 则[分段落盘](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/download/DownloadDanmakuAssetService.kt#L80-L132)，播放时[读当前段、补相邻段并淘汰窗口外的数据](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/danmaku/DanmakuManager.kt#L2216-L2277)。远距离回拖时，被淘汰的段需要重新读盘。

- **首版：绑定任务不等于读文件。** [DownloadPlayerViewModel](../feature/download/src/main/java/com/dhs0319/bills/feature/download/player/DownloadPlayerViewModel.kt) 当前首次收集屏蔽等级及后续变化都会 `bind(forceReload = true)`。改为绑定任务一次，独立传递开关、屏蔽等级和位置。关闭时只记录最新输入；首次开启才读盘，加载过程中多次拖动或改等级仍只读取一次，按完成时的位置和等级发布。换任务取消旧加载并隔离迟到结果。
- **同任务复用。** 旧单文件仍整份解码，保留一份带原始权重的条目和分段索引；筛选和引擎映射限于最新窗口。调高再调低等级应恢复原 ID，不重读文件。其他窗口下次用时再筛选。仅任务资源被替换、显式重试失败读取或原始数据已释放时重新加载；缺文件、损坏和成功空段分开记录。
- **候选优化：大缓存按段读盘。** 保留 `DmSegCache`，在新下载落盘时按弹幕时间生成可独立读取的六分钟分段，保留真实段号和权重。当前段先读，段首有跨界弹幕时才补前段，下一段按需预读；只缓存近期窗口。缺段或坏段不影响其他段和视频播放，不联网补弹幕。旧缓存无需转换或重新下载，小缓存也不强制拆分。仅当第 7.2 节的离线对照证明确有收益，再决定哪些新任务启用分段，不预设时长或大小阈值。

## 5. 数据、外观和设置对齐

### 5.1 两项独立的用户偏好

在“设置 → 弹幕设置”用以下两个单选下拉框替换旧的“弹幕绘制方式”。用户可以组合选择，例如“普通 View + 流畅优先”或“独立 SurfaceView + 省电”。

| 设置 | 选项 | 行为 |
| --- | --- | --- |
| 弹幕渲染方式 | 自动选择（默认） | 按第 2.3 节的兼容条件和实测结果选择。 |
| 弹幕渲染方式 | 普通 View（兼容优先） | 在应用窗口内绘制，适合遇到黑块、闪烁或背景透出的用户。普通 View 仍可硬件加速。 |
| 弹幕渲染方式 | 独立 SurfaceView（性能优先） | 在支持的场景使用独立绘制线程，减少与界面操作争抢主线程。实际收益以设备测试为准。 |
| 弹幕刷新率 | 自动（默认） | 结合弹幕密度、持续掉帧、视频帧率、倍速和设备负载调节，避免短时波动引起频繁切档。 |
| 弹幕刷新率 | 省电 | 将弹幕主动绘制频率限制在 60 FPS 以内，允许按负载进一步降低。 |
| 弹幕刷新率 | 流畅优先 | 播放且有弹幕时优先使用系统允许的最高刷新率，仍遵守系统省电和温控限制。 |

设置页通过 `SettingsViewModel` 写入 `AppSettings`，由 `PlayerSettingsState` 将偏好传给三个播放器入口，再由 `DanmakuLayer` 应用。建议新增 `danmaku_render_backend` 和 `danmaku_refresh_mode` 两个独立键，存储稳定枚举值。缺失、未知值或旧版升级均按各自默认值读取。实际后端、临时降频和异常回退只属于当前会话，不写回用户偏好。

旧设置选择的是 DFM 弹幕层的 Canvas 获取方式。保留 `danmaku_canvas_mode` 和 `danmaku_canvas_mode_experiment` 存量键供回滚，不将旧的硬件或软件值映射到任一新后端。保留其他弹幕偏好。

### 5.2 刷新率如何生效

- 两种后端复用同一帧率策略，通过 `setTargetFrameRateHz` 和 `RenderFrameCadence` 控制弹幕绘制节奏。刷新率变更只更新调度，不重建视图、重排弹幕、改变滚动时长或修改视频帧率。
- [Android 帧率请求](https://developer.android.com/media/optimize/performance/frame-rate)用于向系统表达偏好。独立 Surface 在 API 30+ 使用 `Surface.setFrameRate`，普通 View 在 API 35+ 可使用 `View.setRequestedFrameRate`。其他版本按可用刷新节奏调度。省电上限由引擎自身执行，不能只依赖系统切换屏幕刷新率。
- 暂停、隐藏、空闲或解绑时撤销请求并停止连续绘制，只保留必要的单帧重绘和定时唤醒。恢复播放时按当前显示器能力重新计算。调试时分开记录目标帧率、实际绘制频率和屏幕刷新率。

**自动档的首版规则**：先限定系统允许的范围，再按引擎能稳定调度的节奏选档。视频帧率只是参考，不能把 30 fps 视频的滚动弹幕强制锁到 30 FPS。用现有帧回调累计有效绘制帧的耗时和错过截止时间的次数，按窗口汇总；主动跳帧、静止帧和空白休眠不算掉帧，不新增采样线程。

| 输入 | 决策 |
| --- | --- |
| 短时密度突增、单次长帧 | 保持当前档位。密度只作参考，不单独触发降频。 |
| 连续多个观察窗超出帧预算 | 一次降一档，开始最短保持期；系统限频或温控上限收紧则立即遵守。 |
| 持续稳定且下一档仍有帧预算余量 | 保持期结束后才试升一档。升档要求比降档更长的连续稳定时间，升降使用不同阈值。 |
| 休眠、恢复或显示器变化 | 清除过期负载统计，重新核对可用档位。目标未变不重复请求；不因调频重建后端。 |

观察窗、升降阈值和保持期集中在 `DanmakuRefreshPolicy`，用第 7 节同一组稀疏、突发、持续过载和恢复序列校准。固定输入与单调时间应产生相同的档位序列；若自适应相对固定档无稳定收益，保留简单的兼容档位选择。

### 5.3 原有数据与外观

| Bills 输入 | 新引擎约定和回归点 |
| --- | --- |
| `id / idStr / progressMs / content` | 映射稳定 ID、`showAtTime` 和文字。缺失 ID 时用源、段和段内序号区分，避免同毫秒互相覆盖。保留 `weight / pool / attr / likeCount`。 |
| `mode`、三种显示开关 | 1–3 右向左，4 底部，5 顶部，6 使用 `ReverseScrollLayer`。`showScrollRl` 不屏蔽反向。旧逻辑将其他模式兜底成滚动，建议跳过 7/8/9 等结构化内容以免显示原始载荷。这是可见变化，合并前检查样本并确认。 |
| `color / opacity` | 缺少 alpha 的 RGB 补为不透明。全局透明度只应用一次，核对文字与描边。对照 50% 和 100% 下的 GPU 合成开销。 |
| `fontSize / textScale / fontWeight` | 首版基准像素为 `clamp(fontSize,18,36) × max(density−0.6,1) × clamp(textScale,0.5,2) × 0.6`。沿用 300–700 字重、2 px 描边和 4 dp 行距。字号或字重变化才失效测量与文字缓存。 |
| `areaPercent / showTop / showBottom` | 25/50/75/100% 对应旧滚动上限 3/6/9/12 行，再按实际高度和行高裁剪。覆盖 `lineCount <= 4` 时上游固定轨为 0 的情况。若启用的固定弹幕漏显，优先通过配置适配，仍不满足时再修改轨道配置逻辑。 |
| `speed / densityLevel` | 以旧版 `2 / speed` 的实测行程校准 0.5–2 倍滚动速度。低密度上限 20，默认自适应并防重叠，高密度允许更密集且有内存上限。单独统计缓冲淘汰和碰撞丢弃。 |
| `weightFilterLevel / mergeDuplicates` | 屏蔽保留在在线和离线数据层。确认引擎是否已有等效合并。未覆盖时仅在适配层按同类型、同文本及有限时间窗合并一次，跨段保留短期索引。先以旧版样本确定范围，设置关闭时保留不同 ID 的重复内容。上游模型的计数字段不会自动合并。 |
| `enabled` | 弹幕开关按第 4 节执行，不改变后端和刷新率偏好。 |

### 5.4 设置变化只更新受影响的部分

比较归一化后的有效值。一次配置变更多项时合并执行，每个阶段至多执行一次；设置未变时不重投。关闭期间记录最新配置，重新可见时一次应用。除明确切换实际后端外，下表均复用原渲染器和播放器。

| 变化 | 最小更新范围 | 不应触发 |
| --- | --- | --- |
| 透明度 / 刷新率 | 分别更新绘制参数 / 帧调度 | 重筛、重排、清轨 |
| 弹幕开关 | 隐藏停绘或按当前时间恢复，数据请求按第 4 节处理 | 无条件销毁引擎或清空已就绪数据 |
| 滚动速度 / 播放倍速 | 分别更新运动参数 / 媒体时间锚点，保持当前位置，重算唤醒时刻 | 从头发射或重复应用倍速 |
| 区域、尺寸 / 密度档 | 更新可用轨道和位置 / 更新准入与碰撞规则 | 重读文件、重新下载、清空无关字形 |
| 字号、字重、显示密度 | 失效相关文字测量和绘制缓存，重新排版；暂停时补一帧 | 重新解码或重建后端 |
| 屏蔽等级、显示类型、重复合并 | 重算受影响窗口及跨段合并边界，内容变化按第 4.1 节提交 | 重取仍有原始数据的段、重扫整部视频 |
| 渲染方式 | 先算实际后端，变化时按第 2.3 节交接 | 重建 Media3、重置直播游标或修改另一项偏好 |

## 6. 性能优化顺序

1. **先消除无效工作。** 只在窗口、配置、尺寸或播放状态变化时提交差量。使用引擎现有 `Choreographer` 和空白休眠机制，检查 `pauseInvalidateWhenBlank` 和 `RenderFrameCadence`。验证空闲时引擎能停止连续绘制，并在变速、跳转、追加或暂停后正确更新唤醒时间。宿主不额外启动定时器。仅在有绘制需求时按第 5.2 节请求刷新率。
2. **再缩短繁忙帧。** 分别标记窗口准备、主线程提交、`query`、`typesetting`、`draw`。通过追踪确认整窗重复转换、排序或锁内复制的成本，再针对瓶颈优化。若排版仍占主导，优先复用现有后台任务处理可独立测量的纯数据。禁止后台与主线程并发修改同一轨道、`Paint` 或 View。
3. **核对缓存与混合。** 优先复用 [TextDrawItem](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/bytedance/danmaku/render/engine/render/draw/text/TextDrawItem.kt)、`DrawCachePool` 和 `LayerBuffer`。检查超长文字、频繁字重切换、旋转和长直播后的缓存高水位。绘制对象按容量复用，避免逐帧建列表或位图。若 View 透明度导致整层离屏，比较绘制时应用 alpha 的成本与重叠处色差。
4. **分别检查两条绘制路径。** 普通 View 重点看主线程排轨和控制栏交互，独立 SurfaceView 重点看线程等待、透明缓冲区合成、内存和切换时序。依据第 7 节结果制定自动选择规则。

### 6.1 内存预算与回收顺序

先在低内存机和高刷机记录关闭弹幕、稳定播放、峰值负载、退出后的差值，再确定容量。阶段 6 必须给出各池上限、测量依据和超限行为，不能把 BiliPai 的原始字节缓存上限当作解码对象或 GPU 预算。

| 资源与持有者 | 限制和释放时机 |
| --- | --- |
| 在线 / 离线会话 | 在线相邻三段，离线旧文件只留一份解码数据；渲染转换只覆盖需要的窗口。换源、切号或换任务释放旧数据与异步任务。统计转换期间新旧窗口同时存在的峰值。 |
| 引擎文字缓存 | 复用上游池，按条目数和可估算字节双限淘汰闲置项。超大单项可直接绘制而不长期缓存。字形、描边或尺寸失效时仅清相关项。 |
| 轨道、待排版和直播缓冲 | 约束数量和等待时长；先去过期项，再按第 4.3 节处置积压。记录拒绝、淘汰和仍在屏的数量，不能以截断在屏项换取低内存。 |
| `RenderNode`、Surface 与线程 | 按渲染器代次持有。切换、异常回退和销毁后核对旧回调、图层、缓冲区和线程是否退出；分别观察 Java、Native、可用图形内存指标及进程 PSS。 |

收到系统内存压力信号时，先释放闲置绘制缓存和过期批次，再缩减可重建的预取映射，保留当前在屏项、时间锚点和有效游标。对照回收前后的下一次首绘延迟与重建次数；若资源持续增长或反复回收重建，先定位持有者，不靠定期全量清缓存处理。

## 7. 对照试验与合入标准

### 7.1 对照两种后端并确定自动选择规则

| 组别 | 视频 / 弹幕 | 用途 |
| --- | --- | --- |
| A | 重构开始时 Bills 的视频输出和弹幕实现，保持原样 | 记录实际使用的渲染后端，以及基线设备上是否出现 #18 的遮挡现象。 |
| B | 同一视频输出 / BiliPai 普通 View | 首版必测。覆盖所有支持的系统版本，作为兼容路径和 C 组的对照。 |
| C | 同一视频输出 / BiliPai 独立 SurfaceView | 首版必测。在支持的设备上与 B 比较，禁止补画黑边。 |

A 使用独立基线构建，B、C 在同一新版本中手动指定后端并确认实际生效，同一时刻只挂载一个引擎。使用相同优化级别、同机同刷新率、同一本地视频、相同设置和可复现的脱敏弹幕序列。预热后每组每场景至少 3 轮，每轮 120 秒，轮换顺序并记录温度。每组另测关闭弹幕场景以分离视频自身开销。

- 覆盖 30/60 fps 视频、60/120 Hz 屏幕、稀疏与密集弹幕、同秒突发、长文字、半透明、全屏控制栏交互。保存输入条数、过滤数、合并数、入轨数、实际首绘数、淘汰原因和在屏峰值。
- 用 Perfetto 对齐主线程、RenderThread、SurfaceFlinger 和弹幕阶段。API 31+ 看 FrameTimeline，旧系统结合系统追踪、帧统计与录屏。分别记录界面长帧率、P95/P99 帧耗时和 Media3 视频掉帧。60 Hz 每帧约 16.7 ms，120 Hz 约 8.3 ms，是整个界面的预算。
- 记录 CPU 时间、GPU 合成、分配速率、GC、PSS 和后台唤醒。连续播放直播 30 分钟，反复进出页面后检查旧宿主、监听、缓存和队列是否回落。功耗用同条件长测，缺少功耗数据时不作节电结论。

**先验正确性，再看相对性能。** 阶段 0 为固定无冲突样本独立列出预期 ID、出现区间、位置和次数，不拿任何原版的输出充当标准答案。每次定位后的有效集合必须正确，漏发、重复、过期项或旧源残留均不通过，即使基线也有同样问题。合并关闭时按消息 ID 统计，开启时另核对合并组及计数。跨后端按同一媒体时间核对坐标，不按帧序号对齐。

**统计口径**：一次连续播放区间内，同一条目首次实际绘制只计一次，重绘和后端重建不重复计数。将有效首绘和最终屏幕合成分开验证。点播从目标条目应显示且播放器已到达目标时刻起计延迟；直播从本地接收开始计时。用同一单调时基，未首绘项单列并计入显示率分母，不能只报已显示样本的 P95。没有应显示的条目时不计跨段空白。测试计数和逐帧追踪仅用于测试构建，不在正式版逐条输出内容或时间日志。

**建议的防回归下限，不代表性能提升。** 同一高密度输入、筛选与合并规则下，B、C 各自实际首绘量至少为 A 的 95%，任何减少都需解释去向。同设备逐场景取多轮中位数，P95 帧耗时相对 A 增幅不超过 5%，界面长帧率和视频掉帧率各自增加不超过 0.5 个百分点。记录 P99 尖峰，波动接近门槛时增加轮次。两种后端均须通过适用的功能、资源和生命周期测试。**只有等量有效展示对照才用于宣称提速**；不得放宽过滤、减少绘制或降低刷新率后直接比较耗时。自动档与固定档另测，按第 2.3 节记录实际选择及理由。

### 7.2 功能和兼容性必须通过

| 验收项 | 检查方式 |
| --- | --- |
| #18 与背景 | 优先 OPPO A52 / Android 11，另覆盖 API 24/25、29 和 36 高刷设备。横竖视频各测自动旋转、锁定方向、开关弹幕、暂停和播放。全屏往返至少 30 次，逐帧查旧尺寸黑块、闪黑、裁切、背景透出和手势失效。未拿到原机时注明验证范围。 |
| 合成结果 | 播放带角标、彩边的测试片，宿主下方使用醒目对照色。比较关闭弹幕与开启空弹幕的最终屏幕，录屏或设备截图检查合成结果。单独对视频 Surface 做 PixelCopy 无法覆盖普通 View 弹幕，另用 View 绘制断言检查文字位置。B 组只有视频 Surface，C 组另有一个透明弹幕 Surface。切换后无已退出后端的残留图层或绘制线程。 |
| 设置与升级 | 在线、离线、直播各覆盖 3 种渲染方式 × 3 种刷新率。新装、旧版软件/硬件值、未知值均验证双自动默认值。单独改一项并重启，另一项及其他设置保持不变。同步检查设置搜索结果。 |
| 后端选择与回退 | 单测 API 29/30 分界、兼容规则、自动模式及手动选择的优先级。在支持的设备上播放和暂停时双向切换。模拟可捕获的绘制失败，检查只回退一次、偏好不变、视频不中断、弹幕不重复发射。低版本验证独立选项的限制说明。 |
| 刷新率 | 覆盖 60/90/120 Hz、密度突变、持续掉帧和温控。省电档检查稳定播放期间主动绘制不超过 60 FPS。流畅优先档核对系统允许的目标值。切换档位不重建后端，降频不改变相同媒体时刻的坐标，空闲后撤销帧率请求。 |
| 时间与数据 | 保留 `DanmakuWindowStateTest`、`DanmakuPlayerTimeProviderTest`、`OfflineDanmakuSessionTest` 的行为断言，按第 4.1、4.2 节覆盖窗口增删、同段换内容、回零、迟到和暂停恢复。测试提供器断言所有 Media3 位置读取发生在播放器应用线程。 |
| 请求与筛选 | `VodDanmakuSessionTest` 保留请求复用、预取晋升、取消隔离和片尾断言；把原先起播即并发的预期拆成远离段尾、进入段尾和请求挂起三种。用虚拟时间测分段独立冷却、变速跨阈值、预取失败晋升、关闭跨段、空段不重取，以及请求中改等级和切号。 |
| 设置更新成本 | 对第 5.4 节逐项统计读取、请求、筛选、映射、排轨、引擎创建和释放次数。重复设置与无关阶段增量为 0。回放短暂突发、持续过载和恢复，检查升降档顺序、保持期和空闲撤销。 |
| 静态帧与空闲 | 改造 `DanmakuRenderingTest`，把旧 Canvas 锁次数替换为引擎帧回调和有效绘制计数。受控 80 ms 时差暂停回退不超过 0.5 px。暂停、隐藏、空窗稳定后观察 1 秒，无持续弹幕调度。暂停全屏重排后继续播放无第二次跳位。 |
| 直播突发与恢复 | 在同一设备按相同到达时间回放同一批消息，对照原 Bills、锁定版本的 BiliPai 和迁移版。统一筛选规则并关闭重复合并，同时记录接收到实际首绘的 P95 延迟、实际显示比例（首绘条数 / 开启弹幕期间通过过滤的消息数）和视频掉帧率。记录待上屏峰值与淘汰原因，不以少画冒充提速。另测隐藏后重开、重新挂载、切房和断线重连，确认不补刷历史、不显示旧房消息。 |
| 离线读取与筛选 | 用已有 `danmaku.pb` 断网播放：关闭弹幕进入并拖动，弹幕文件读取次数为 0；首次开启对齐最新位置，重复绑定不再读取。反复调高、调低屏蔽等级，核对弹幕 ID、位置和读取次数，确保被屏蔽的条目能恢复且没有整片重读。分段样本另测段首跨界、成功空段、缺段和坏段，确认后续段号不变，不联网补段。 |
| 离线性能对照 | 同机断网，用同一份弹幕内容、相同筛选规则比较单文件和候选分段布局。分别测短片冷开、长片中途续播、远距离往返拖动，区分首次读取与缓存命中。记录从开启或定位到目标弹幕首绘的延迟、峰值内存、实际读盘字节和视频掉帧率。先核对目标窗口实际显示的 ID 和数量；不能靠少显示弹幕换取更低延迟。 |
| 业务和资源 | 小窗往返、后台音频、仅音频、返回详情、连续切 P 和退出，检查声音、播放意图、首帧、字幕层级与释放。 |

### 7.3 单独验证 Bills 额外优化

A/B/C 对照用于评估引擎和后端。判断某一项 Bills 优化是否有效时，固定同一新引擎、同一后端和同一输入，仅改变这一项。可用两次构建或测试注入，不增加正式版开关。共享优化在两种后端上都检查回归。

- **记录缺口。** 标明上游版本、已核对的接口、缺少的行为、责任层和最小复现场景。已有独立业务测试可以直接复用。
- **验证收益。** 例如预取晋升前后同段只请求一次，跨段时仍在屏的弹幕继续移动。若优化针对性能，按第 7.1 节重复测量对应指标，并核对展示量、延迟、资源释放和两端行为。波动范围内的差异不作为性能收益。
- **决定去留。** 收益明确且不冲突时保留。已被上游覆盖、引入重复调度或引起回归时移除重复部分，保留对应测试。每个引擎补丁单独记录验证结果和移除条件，上游升级时先禁用该补丁复测。

### 7.4 与两个原版做同场景对照

第 7.1 节的 A/B/C 用于选择渲染后端，不能单独证明整体方案优于 BiliPai。另设三组：原 Bills、锁定版本的 BiliPai 和迁移版。每次试验先指定要改善的主指标和不能退化的指标，避免事后只挑有利数字。

1. **策略回放**：固定媒体时间、弹幕内容、过滤规则、带宽、并发限制、延迟及失败顺序，分别回放冷启动、已缓存、请求进行中三种状态。请求和交接行为可用确定性测试比较，不能据此推断整机帧率。
2. **单项对照**：按第 7.3 节一次只换一个因素，例如立即并发与当前段优先、先过滤与带权重窗口复用、逐条与批量追加、固定与自动刷新率。策略间存在相互影响时，再复测最终组合。
3. **整机对照**：同机运行三个构建，按第 7.1 节统一画质、解码方式、可见区域、显示量和刷新节奏，另测各自默认设置的实际体验。原版无法匹配的条件逐项注明，不把不同播放器、画质或默认密度的差异归因于弹幕引擎。

| 场景 | 关键检查 | 希望取得的改进 |
| --- | --- | --- |
| 远离段尾起播、段中冷跳 | 首条应显示的弹幕出现延迟、请求段号、传输字节 | 与 BiliPai 相比省去无用前段，首条弹幕不更晚。 |
| 段首冷跳、暂停时前段迟到 | 记录仍有效的弹幕 ID、相对位置、重发数和过期数 | 补齐 Bills 可能遗漏的跨界弹幕，当前段显示不等待前段。 |
| 慢网跨段、倍速跨段、预取失败 | 同段请求数、跨界空白时长、整窗重置次数 | 复用进行中的请求，预取失败可恢复，顺序播放不因邻段迟到重启时间轴。 |
| 多次往返跳转、快速开关、切换屏蔽等级 | 请求数、缓存命中、峰值内存、返回数据的来源和过滤结果 | 对比减少下载与新增缓存的代价。跨账号、换源和过滤变化不得误用旧结果。 |
| 长片离线续播、反复调节屏蔽等级 | 目标首绘 P95、读盘字节、解码次数、峰值 PSS | 关闭时零读取，同任务改等级不重读。决定新下载是否值得分段。 |
| 直播突发、重挂和同房间重订阅 | 有效显示率、接收到首绘 P95、提交次数、积压峰值 | 批量提交减少调用，不延迟首条，不补历史，不漏掉新会话首条。 |
| 密集弹幕下操作控制栏、全屏往返 | 等量首绘下的长帧率、P95/P99、视频掉帧、图形内存 | 找出独立 Surface 确实减轻主线程负担且合成代价可接受的设备。 |

**如何决策**：先通过第 7.2 节。若组合在预定主指标上稳定优于两个基线且其他关键指标无明显退化，记录适用场景并采用。若只有一方占优，在该层采用它的策略；收益相当选维护成本低的一条路径。若仅减少请求，结论只写请求量；缺设备、条件不可比或波动过大时标为未验证，不扩大自动启用范围。

**每个场景留一条可复查记录**：三个构建的提交号、设备与系统、实际后端与刷新率、输入样本与操作序列、各轮原始结果和中位数、有效首绘量与遗漏原因、主指标相对两个基线的差值、是否保留及理由。保留对应追踪或录屏；样本和日志不含账号、真实聊天内容或凭据。

## 8. 实施顺序与回滚

| 阶段 | 可独立审查的交付 | 进入下一阶段的条件 |
| --- | --- | --- |
| 0 基线 | 固定开工时 Bills 的提交号、BiliPai 参考提交、脱敏回放输入、预期结果、设备和压测脚本 | 两个原版的行为可复现；记录基线数字、录屏及已知缺口。 |
| 1 引擎移植 | 上游源码与许可单独提交，构建适配和 Bills 补丁分开；注册模块，生产入口不切换 | 编译、单测及 Lint 通过，确认 API 24/25 可加载兼容路径。 |
| 2 独立能力验证 | 用测试宿主、受控时钟和固定窗口先跑原生实现，再逐项验证必要补丁。先测普通 View，再测支持设备的独立 SurfaceView | 第 4.1、4.2 节窗口增删、跳转恢复、暂停补绘、回零、同毫秒、空闲与繁忙退出全部通过。未过不接业务页面。 |
| 3 在线普通 View | 接通 Bills 播放事件、分段调度、权重筛选、位置快照和普通 View | 当前段和预取复用、迟到隔离、全屏、小窗、音频及 #18 回归通过，低版本可播放和退出。 |
| 4 独立 SurfaceView 与设置 | 接入独立后端、双自动偏好、帧调度、切换及异常回退 | 实际后端可确认；第 5.4 节更新范围通过，切换不重取、不重播、无残留图层。 |
| 5 离线和直播 | 接入延迟读取、窗口重筛、消息会话游标和批量追加 | 三端设置组合、暂停、重挂、换源、退出和长播通过；对照读取次数和有效显示率。 |
| 6 性能决策 | 完成第 7 节三类对照，确定缓存上限、预取提前量、刷新率参数及自动后端规则 | 每项优化有保留或删除依据；记录不支持和未测组合。未达防回归下限先修复，不靠调低密度通过。 |
| 7 清理发布 | 删除 DFM 和旧 Canvas 模式入口，更新 `README.md`、[渲染文档](danmaku-rendering.md)、[播放器文档](player-performance.md)和[历史实验说明](danmaku-canvas-experiment.md) | 检索无生产引用，检查依赖树、许可证、混淆构建和升级安装；以清理后的构建复测关键场景。 |

**回滚方式**　按阶段保留可构建的提交。若核心回归未解决，停止切换，按逆序仅回退本次迁移的提交，以阶段 0 记录的 Bills 基线核对行为，保留无关改动、原缓存和偏好数据。发布包保留一套新引擎和两个可选后端。确认没有旧衍生代码后再处理 `META-INF/DFM-Canvas-*`，保留仍适用的声明。

### 后续实施时的验证命令

第一组用于阶段 0，迁移期间保留这些行为测试。第二组先注册新模块；阶段 2 在 `:infra:player` 的测试宿主验证两种后端，设备任务需要兼容设备或模拟器。功能接入后再跑对应模块和应用构建。命令只覆盖部分验收，不能代替第 7 节的整机对照。

```powershell
.\gradlew.bat :infra:player:testDebugUnitTest :core:playback:testDebugUnitTest :feature:download:testDebugUnitTest
git diff --check
```

```powershell
.\gradlew.bat :infra:danmaku-engine:compileDebugKotlin :infra:danmaku-engine:testDebugUnitTest :infra:danmaku-engine:lintDebug
.\gradlew.bat :infra:player:compileDebugKotlin :infra:player:compileDebugAndroidTestKotlin
.\gradlew.bat :feature:video:testDebugUnitTest :feature:live:testDebugUnitTest :feature:settings:testDebugUnitTest :app:assembleDebug
.\gradlew.bat :app:dependencies --configuration debugRuntimeClasspath
rg -n 'master\.flame|[Dd]anmakuFlameMaster|CanvasDanmakuView|DanmakuCanvasMode' app core feature infra gradle settings.gradle.kts
.\gradlew.bat :infra:player:connectedDebugAndroidTest
```

清理完成时，上述检索应无旧引擎的生产引用。历史文档和必须保留的许可文字单独核对。

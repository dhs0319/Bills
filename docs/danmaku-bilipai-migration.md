# Bills 弹幕重构与 BiliPai 迁移方案

2026-12-24 · 设计提案 · 适用于在线点播、离线播放和直播

**首版移植 BiliPai 的 `danmaku-engine`，完整替换 DanmakuFlameMaster（DFM）。视频保留 Media3 的 `SurfaceView`，弹幕同时交付普通 View 和独立 SurfaceView 两种后端，每个播放会话只运行其中一种。** 在“设置 → 弹幕设置”提供“弹幕渲染方式”和“弹幕刷新率”两项独立偏好，均默认自动。在线、离线和直播共用选择策略。

**按场景分别选择 Bills、BiliPai 或两者结合的实现。** 先保证弹幕完整、时序正确和播放稳定，再比较等待时间、网络、内存与绘制开销。收益相近时保留更简单、改动更小的一条路径。第 4.1 节给出分段方案，第 7.4 节说明如何与两个原版比较。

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
| 直播 | `LiveRoomMessageRepository` → `LiveRoomSessionState` → `LivePlayerPane.LiveDanmakuEffect` → `appendDanmaku` → `appendLive` | 房间和 `localId` 游标、去镜像、过滤空文本。直播使用追加模式，不能套用点播跳转或分段预取。 |

三端共用 `rememberDanmakuOverlayState` 和 `DanmakuLayer` → `DanmakuOverlayState` → `DanmakuRenderSession`，目前最终进入 `CanvasDanmakuView` 与 DFM。保留这个页面边界，内部替换如下。

| 文件或目录 | 计划改动 |
| --- | --- |
| `VodDanmakuSession.kt`、`DanmakuSessionState.kt`、`OfflineDanmakuSession.kt` | 按第 4.1 节区分前段、当前段和预取段。在线会话统一管理请求，离线只引用本地分段。`StreamPlaybackSessionImpl.kt` 复用已有进度、跳转和配置事件。 |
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

#### 请求和渲染的交接

沿用 [DanmakuSessionState](../core/model/src/main/java/com/dhs0319/bills/core/model/danmaku/DanmakuSessionState.kt)。`window` 可能还是旧段，适配层同时观察 `window`、`prefetchWindow` 和拟新增的可选前段 `previousWindow` 的发布，在**提交时**用播放器实际位置调用 `windowAt(id)`。区分尚未返回、已返回空段和加载失败，不用旧段冒充新段。

1. 复用已有不可变分段，渲染仅关注前一段、当前段和下一段。以源、过滤条件、段号和实际内容识别变化。优先用已有会话标识和不可变对象引用，不另建一份历史分段缓存。
2. 必要的数据转换放到后台。复用已有顺序和筛选结果，避免在仓库、适配层和引擎重复排序或去重。异步提交前核对当前源、目标窗口及过滤条件。跳转序号用于拒绝旧定位操作，同源仍有效的分段可复用。引擎持有的可变对象不跨线程修改。
3. [ByteDanceDanmakuEngine](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/android/purebilibili/danmaku/engine/ByteDanceDanmakuEngine.kt) 的 `rollWindowForward` 按段号追加新增项并裁剪过期数据。连续前进优先调用它，返回 `false` 时用 `replaceWindow`。首次装载、窗口不连续或同段内容变化时直接替换。目标数据就绪时避免先清空再替换。只有实测整窗转换构成瓶颈时再优化映射，避免在外层复制引擎内部的追加与淘汰逻辑。
4. 提交给引擎的 `segmentIndices` 只包含已就绪的段，成功返回空数据也算就绪。若把尚未到达的下一段先标为已加载，后来提交相同段号时增量接口会跳过它。前段迟到时按实际进度核对有效期，仅补仍在屏的项目，避免整窗重启或把过期项目从头发射。

#### 边界示例与取舍

- **从 05:59.900 播到 06:00.100**　已预取的第 2 段直接晋升，保留第 1 段仍在屏的项目，缺少第 3 段才新增请求。第 3 段失败或迟到不应让第 2 段闪空。
- **冷跳到 30:02**　先显示第 6 段。若第 5 段的尾部仍可能在屏，复用或补取第 5 段，再按需预取第 7 段。假设一条弹幕从 29:59 开始、持续 8 秒，恢复时应已走过 3 秒。若到达时已过期则跳过。
- **冷跳到 33:00**　在常规弹幕最长展示时间小于 3 分钟的前提下，加载第 6、7 段即可。若随后回拖，先查已就绪数据和进行中的请求，再决定是否下载。

前段有效期按引擎支持的最长在屏时长、播放倍速和弹幕速度换算为媒体时间，避免新增一套时钟。无法确定上界时优先保证完整性。接近段尾的预取时机用慢网和高倍速回放确定，已知时长时不得请求末段之后的数据。上述网络预取只适用于在线点播。直播见第 4.3 节；离线窗口从本地数据取得，见第 4.4 节。

### 4.2 统一播放时间和在屏位置

[DataManager](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/bytedance/danmaku/render/engine/data/DataManager.kt) 按播放时间取弹幕，控制器另用 `RenderClock` 推进动画。先通过 `setPlaybackPositionProvider` 接入播放器的媒体时间，沿用播放器事件和引擎已有的时间推算。只在播放器应用线程读实际进度，不增加轮询或平行时钟。

**先验证跳转、暂停和变速。** `synchronizeTo` 适合向前校时，主动回退使用明确的定位事件。`seekTo` 会清轨，需检查目标时间仍有效的弹幕能否恢复。

- 先用已缓存的目标段测试，再模拟目标段延迟到达。对照暂停和播放两种状态，判断是否出现漏显、重复发射或回退。
- 例如一条右向左弹幕在1× 倍速下的第 10 秒出现、持续 8 秒，跳到第 14 秒时应处于行程中点。暂停时数据迟到也应显示在中点。暂停时开关弹幕，尺寸和数据未变时应保持原位置。跳转到相同时刻的多条弹幕既不能漏也不能发两次。
- 对照 0.5×、1×、2× 视频倍速与三档弹幕速度，检查发射时机、走完一屏的时间和变速前后的位置连续性。视频倍速与用户滚动速度分别传入，不能重复应用倍速。

**仅在复现缺陷后考虑补偿。** 若跳转后漏显，先排查分段到达通知、定位顺序以及上游现有接口。只有确认引擎缺少恢复能力时，才在引擎内按最长有效时长回查目标时刻以前的项目，复用现有游标和排轨规则。若暂停回退，先核对播放器采样和暂停事件顺序。旧 `DanmakuPlayerTimeProvider` 的等待补偿与 1000 ms 阈值仅供排查，不作为新引擎的默认参数。

| 事件 | 执行动作 |
| --- | --- |
| 默认关闭、无源、全空窗 | 避免无效初始化。判断空窗时考虑前段残留和下一段。已有引擎通过原生可见性、暂停与空白休眠机制停止无效绘制，由引擎负责下一次唤醒。 |
| 正常播放、缓冲、暂停 | 按实际 `isPlaying` 驱动，不重复发送相同状态。缓冲或暂停期间冻结，恢复后应连续前进。明确的向后跳转不受暂停防回退逻辑限制。 |
| 主动前后跳、换源 | 新 `seekEventId` 精确定位，允许小幅回退。清旧画面，数据迟到后按最新时间恢复。换源先递增代次、取消任务、`stop()` 并清窗，不能只 `clear()`。 |
| 隐藏、后台、再显示 | 立即隐藏并停绘，保留有效数据。媒体继续走时重新对齐，已过期的项目不补播。暂停重开或调整尺寸只按需补画静态帧。 |
| 宿主解绑、页面销毁 | 临时解绑只停止调度，最终销毁取消转换、延时唤醒和监听，置空时间提供器，在主线程移除 View 并一次性调用 `releaseRenderer()`。它内部会 `close()`，无需复制旧 DFM 的释放线程。 |

### 4.3 直播单独处理

**保留 Bills 的收消息和过滤逻辑，借鉴 BiliPai 的批量上屏：聊天记录可以保留，积压的屏幕弹幕不追播。** 直播消费实时消息，不走第 4.1 节的点播分段。

- **接收与切房。** 沿用 Bills 的房间和 `localId` 游标，只处理新增消息，过滤镜像消息和空文本。关闭或隐藏时只推进游标；重新挂载弹幕层不从聊天记录补发。换房或直播时钟重置时清除待上屏数据、轨道和旧任务。
- **上屏时机。** 参考 [BiliPai 的直播批量追加](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/ui/overlay/LiveDanmakuOverlay.kt#L348-L378)，把本次到达的有效消息一次交给引擎 `append`。用接收时的直播时钟设置 `showAtTime`，不用可能为 0 的 `progressMs`。不为凑批延迟首条，也不沿用 DFM 固定的 1200 ms 提前量；仅在复现首条漏显后，用实测确定是否需要补偿。
- **突发与积压。** 优先复用引擎现有的缓冲和容量限制，不另设常驻队列。若压测发现待上屏消息持续堆积，只在积压处设上限，满时先淘汰最旧的待上屏消息，不改聊天记录，也不截断仍在屏的弹幕。已过展示期的数据用 `trimBefore` 清理，不逐帧扫描历史。

### 4.4 离线弹幕：先按需加载，再评估磁盘分段

**下载接口和本地布局分开选。** Bills 用一次 `DmSegCache` 请求保存 `danmaku.pb`。现有[仓库](../core/download/src/main/java/com/dhs0319/bills/core/download/VideoDownloadRepository.kt)读取整个文件，解码并按权重过滤；[离线会话](../feature/download/src/main/java/com/dhs0319/bills/feature/download/player/OfflineDanmakuSession.kt)再按六分钟分组、段内排序，保存在 `cachedWindows`。因此，拖动时只提交目标窗口，不代表首次加载只读了目标段。BiliPai 则[分段落盘](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/download/DownloadDanmakuAssetService.kt#L80-L132)，播放时[读当前段、补相邻段并淘汰窗口外的数据](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/app/src/main/java/com/android/purebilibili/feature/video/danmaku/DanmakuManager.kt#L2216-L2277)。远距离回拖时，被淘汰的段需要重新读盘。

- **首版：兼容单文件，消除无效读取。** 弹幕关闭时不读弹幕文件，只记录播放位置和筛选设置。需要显示时才解码；旧单文件仍须整份读取，但只对最新位置所需的窗口筛选并生成引擎对象。会话复用保留原始权重的条目，调高或调低屏蔽等级都只重筛当前所需窗口，不重读文件；其他窗口下次使用时按新等级筛选。重复绑定同一任务不重复加载，换任务取消旧加载并丢弃迟到结果。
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

旧设置选择的是DFM 弹幕层的 Canvas 获取方式。保留 `danmaku_canvas_mode` 和 `danmaku_canvas_mode_experiment` 存量键供回滚，不将旧的硬件或软件值映射到任一新后端。保留其他弹幕偏好。

### 5.2 刷新率如何生效

- 两种后端复用同一帧率策略，通过 `setTargetFrameRateHz` 和 `RenderFrameCadence` 控制弹幕绘制节奏。刷新率变更只更新调度，不重建视图、重排弹幕、改变滚动时长或修改视频帧率。
- [Android 帧率请求](https://developer.android.com/media/optimize/performance/frame-rate)用于向系统表达偏好。独立 Surface 在 API 30+ 使用 `Surface.setFrameRate`，普通 View 在 API 35+ 可使用 `View.setRequestedFrameRate`。其他版本按可用刷新节奏调度。省电上限由引擎自身执行，不能只依赖系统切换屏幕刷新率。
- 暂停、隐藏、空闲或解绑时撤销请求并停止连续绘制，只保留必要的单帧重绘和定时唤醒。恢复播放时按当前显示器能力重新计算。调试时分开记录目标帧率、实际绘制频率和屏幕刷新率。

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

## 6. 性能优化顺序

1. **先消除无效工作。** 只在窗口、配置、尺寸或播放状态变化时提交差量。使用引擎现有 `Choreographer` 和空白休眠机制，检查 `pauseInvalidateWhenBlank` 和 `RenderFrameCadence`。验证空闲时引擎能停止连续绘制，并在变速、跳转、追加或暂停后正确更新唤醒时间。宿主不额外启动定时器。仅在有绘制需求时按第 5.2 节请求刷新率。
2. **再缩短繁忙帧。** 分别标记窗口准备、主线程提交、`query`、`typesetting`、`draw`。通过追踪确认整窗重复转换、排序或锁内复制的成本，再针对瓶颈优化。若排版仍占主导，优先复用现有后台任务处理可独立测量的纯数据。禁止后台与主线程并发修改同一轨道、`Paint` 或 View。
3. **核对缓存与混合。** 优先复用 [TextDrawItem](https://github.com/jay3-yy/BiliPai/blob/0dd692ce4a27e2a09b5a7a83a4f700f581a47fdc/danmaku-engine/src/main/java/com/bytedance/danmaku/render/engine/render/draw/text/TextDrawItem.kt)、`DrawCachePool` 和 `LayerBuffer`。检查超长文字、频繁字重切换、旋转和长直播后的缓存高水位。绘制对象按容量复用，避免逐帧建列表或位图。若 View 透明度导致整层离屏，比较绘制时应用 alpha 的成本与重叠处色差。
4. **分别检查两条绘制路径。** 普通 View 重点看主线程排轨和控制栏交互，独立 SurfaceView 重点看线程等待、透明缓冲区合成、内存和切换时序。依据第 7 节结果制定自动选择规则。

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

**建议的初始门槛，均为待验证目标。** 固定无冲突样本逐条核对，无漏发和重复。高密度在相同筛选与合并口径下，B、C 各自的实际首绘量至少为 A 的 95%。同设备各场景取多轮中位数，P95 帧耗时相对 A 增幅不超过 5%，界面长帧率和视频掉帧率各自增加不超过 0.5 个百分点。记录 P99 尖峰，波动接近门槛时增加轮次。任一关键场景未达标先定位，不能靠降密度过关。两种后端均须通过适用的功能、资源和生命周期测试。按第 2.3 节选择自动模式的实际后端，记录支持范围、设备、场景和测量依据。

### 7.2 功能和兼容性必须通过

| 验收项 | 检查方式 |
| --- | --- |
| #18 与背景 | 优先 OPPO A52 / Android 11，另覆盖 API 24/25、29 和 36 高刷设备。横竖视频各测自动旋转、锁定方向、开关弹幕、暂停和播放。全屏往返至少 30 次，逐帧查旧尺寸黑块、闪黑、裁切、背景透出和手势失效。未拿到原机时注明验证范围。 |
| 合成结果 | 播放带角标、彩边的测试片，宿主下方使用醒目对照色。比较关闭弹幕与开启空弹幕的最终屏幕，录屏或设备截图检查合成结果。单独对视频 Surface 做 PixelCopy 无法覆盖普通 View 弹幕，另用 View 绘制断言检查文字位置。B 组只有视频 Surface，C 组另有一个透明弹幕 Surface。切换后无已退出后端的残留图层或绘制线程。 |
| 设置与升级 | 在线、离线、直播各覆盖 3 种渲染方式 × 3 种刷新率。新装、旧版软件/硬件值、未知值均验证双自动默认值。单独改一项并重启，另一项及其他设置保持不变。同步检查设置搜索结果。 |
| 后端选择与回退 | 单测 API 29/30 分界、兼容规则、自动模式及手动选择的优先级。在支持的设备上播放和暂停时双向切换。模拟可捕获的绘制失败，检查只回退一次、偏好不变、视频不中断、弹幕不重复发射。低版本验证独立选项的限制说明。 |
| 刷新率 | 覆盖 60/90/120 Hz、密度突变、持续掉帧和温控。省电档检查稳定播放期间主动绘制不超过 60 FPS。流畅优先档核对系统允许的目标值。切换档位不重建后端，降频不改变相同媒体时刻的坐标，空闲后撤销帧率请求。 |
| 时间与数据 | 保留 `DanmakuWindowStateTest`、`DanmakuPlayerTimeProviderTest`、`VodDanmakuSessionTest`、`OfflineDanmakuSessionTest` 的行为断言，移除旧适配类时同步改写对应测试。新增同段换内容、段首跨界、快速连续跳转、旧源迟到、暂停时数据迟到、关闭跨段、变速和同毫秒批量弹幕。 |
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

第 7.1 节的 A/B/C 用于选择渲染后端，不能单独证明整体方案优于 BiliPai。分段调度另设三组，分别回放原 Bills、锁定版本的 BiliPai 和组合方案。固定媒体时间、弹幕内容、过滤规则、网络延迟及失败顺序。把冷启动、已缓存、请求进行中分开测。策略回放能比较请求行为，整机流畅度仍需同设备运行两个应用。

| 场景 | 关键检查 | 希望取得的改进 |
| --- | --- | --- |
| 远离段尾起播、段中冷跳 | 首条应显示的弹幕出现延迟、请求段号、传输字节 | 与 BiliPai 相比省去无用前段，首条弹幕不更晚。 |
| 段首冷跳、暂停时前段迟到 | 记录仍有效的弹幕 ID、相对位置、重发数和过期数 | 补齐 Bills 可能遗漏的跨界弹幕，当前段显示不等待前段。 |
| 慢网跨段、倍速跨段、预取失败 | 同段请求数、跨界空白时长、整窗重置次数 | 复用进行中的请求，预取失败可恢复，顺序播放不因邻段迟到重启时间轴。 |
| 多次往返跳转、快速开关、切换屏蔽等级 | 请求数、缓存命中、峰值内存、返回数据的来源和过滤结果 | 对比减少下载与新增缓存的代价。跨账号、换源和过滤变化不得误用旧结果。 |

**采用条件**　先通过第 7.2 节，再按场景选择。若组合在某项指标上稳定优于两个基线且其他关键指标无明显退化，记录适用条件和收益。若 BiliPai 或 Bills 原策略在该场景更好，直接采用对应策略。若测试只能证明请求减少，结论就限定在请求量，不据此宣称整机性能更好。

## 8. 实施顺序与回滚

| 阶段 | 可独立审查的交付 | 进入下一阶段的条件 |
| --- | --- | --- |
| 0 基线 | 记录重构开始时 Bills 的实际提交号，作为 A 组和回滚基线；固定 BiliPai 参考提交及共用的回放输入，补充合成画面样本、时间轴和压测脚本 | 能复现既有行为，有可比较的数字和录屏。 |
| 1 引擎验证 | 单独提交上游源码与许可，再提交构建适配。先接 B 再接 C，先测原生行为，逐项核对第 1.1 节的优化和历史问题 | API 24 可运行 B，支持的设备可分别运行 B、C，无新增遮挡。 |
| 2 设置和在线点播 | 接通两项设置、后端选择与切换、刷新率调度、原生窗口接口和播放时间同步 | 双自动默认值、手动切换、异常回退和第 4 节边界用例通过。 |
| 3 离线和直播 | 复用同一适配层及选择策略，补离线缓存和直播队列测试 | 三端均通过设置组合、开关、暂停、重建和退出测试，长播资源有界。 |
| 4 性能决策 | 完成后端对照、单项优化验证及第 7.4 节的分段对照，记录样本、数据及保留或移除依据 | 通过第 7 节，确定自动模式规则，明确不支持或未测的组合。 |
| 5 清理发布 | 删除 DFM 和旧 Canvas 模式入口，保留两种新后端和两项新偏好，更新 `README.md`、[渲染文档](danmaku-rendering.md)与[历史实验说明](danmaku-canvas-experiment.md)的适用范围 | 检索无生产引用，检查依赖树、许可证、混淆构建和升级安装。 |

**回滚方式**　按阶段保留可构建的提交。若核心回归未解决，停止切换，按逆序仅回退本次迁移的提交，以阶段 0 记录的 Bills 基线核对行为，保留无关改动、原缓存和偏好数据。发布包保留一套新引擎和两个可选后端。确认没有旧衍生代码后再处理 `META-INF/DFM-Canvas-*`，保留仍适用的声明。

### 后续实施时的验证命令

当前基线可执行第一组。第二组需先注册新模块，最后的设备任务需要兼容设备或模拟器。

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

# Bills 首页推荐与列表页性能优化指南

更新于 2027-01-02。第 7 节记录首屏预取、图片连接、设置切换和弱网恢复，第 8 节记录推荐长列表和反馈数据复用，第 9 节记录首页分页、冷启动和封面淡入的真机对照。

建议先回答三个问题：首屏是否发了两次相同请求？第一张可点击的卡片何时出现？卡片出现后还要等多久才看到封面？这三个问题分别对应请求调度、数据与界面、图片加载，修复方式不同。

## 1. 从视频详情页复用什么

| 详情页已做 | 首页怎么用 | 不要照搬的部分 |
| --- | --- | --- |
| [普通视频优先 Web，特殊内容保留 App](../core/video/src/main/java/com/dhs0319/bills/core/video/VideoDetailRepository.kt) | 在同一页面模型下比较接口的速度、有效内容和功能覆盖 | 不因详情页使用 Web 就替换推荐流；不要同时请求两套完整列表竞速 |
| [基础数据先展示，其他信息独立加载](../core/video/src/main/java/com/dhs0319/bills/core/video/WebVideoDetails.kt) | 首批有效卡片可点击，不等下一页、全部封面或搜索推荐词 | 不为每张卡片补调一次详情、UP 主或统计接口 |
| 详情相关推荐按账号和视频缓存 30 秒，最多 4 份；UP 主公开统计缓存 60 秒，最多 16 份 | 优先复用已有列表、滚动位置和进行中的首屏请求 | 详情相关推荐和首页个性化推荐不是同一份数据。不要用固定 TTL 吞掉主动刷新、兴趣提交或账号变化 |
| [局部读取状态，按文字行高预留统计区](../feature/video/src/main/java/com/dhs0319/bills/feature/video/detail/VideoDetailPage.kt) | 封面比例固定；一张卡片操作只影响对应卡片；骨架与真卡按相同字号、列宽检查 | 推荐网格为对齐预留两行标题，推荐理由覆盖在封面上。其他列表按各自布局决定标题高度 |
| [预览只走内存，导航只留恢复参数](../app/src/main/java/com/dhs0319/bills/navigation/VideoNavigation.kt) | 保留 `VideoTarget.src` 已有标题、昵称、头像和封面提示；接口数据到达后以接口为准 | 不把图片、整张卡片或整页 JSON 塞进导航；没有提示时允许走骨架屏 |

## 2. 首页推荐现在怎么加载

**首页推荐统一使用 `GET app.bilibili.com/x/v2/feed/index`。** 手机号和扫码登录成功后都通过 [AuthRepository](../core/auth/src/main/java/com/dhs0319/bills/core/auth/AuthRepository.kt) 保存当前账号。推荐请求读取当前账号凭证，游客保持匿名。已移除 HD 推荐开关和单独绑定流程，无需再次扫码。

[推荐请求配置](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/BiliRestProfile.kt)随当前会话选择。新扫码和短信登录都使用 HD 配置。原普通 Android 短信账号、游客和缺少平台记录的旧账号保留 FEED 配置。兴趣提交在同一路径附加兴趣参数。同一账号重新登录也会重置分页和预取结果。

```text
应用启动 → 读取 DNS 设置、启动 DNS → prefetchInitialFeed ─┐
推荐页激活 → HomeViewModel.activate → HomePager.start ──┴→ fetchFeed
    → 等待符合条件的预取结果，或直接请求
    → 响应读取、JSON 解析 → 卡片映射和过滤 → 去重、合并、逐页发布
    → 真实网格首帧 → 首屏封面逐张显示
```

| 环节 | 已确认的行为及源码 |
| --- | --- |
| 启动 | [AppInitializer](../app/src/main/java/com/dhs0319/bills/AppInitializer.kt) 初始化 DNS 后发起推荐预取，并异步启动三个图片域名的 HEAD 请求。播放器改为首次播放时准备，自动更新检查安排在首次绘制之后。[ImageHttpClient](../app/src/main/java/com/dhs0319/bills/ImageHttpClient.kt) 与 [Coil](../app/src/main/java/com/dhs0319/bills/BiliApplication.kt) 共用专用图片连接池。预热单次超时 3 秒，不跟随重定向，不自动重试连接失败，不触发全局断网提示。 |
| 预取 | [FeedRepository](../core/feed/src/main/java/com/dhs0319/bills/core/feed/FeedRepository.kt) 通过 [InitialFeedPrefetch](../core/feed/src/main/java/com/dhs0319/bills/core/feed/InitialFeedPrefetch.kt) 协调启动和普通首刷。页面先到时跳过预取。会话和设置匹配且距启动预取不足 30 秒才可领取一次。到期主动释放未领取结果并取消进行中的请求。页面领取后接管取消，普通失败回退到直接请求。 |
| 数据处理 | [BiliRestClient](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/BiliRestClient.kt) 在 IO 线程读取响应并构造 `JSONObject`，仓库在 `Dispatchers.Default` 组装参数、签名和映射卡片。每张卡片的跳转链接最多解析一次。仅在第 0 页且尚未选择或提交兴趣时解析兴趣弹窗，滚动追加时忽略服务端重复下发的兴趣表。原始列表为空时停止翻页。卡片自身的 `idx` 保留给交互标识。 |
| 页面状态 | [HomeViewModel](../feature/home/src/main/java/com/dhs0319/bills/feature/home/HomeViewModel.kt) 独立加载搜索推荐词。[请求参数](../core/feed/src/main/java/com/dhs0319/bills/core/feed/FeedParams.kt) 使用 `flush=8`。首次进入、下拉刷新和兴趣提交从 `idx=0, pull=true` 开始，追加按页递增，使用 `pull=false`。兴趣提交会丢弃初始预取。 |
| 分页 | 五个标签共用 [HomePager](../feature/home/src/main/java/com/dhs0319/bills/feature/home/paging/HomePager.kt) 的默认值 `batchSize=1`，拿到有效新增卡片就展示并停止本轮请求。按新页去重。推荐页复用已发布的整页数据，追加或前插只重建页索引。回收最早加入的页时一并移除对应去重键。最后一页和加载结束一起发布。整页被过滤或去重时，每轮最多尝试 3 页。同一账号刷新时把新卡片插到旧列表前，保留原列表的翻页位置。历史保留范围见第 8 节。切换账号或有效推荐条件变化时重置旧列表。 |
| 展示 | [HomeVideoPage](../feature/home/src/main/java/com/dhs0319/bills/feature/home/video/HomeVideoPage.kt) 使用 `identityKey`、`contentType` 和 16:10 封面。[HomeMediaGrid](../feature/home/src/main/java/com/dhs0319/bills/feature/home/paging/HomeMediaGrid.kt) 仅在空列表加载时计算骨架数量，已标记不感兴趣的卡片跳过封面加载。新布局测量后，各页末卡已可见或无法向下滚动就自动补页。滚动后剩余约一行时预取。首页封面遵循应用的动画开关。 |

**如何读请求记录**　Debug 日志按 `FeedRepository` 过滤。`page` 从 0 开始，`raw` 为原始条数，`filtered` 为去广告后的条数（尚未去重），`elapsedMs` 包含参数构建、网络和解析，不含设置读取、预取等待和 UI 绘制。首次启动出现 `page=1` 时，检查首屏填充与过滤情况。没有主动刷新却连续出现 `page=0` 时，检查重试和重复首刷。

## 3. 先建立基线

按一次用户操作分组，用本地递增编号关联预取、页面加载和后续补页。用单调时钟记录各阶段，预取可能早于页面激活，**不要把预取总时长算成用户等待时间**。只记录耗时、计数、配置类别和结果，不写完整 URL、请求头、账号标识、追踪参数或响应正文。

| 记录点 | 采集方式 | 能定位的问题 |
| --- | --- | --- |
| 起点 | 冷启动记录启动及推荐页激活两个时刻；刷新从手势触发计；返回从详情退出计 | 启动准备慢，还是页面激活后慢 |
| 首次调用 | 记录预取开始、激活时已完成/等待中/未命中/失效/失败，以及设置读取和请求发出时刻 | 请求晚发、预取错过、重复请求 |
| HTTP | 分开记录排队、DNS、连接、首字节、响应读完和字节数；标记连接复用 | 网络建立、服务等待或下载慢。不能把 `getSigned` 整体耗时当服务器耗时 |
| 数据 | 分开记录 JSON 构造、`parseResponse`、去重合并、首次非空 `publish`；记录原始数、过滤数、去重后新增数 | 大包解析、有效卡片不足、长列表复制 |
| 首帧 | 首张真实可点击卡片绘制、首张封面显示、首屏可见封面加载完成分别计时；失败单列 | 区分接口慢、Compose 慢和图片慢。不要以 `isRefreshing=false` 代替首帧 |
| 持续使用 | 连续翻页、下拉刷新、详情返回，记录慢帧占比、内存峰值、回收后堆大小、请求数和滚动位置 | 分别在 100、1,000、5,000 张卡片时检查列表、去重键和反馈选项的持有量，区分前插和追加 |

同一设备、构建类型、网络、账号状态、推荐设置和列数下交替跑 A/B。冷启动、热返回、手动刷新、翻页分别统计；区分图片缓存冷热与进程冷热。先做少量排查，正式比较建议每组每场景至少 30 次，记录样本数和失败数；P95 波动大时增加样本，不能只挑最快一次。

| 版本 / 场景 | 样本 / 失败 | 首卡 P50 / P95（ms） | 首图 P50 / P95（ms） | 首批请求数 / KiB | 有效卡片数 | 慢帧占比 |
| --- | --- | --- | --- | --- | --- | --- |
| A 当前实现 | 待测 | | | | | |
| B 单项改动 | 待测 | | | | | |

## 4. 推荐页排查顺序

第 7 节已有自动化覆盖的场景可直接回归。以下步骤用于定位真实环境中的性能问题，每次对照只改一个主要变量。

1. **核对首刷时序。** 分别验证页面先到、预取先到、预取已完成三种顺序。预取失败后直接请求的成本单独统计。
2. **核对预取失效与取消。** 覆盖账号、游客、个性化、课程和青少年模式切换，检查 [FeedRequestSettings](../core/settings/src/main/java/com/dhs0319/bills/core/settings/AppSettings.kt) 是否匹配。推荐请求已启用 `cancelWithCaller`，检查刷新替换请求、提交兴趣和销毁页面时能否及时停止。
3. **按有效卡片数调整补页。** 首卡快但流量高时，分开统计 `HomePager` 补批和 [AdaptiveMediaGrid](../core/designsystem/src/main/java/com/dhs0319/bills/core/designsystem/component/AdaptiveMediaGrid.kt) 接近尾部预取。先在推荐页单独试验阈值，不全局修改共享分页默认值。检查平板首屏填充、快速滑到底和空页有界重试。
4. **首卡慢时定位本地开销。** 分别测量设置读取、参数构建、卡片映射、主线程列表合并。长列表分别测量尾部追加和刷新时头部插入的耗时与分配，检查分页更新是否引起搜索框、兴趣弹窗或已有卡片的无关重组。
5. **首图慢或布局跳动时查 UI。** 对照实际卡宽、请求尺寸、内存及磁盘缓存命中和解码耗时。检查大字体、横竖屏、长标签、直播标识、反馈卡和分界卡。前插成功后的第一次网格测量就应显示新首项，包括首行仅部分可见的情况。无新增、失败和详情返回都应保留位置。

## 5. 什么时候值得换接口

当前参照 PiliPlus 提交 `72422c2` 的 [App 推荐请求](https://github.com/bggRGjQaUbCoE/PiliPlus/blob/72422c2/lib/http/video.dart)、[推荐控制器](https://github.com/bggRGjQaUbCoE/PiliPlus/blob/72422c2/lib/pages/rcmd/controller.dart) 和 [末卡触发翻页的逻辑](https://github.com/bggRGjQaUbCoE/PiliPlus/blob/72422c2/lib/pages/rcmd/view.dart)。Bills 将推荐的 `mobi_app` 从 `android_i` 改为 `android_hd`。2026-12-20 在 Android 36 模拟器上使用独立 Debug 包，以游客身份、1880 × 3008 像素、450 dpi 三列布局连续启动应用进程 3 次，首屏均只请求了第 0 页，原始与过滤后各 20 张。App 端没有指定 `ps`，账号、服务端分发及过滤都可能影响有效条数。

- 每次操作只走一条候选路径。不同接口分别从自己的首屏游标开始，不能混用游标或直接拼接两份推荐结果。
- 比较首卡和首图 P50/P95、每屏有效卡片数、每张有效卡片传输量、失败率及慢帧。若返回更少导致额外补页，计入总成本。
- 核对登录与游客、个性化关闭、青少年和课程模式、兴趣选择、不感兴趣及撤回、视频/直播/动态跳转、来源追踪和刷新边界。缺少必要功能的候选不能直接替换现有实现。
- 只有收益可重复且功能无回归才保留改动。无收益时撤掉实验分支和临时埋点，避免长期维护两套实现。

## 6. 首页其他标签跟进清单

### FM 分页与验证（2026-12-27）

[ListenHomePage](../feature/home/src/main/java/com/dhs0319/bills/feature/home/listen/ListenHomePage.kt) → [ListenHomeViewModel](../feature/home/src/main/java/com/dhs0319/bills/feature/home/listen/ListenHomeViewModel.kt) → `HomePager` → [ListenRepository](../core/listen/src/main/java/com/dhs0319/bills/core/listen/ListenRepository.kt) → `Listener/RcmdPlaylist`。

- 首刷请求 20 条，开启 `needTopCards`。追加关闭顶部卡片。优先使用服务端游标，进入游标分页后，游标为空或与本次请求相同就结束。
- HD 会话在没有游标时仍可能返回新的推荐。此时只要本批非空，就允许网格按需再取一批。本地批次号只供分页器区分请求。普通会话和游客收到无游标响应就结束。
- 复用 `identityKey` 增量去重。有新增就交给网格判断，首屏末卡可见或无法下滚时补页，滚动后提前一行预取。一次加载连续 3 批没有新增且仍可继续时暂停，手动重试后再取。切号或同账号重新登录会取消旧请求、清空列表和游标，等 FM 激活后再加载。
- 在 1880 × 3008 三列设备上使用扫码账号验证。改动前四次刷新分别返回 10、8、9、8 条，均无可用游标。改动后一次首屏依次收到 8、7、9 条，滑动继续追加至第 8 批，下拉刷新后收到 9、7 条。以上均为去重前条数。Debug 日志按 `ListenHomeVM` 过滤，`cursor` 表示是否有可用的下一页游标。
- [FM 单元测试](../feature/home/src/test/java/com/dhs0319/bills/feature/home/listen/ListenHomeViewModelTest.kt) 覆盖无游标补页、恢复游标、空页、重复内容、重试和会话重置。手机号登录实机对照、首卡与首图耗时、流量和慢帧仍待测量。

### 热门、直播、专栏

[首页入口](../feature/home/src/main/java/com/dhs0319/bills/feature/home/HomeScreen.kt) 以 `settledPage` 激活页面，点击跨多个标签时不加载途经的中间页。热门、直播和专栏原来按 20 条补批并提前一屏预取，现与推荐和 FM 共用按行预取。各页保留原有游标、过滤和去重逻辑。推荐页的页码和 `android_hd` 参数只适用于推荐接口。真机请求数见第 9 节。

| 页面 | 数据源 | 重点检查 |
| --- | --- | --- |
| [热门](../feature/home/src/main/java/com/dhs0319/bills/feature/home/popular/HomePopularPage.kt) | [PopularRepository](../core/popular/src/main/java/com/dhs0319/bills/core/popular/PopularRepository.kt) · `Popular/Index` | 对照原始末卡游标 `idx/lastParam/ver` 与过滤后视频数，核对平板横向卡片的列数、骨架高度和实际补页次数。 |
| [直播](../feature/home/src/main/java/com/dhs0319/bills/feature/home/live/HomeLivePage.kt) | [LiveRecommendRepository](../core/live/src/main/java/com/dhs0319/bills/core/live/LiveRecommendRepository.kt) · `/xlive/app-interface/v2/index/feed` | 分开测量关注区和房间卡片。检查有无关注区时的首屏填充、按房间号去重、`has_more` 结束条件及切走后的绘制开销。 |
| [专栏](../feature/home/src/main/java/com/dhs0319/bills/feature/home/article/HomeArticlePage.kt) | [ArticleRecommendRepository](../core/article/src/main/java/com/dhs0319/bills/core/article/ArticleRecommendRepository.kt) · `/x/article/recommends/plus` | 核对页码和最近文章 ID 列表 `aids` 的更新范围，检查封面、作者头像加载及长标题对卡片高度和补页时机的影响。 |

逐页验收时复测快速切换标签、返回原滚动位置、短页自动补齐、空页停止和失败重试。将设备、账号状态、改动前后数据及结论记录在对应页面下。

### 首页标签以外的列表参考

| 页面 | 当前接口与入口 | 首先区分 |
| --- | --- | --- |
| 搜索 | [SearchRepository](../core/search/src/main/java/com/dhs0319/bills/core/search/SearchRepository.kt) `DefaultWords`、`Suggest3`、`SearchAll`、`SearchByType` | 默认词、联想与结果页分别计时；检查输入变化后旧结果是否被丢弃 |
| 动态 | [DynamicRepository](../core/dynamic/src/main/java/com/dhs0319/bills/core/dynamic/DynamicRepository.kt) `DynAll`、`DynAllPersonal` | 主列表与未读请求、富文本和图片布局分别测 |

## 7. 推荐页验收记录

### 2026-12-20 已验证

- [x] 第 5 节的游客平板场景中，首屏仅请求第 0 页。优化后连续滑动 7 次，请求依次推进至第 4 页，每页过滤后 20 张。关闭兴趣弹窗后追加时未再弹出，视频详情返回保留滚动位置且未重复首刷。
- [x] [瀑布流回归测试](../core/designsystem/src/androidTest/java/com/dhs0319/bills/core/designsystem/component/AdaptiveMediaGridPagingTest.kt) 模拟三列首批 10 张、仅最长列超出底边，追加到 11 张后仍能继续补到 20 张，全程无需手动滚动。
- [x] [分页测试](../feature/home/src/test/java/com/dhs0319/bills/feature/home/paging/HomePagerTest.kt) 覆盖连续追加 50 页、刷新前插和重置。首批加 50 页共 1,020 张，仅计算 1,020 次去重键，旧快照内容不变。
- [x] [请求参数测试](../core/feed/src/test/java/com/dhs0319/bills/core/feed/FeedParamsTest.kt)、[卡片解析测试](../core/feed/src/test/java/com/dhs0319/bills/core/feed/FeedParserTest.kt) 和 [网格预取测试](../core/designsystem/src/test/java/com/dhs0319/bills/core/designsystem/component/AdaptiveMediaGridTest.kt) 通过。本轮相关模块共通过 131 项 JVM 测试、4 项模拟器测试，Debug 构建通过。

### 2027-01-02 第一批回归

| 场景 | 已验证的行为 |
| --- | --- |
| [图片连接](../app/src/test/java/com/dhs0319/bills/ImageHttpClientTest.kt) | 本机 HTTP/1.1 长连接服务先完成 HEAD，再执行同源 GET。只统计 GET 的 `connectStart`，关闭预热、旧的独立池预热、共用图片池预热依次为 1、1、0 次。另测单个探测失败隔离、探测静默和正式请求保留网络提示。 |
| [预取时序](../core/feed/src/test/java/com/dhs0319/bills/core/feed/InitialFeedPrefetchTest.kt) | 用虚拟时钟验证页面先到、一次领取、到期前后竞争、无人领取时取消、会话和设置失配、主动丢弃、页面取消和失败回退。TTL 从预取发起计时，已领取的慢请求可以跨过第 30 秒。 |
| [设置变化](../feature/home/src/test/java/com/dhs0319/bills/feature/home/HomeViewModelTest.kt) | 个性化、课堂、青少年模式及该模式开启时的年龄变化会重置分页。忽略首次读取、等值写入、兴趣完成标记和未启用时的年龄变化。旧请求迟到时丢弃结果，等推荐页激活后从第 0 页请求。 |
| [弱网恢复](../feature/home/src/test/java/com/dhs0319/bills/feature/home/paging/HomePagerTest.kt) | 推荐页已有内容且前插刷新断网时保留原列表与游标，暂停自动追加。底部重试有后续页时沿原游标继续，末页时重新刷新。下拉仍从第 0 页刷新。业务错误和其他标签沿用原策略。 |
| [网格与面板](../feature/home/src/androidTest/java/com/dhs0319/bills/feature/home/video/FeedActionDialogTest.kt) | 推荐卡、反馈卡、分界卡保持行对齐。刷新结果在网格测量前通过 `requestScrollToItem` 定位，防止旧卡或分界卡闪现。覆盖两种底部重试操作、无新增保位、浮层操作和大字号。 |

本轮 JVM 测试通过 90 项（应用 29、首页 34、推荐数据 19、设计系统 8），Debug 应用构建通过。API 37 模拟器（1080 × 2400，420 dpi）首页界面测试通过 10 项。断网场景使用模拟异常和界面状态。连接测试验证了同源连接复用，未测量实际 CDN 的 TLS 握手、并发时序或首图耗时。

### 仍待验证

- [ ] 手机号和扫码登录已核对代码路径，仍需分别用真实账号验证个性化推荐、首屏请求数、有效条数及切换账号后的内容隔离。
- [ ] 用真实弱网复测刷新、断网和恢复，检查底部重试、原游标、分界线及滚动位置，确认没有重复请求或自动重试循环。
- [ ] 快速切换标签、详情返回、小窗展开和弱网取消不触发意外刷新、回顶或旧数据覆盖。
- [ ] 保留视频点击后的昵称、标题、头像和封面预览；无预览时正常恢复。检查大字体与窄屏下骨架切换。
- [ ] 在真机上按第 3 节交替对比关闭预热和共用图片连接池预热。记录探测请求数与字节数、封面 GET 的连接复用率、图片缓存命中率、首卡和首图 P50/P95。把图片首次显示与淡入结束分开记录。若三次探测没有稳定收益，考虑移除预热。
- [ ] 在真机上运行第 8 节的持续翻页场景，测量回收前后堆大小、GC 次数和慢帧占比，核对不同列数下滚动中的可见位置是否稳定。

在仓库根目录运行相关回归检查（不安装到设备）：

```powershell
.\gradlew.bat :feature:home:testDebugUnitTest :core:feed:testDebugUnitTest :core:designsystem:testDebugUnitTest :app:testDebugUnitTest :feature:home:compileDebugAndroidTestKotlin :app:assembleDebug
```

## 8. 推荐长列表与反馈数据（2027-01-02）

### 保留范围与滚动位置

- [HomeViewModel](../feature/home/src/main/java/com/dhs0319/bills/feature/home/HomeViewModel.kt) 只为推荐页启用 [HomePageWindow](../feature/home/src/main/java/com/dhs0319/bills/feature/home/paging/HomePageWindow.kt)。超过 1,200 张后按加入时间从最早一页开始回收，直到剩余不超过 1,000 张，至少留住完整的最新一页。两个阈值是初始取值，便于批量回收，仍需按真机数据调整。FM、热门、直播、专栏继续沿用原分页存储。
- 刷新页在前，追加页在后，每页内部保留原顺序。旧快照继续引用原来的页，新快照通过累计页长定位卡片。发布成本随保留页数增长，按位置读取需要二分查找。分页器沿用原追加游标，回收不补发请求，也不把旧页写入本地。退出保留范围的卡片无法再上滑找回，若服务端再次下发可重新进入列表。
- [HomeVideoPage](../feature/home/src/main/java/com/dhs0319/bills/feature/home/video/HomeVideoPage.kt) 区分刷新回顶和追加回收。追加时根据回收数量与分界卡的变化校正保留下来的可见项，避免将首项变化误判为刷新。最新刷新页退出时清除分界线。卡片尺寸只在宽度、显示密度或文字样式变化时重新计算。
- [FeedRepository](../core/feed/src/main/java/com/dhs0319/bills/core/feed/FeedRepository.kt) 在每次解析中共享字段完全一致的反馈选项与菜单，解析结束后释放查找表。卡片自己的上报参数独立保存。[FeedCardActions](../feature/home/src/main/java/com/dhs0319/bills/feature/home/FeedCardActions.kt) 按批清理已回收的撤回状态，过期回调不会覆盖再次出现的同键卡片。

### 验收方法

- [列表测试](../feature/home/src/test/java/com/dhs0319/bills/feature/home/paging/HomePageWindowTest.kt) 连续追加 250 页，每页 20 张，累计 5,000 张。已发布列表最多保留 1,200 张，最后保留 1,040 张及对应去重键。该计数只说明列表持有量，未测量实际堆内存。
- [分页测试](../feature/home/src/test/java/com/dhs0319/bills/feature/home/paging/HomePagerTest.kt) 覆盖交替刷新与追加、重复下发、连续前插、重置、原游标和旧快照。[反馈解析](../core/feed/src/test/java/com/dhs0319/bills/core/feed/FeedParserTest.kt) 使用 20 张含相同菜单的样例，验证最终只保留一份菜单，作者、附加参数、提示或反馈类型不同的选项分别保留。[操作测试](../feature/home/src/test/java/com/dhs0319/bills/feature/home/FeedCardActionsTest.kt) 覆盖回收期间的撤回和同键请求。
- 手机和平板持续翻页时，分别在累计 100、1,000、5,000 张及跨过回收阈值时采样。记录当前保留数量、GC 后堆大小、主线程合并耗时与慢帧。检查滚动过程中、切换标签后和详情返回时的可见卡片与偏移，另测快速回滑到即将回收的历史区间。

### 本机 JVM 对照

每组先预热 200 次，再测 500 次，记录 P50 / P95，单位为微秒。每轮在相同长度的列表上发布已去重的 20 张，先测原有 `SnapshotStateList.addAll` 和 `toList()`，再测分页快照。只计数据结构更新，不包含页面请求、去重、整页回收、状态分发、Compose 测量或绘制。5,000 张场景临时放宽上限，用于比较两种结构的增长趋势。

| 原卡片数 | 原追加 | 分页追加 | 原前插 | 分页前插 |
| ---: | ---: | ---: | ---: | ---: |
| 100 | 1.2 / 10.3 | 0.3 / 0.9 | 3.4 / 9.8 | 0.3 / 0.4 |
| 1,000 | 0.6 / 1.0 | 0.4 / 0.9 | 9.9 / 12.3 | 0.9 / 1.9 |
| 5,000 | 0.7 / 1.8 | 1.0 / 2.1 | 40.2 / 42.0 | 1.0 / 1.2 |

本次样本中长列表前插耗时下降，放宽上限到 5,000 张时追加略慢。微秒级结果受 JVM 预热和调度影响，不用于推算真机帧率。用以下命令单独复测，在测试报告的标准输出中查找 `HOME_BENCH`（原始值为纳秒）。

```powershell
$env:BILLS_HOME_BENCHMARK = '1'
try {
    .\gradlew.bat :feature:home:testDebugUnitTest --tests "*HomePageWindowTest" --rerun
} finally {
    Remove-Item Env:BILLS_HOME_BENCHMARK
}
```

本轮通过 98 项 JVM 测试（应用 29、首页 40、推荐数据 21、设计系统 8），Debug 应用构建通过。API 37 手机模拟器通过 11 项[首页界面测试](../feature/home/src/androidTest/java/com/dhs0319/bills/feature/home/video/FeedActionDialogTest.kt)，覆盖保留和移除分界卡、奇数张回收后的纵向偏移、刷新首帧、反馈撤回和弱网重试。

## 9. 第三批优化与真机对照

### 按视口补页

2027-01-02 在 Android 16 真机平板（1880 × 3008，450 dpi，竖屏）使用独立 Debug 包和游客会话，从推荐依次点进热门、直播、专栏。每页停留约 5 秒，不滚动。下表各取一轮，统计分页器已成功接收的页面，数量不含网络层重试。

| 标签 | 原策略 | 按视口补页 | 观察 |
| --- | ---: | ---: | --- |
| 热门，两列 | 5 | 2 | 前两页共 19 张。原策略连取 3 页至 29 张，再因提前一屏预取而连取 2 页。新策略首批 9 张填不满，补到 19 张即停。 |
| 直播，三列 | 3 | 1 | 首批 20 个房间已足够。原策略第二批全部重复，随后再取第三批。 |
| 专栏，三列 | 2 | 1 | 首批过滤后 18 张足够展示，原策略还会取 20 张。 |

这三页仍分别沿用热门游标、直播房间去重与 `has_more`、专栏页码与 `aids`。首屏尚能滚动且末卡未出现时停止补页。用户开始滚动后剩余一行触发预取。空页或全重复页仍受每轮 3 页的限制。

在 API 37 手机模拟器上，从推荐点击 FM 曾触发途经的热门请求。使用 `settledPage` 后，推荐 → FM → 专栏只激活最终停留的页面。切页动画结束后才开始加载新标签，指示器仍随滑动移动。随后主动打开热门、直播均正常取数。

### 启动与图片

- [AppInitializer](../app/src/main/java/com/dhs0319/bills/AppInitializer.kt) 保留 DNS、推荐预取、图片预热和播放服务观察，去掉重复主题读取，试用开关已关闭时跳过写入。[MainActivity](../app/src/main/java/com/dhs0319/bills/MainActivity.kt) 将自动更新检查排到首次绘制后。
- 原版在系统首帧后约 26 ms（P50）开始初始化 ExoPlayer。现在仅浏览首页时不创建播放器。视频与直播仍在 [StreamPlaybackSessionImpl](../core/playback/src/main/java/com/dhs0319/bills/core/playback/StreamPlaybackSessionImpl.kt) 并行准备播放器和取流。直接设置音频源的 [FM 详情](../feature/listen/src/main/java/com/dhs0319/bills/feature/listen/detail/ListenDetailViewModel.kt) 首次播放前补做配置准备。首次创建成本移至播放路径，仍需单测首次起播耗时。
- 五个标签保留按尺寸请求缩略图、共用连接池和缓存。启用动画时沿用 Coil 的 150 ms 淡入，关闭动画时首页封面直接显示。头像、详情和预览不受影响。

### 进程冷启动

同一平板上 A 为第二批结束时的代码，B 为按视口补页、启动调整及统一禁用封面淡入的试验版，C 为最终策略，增加跨标签修复并恢复默认淡入。A、B 使用不同包名交替运行，C 覆盖独立的 B 测试包后单独运行。每组 30 次，均取得 30 份启动、网格绘制和图片加载记录。各包保留磁盘缓存，未控制 CDN 和服务端分发。游客可能收到兴趣弹窗，网格绘制不保证无遮挡。

| 指标，P50 / P95 | A 原版 | B 关闭淡入 | C 最终策略 |
| --- | ---: | ---: | ---: |
| 系统首帧（ms） | 999 / 1,068 | 996 / 1,071 | 989 / 1,054 |
| 第 0 页仓库耗时（ms） | 1,024 / 1,160 | 863 / 1,032 | 839 / 975 |
| 非空推荐网格首次绘制（ms） | 2,127 / 2,269 | 1,965 / 2,138 | 1,953 / 2,078 |
| 仓库完成至网格绘制（ms） | 479 / 526 | 485 / 524 | 483 / 523 |
| Coil 首次加载成功（ms） | 2,151 / 2,314 | 2,010 / 2,254 | 2,027 / 2,166 |
| 首屏进程 PSS（KiB） | 308,876 / 313,120 | 307,442 / 309,924 | 310,379 / 313,641 |
| 启动期间慢帧数（帧） | 6 / 11 | 8 / 14 | 6 / 8 |

复测时以 `adb shell am start -S -W` 的 `TotalTime` 和系统 `Displayed` 日志反推起点。用同一进程的 `FeedRepository`、网格首次非空 `drawContent()` 结束和 Coil 首条成功日志做差。分页接收和绘制使用两处临时计数，采完即移除。启动命令返回约 2.15 秒后采集 `dumpsys meminfo` 和 `dumpsys gfxinfo`。分位数取排序后的第 ⌈样本数 × 分位⌉ 项。Coil 数据只表明图片可用，未测首张封面上屏或淡入完成时间。

C 的网格中位数比 A 早 174 ms，同期仓库耗时中位数短了 185 ms。仓库返回到绘制的耗时、系统首帧及首屏 PSS 接近，无法将首屏差值归因于本地调度。B 虽然绘制帧数更少，启动慢帧数却偏高，因此没有全面关闭淡入。

### 推荐页滚动与内存

每组 6 轮，每轮重置 `gfxinfo` 后从 (970, 2400) 向上滑至 (970, 780)，单次 360 ms，间隔 500 ms，连续 3 次。最后再等 850 ms 采集帧统计和进程 PSS。C 最初 6 轮停在游客兴趣弹窗，未触发追加，整组作废。下表 C 使用关闭弹窗后重跑的 6 轮，每轮均确认返回 3 页。

| 组别 | 慢帧 / 总帧 | 慢帧比例 | 滚动后 PSS 中位数（KiB） |
| --- | ---: | ---: | ---: |
| A 原版 | 15 / 3,648 | 0.41% | 333,933 |
| B 关闭淡入 | 25 / 2,710 | 0.92% | 327,710 |
| C 最终策略 | 6 / 3,894 | 0.15% | 351,195 |

C 的滚动后 PSS 比 A 高约 16.9 MiB。C 额外展示并关闭了兴趣弹窗，图片内容、缓存、进程存活时间与 GC 时机也未固定。样本只能用于排查，尚无法确认滚动性能改善或内存变化的原因。下一次复测应统一游客引导状态、固定图片与数据，延长滚动并采集回收后的堆大小。

### 回归检查

Debug 应用构建通过，267 项 JVM 测试通过（应用 29、首页 41、推荐数据 21、设计系统 8、播放会话 131、播放器 37）。API 37 手机模拟器通过 17 项首页界面测试，其中 [首页网格测试](../feature/home/src/androidTest/java/com/dhs0319/bills/feature/home/paging/HomeGridPagingTest.kt) 覆盖单列、双列、三列、直播通栏、非活动标签和淡入设置。模拟器另验证了首次打开 FM 音频时创建播放器并进入播放状态。未量化首次播放耗时、真实弱网及登录场景。

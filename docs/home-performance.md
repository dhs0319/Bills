# Bills 首页推荐与列表页性能优化指南

更新于 2026-12-28。首页「推荐」和 FM 已按各自接口调整分页与网格预取。第 6 节记录 FM 的扫码登录验证和其他标签跟进项，第 7 节记录推荐页验收结果。

建议先回答三个问题：首屏是否发了两次相同请求？第一张可点击的卡片何时出现？卡片出现后还要等多久才看到封面？这三个问题分别对应请求调度、数据与界面、图片加载，修复方式不同。

## 1. 从视频详情页复用什么

| 详情页已做 | 首页怎么用 | 不要照搬的部分 |
| --- | --- | --- |
| [普通视频优先 Web，特殊内容保留 App](../core/video/src/main/java/com/dhs0319/bills/core/video/VideoDetailRepository.kt) | 在同一页面模型下比较接口的速度、有效内容和功能覆盖 | 不因详情页使用 Web 就替换推荐流；不要同时请求两套完整列表竞速 |
| [基础数据先展示，其他信息独立加载](../core/video/src/main/java/com/dhs0319/bills/core/video/WebVideoDetails.kt) | 首批有效卡片可点击，不等下一页、全部封面或搜索推荐词 | 不为每张卡片补调一次详情、UP 主或统计接口 |
| 详情相关推荐按账号和视频缓存 30 秒，最多 4 份；UP 主公开统计缓存 60 秒，最多 16 份 | 优先复用已有列表、滚动位置和进行中的首屏请求 | 详情相关推荐和首页个性化推荐不是同一份数据。不要用固定 TTL 吞掉主动刷新、兴趣提交或账号变化 |
| [局部读取状态，按文字行高预留统计区](../feature/video/src/main/java/com/dhs0319/bills/feature/video/detail/VideoDetailPage.kt) | 封面比例固定；一张卡片操作只影响对应卡片；骨架与真卡按相同字号、列宽检查 | 不把所有标题强制固定为两行，不为可选推荐理由长期留白 |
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
| 启动 | [AppInitializer.initialize](../app/src/main/java/com/dhs0319/bills/AppInitializer.kt) 发起推荐预取，并启动三个图片域名的连接预热、播放器准备等任务。预热请求不是推荐接口请求。 |
| 预取 | [FeedRepository](../core/feed/src/main/java/com/dhs0319/bills/core/feed/FeedRepository.kt) 只启动一次初始预取。若页面先发起首刷，后到的启动任务跳过预取。账号、游客模式和推荐设置匹配，且距预取开始不足 30 秒时，普通首刷可领取一次结果。普通异常可转直接请求，取消继续抛出。 |
| 数据处理 | [BiliRestClient](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/BiliRestClient.kt) 在 IO 线程读取响应并构造 `JSONObject`，仓库在 `Dispatchers.Default` 组装参数、签名和映射卡片。每张卡片的跳转链接最多解析一次。仅在第 0 页且尚未选择或提交兴趣时解析兴趣弹窗，滚动追加时忽略服务端重复下发的兴趣表。原始列表为空时停止翻页。卡片自身的 `idx` 保留给交互标识。 |
| 页面状态 | [HomeViewModel](../feature/home/src/main/java/com/dhs0319/bills/feature/home/HomeViewModel.kt) 独立加载搜索推荐词。[请求参数](../core/feed/src/main/java/com/dhs0319/bills/core/feed/FeedParams.kt) 使用 `flush=8`。首次进入、下拉刷新和兴趣提交从 `idx=0, pull=true` 开始，追加按页递增，使用 `pull=false`。兴趣提交会丢弃初始预取。 |
| 分页 | 推荐页单独配置 [HomePager](../feature/home/src/main/java/com/dhs0319/bills/feature/home/paging/HomePager.kt) 的 `batchSize=1`，拿到有效新增卡片就展示并停止本轮请求。仅对新页计算去重键，通过 `SnapshotStateList.toList()` 发布不可变快照。最后一页和加载结束一起发布。整页被过滤或去重时，每轮最多尝试 3 页。同一账号刷新时把新卡片插到旧列表前，保留原列表的翻页位置。切换账号时清空旧卡片、翻页位置与去重记录。其他标签仍默认补到 20 条。 |
| 展示 | [HomeVideoPage](../feature/home/src/main/java/com/dhs0319/bills/feature/home/video/HomeVideoPage.kt) 使用 `identityKey`、`contentType` 和 16:10 封面。[HomeMediaGrid](../feature/home/src/main/java/com/dhs0319/bills/feature/home/paging/HomeMediaGrid.kt) 仅在空列表加载时计算骨架数量，已标记不感兴趣的卡片跳过封面加载。新布局测量后，推荐页末卡已可见或无法向下滚动就自动补页。滚动后剩余约一行时预取。其他标签保留一屏预取。 |

**如何读请求记录**　Debug 日志按 `FeedRepository` 过滤。`page` 从 0 开始，`raw` 为原始条数，`filtered` 为去广告后的条数（尚未去重），`elapsedMs` 包含参数构建、网络和解析。首次启动出现 `page=1` 时，检查首屏填充与过滤情况。没有主动刷新却连续出现 `page=0` 时，检查重试和重复首刷。

## 3. 先建立基线

按一次用户操作分组，用本地递增编号关联预取、页面加载和后续补页。用单调时钟记录各阶段，预取可能早于页面激活，**不要把预取总时长算成用户等待时间**。只记录耗时、计数、配置类别和结果，不写完整 URL、请求头、账号标识、追踪参数或响应正文。

| 记录点 | 采集方式 | 能定位的问题 |
| --- | --- | --- |
| 起点 | 冷启动记录启动及推荐页激活两个时刻；刷新从手势触发计；返回从详情退出计 | 启动准备慢，还是页面激活后慢 |
| 首次调用 | 记录预取开始、激活时已完成/等待中/未命中/失效/失败，以及设置读取和请求发出时刻 | 请求晚发、预取错过、重复请求 |
| HTTP | 分开记录排队、DNS、连接、首字节、响应读完和字节数；标记连接复用 | 网络建立、服务等待或下载慢。不能把 `getSigned` 整体耗时当服务器耗时 |
| 数据 | 分开记录 JSON 构造、`parseResponse`、去重合并、首次非空 `publish`；记录原始数、过滤数、去重后新增数 | 大包解析、有效卡片不足、长列表复制 |
| 首帧 | 首张真实可点击卡片绘制、首张封面显示、首屏可见封面加载完成分别计时；失败单列 | 区分接口慢、Compose 慢和图片慢。不要以 `isRefreshing=false` 代替首帧 |
| 持续使用 | 连续翻页、下拉刷新、详情返回，记录慢帧占比、内存峰值、请求数和滚动位置 | 检查首屏提速是否转移成本到滚动、流量或内存 |

同一设备、构建类型、网络、账号状态、推荐设置和列数下交替跑 A/B。冷启动、热返回、手动刷新、翻页分别统计；区分图片缓存冷热与进程冷热。先做少量排查，正式比较建议每组每场景至少 30 次，记录样本数和失败数；P95 波动大时增加样本，不能只挑最快一次。

| 版本 / 场景 | 样本 / 失败 | 首卡 P50 / P95（ms） | 首图 P50 / P95（ms） | 首批请求数 / KiB | 有效卡片数 | 慢帧占比 |
| --- | --- | --- | --- | --- | --- | --- |
| A 当前实现 | 待测 | | | | | |
| B 单项改动 | 待测 | | | | | |

## 4. 推荐页排查顺序

下列都是**待验证项**，按证据选择改动。一次只改一个主要变量。

1. **核对首刷时序。** 分别验证页面先到、预取先到、预取已完成三种顺序。预取失败后直接请求的成本单独统计。
2. **核对预取失效与取消。** 覆盖账号、游客、个性化、课程和青少年模式切换，检查 [FeedRequestSettings](../core/settings/src/main/java/com/dhs0319/bills/core/settings/AppSettings.kt) 是否匹配。推荐请求已启用 `cancelWithCaller`，检查刷新替换请求、提交兴趣和销毁页面时能否及时停止。
3. **按有效卡片数调整补页。** 首卡快但流量高时，分开统计 `HomePager` 补批和 [AdaptiveMediaGrid](../core/designsystem/src/main/java/com/dhs0319/bills/core/designsystem/component/AdaptiveMediaGrid.kt) 接近尾部预取。先在推荐页单独试验阈值，不全局修改共享分页默认值。检查平板首屏填充、快速滑到底和空页有界重试。
4. **首卡慢时定位本地开销。** 分别测量设置读取、参数构建、卡片映射、主线程列表合并。长列表分别测量尾部追加和刷新时头部插入的耗时与分配，检查分页更新是否引起搜索框、兴趣弹窗或已有卡片的无关重组。
5. **首图慢或布局跳动时查 UI。** 对照实际卡宽、图片请求尺寸、缓存命中和解码耗时；比较三个域名预热开启与关闭的首图收益。核对大字体、横竖屏、推荐理由、直播标识和菜单占位。检查首项变化与刷新回顶是否重复触发 `scrollToItem(0)`，详情返回应保持原位置。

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

[首页入口](../feature/home/src/main/java/com/dhs0319/bills/feature/home/HomeScreen.kt) 中的其余三页仍沿用每轮目标新增 20 条、最多请求 3 页、提前约一屏预取的默认策略。每页先记录手机和平板的首屏请求数、去重后新增数、首卡和首图耗时。区分分页器主动补批与网格触发的预取，再决定是否调整该页阈值。推荐页的页码和 `android_hd` 参数只适用于推荐接口。

| 待跟进页面 | 数据源 | 重点检查 |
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

### 仍待验证

- [ ] 手机号和扫码登录已核对代码路径，仍需分别用真实账号验证个性化推荐、首屏请求数、有效条数及切换账号后的内容隔离。
- [ ] 首批有效卡片不等补页；刷新保留旧内容和分界线；继续翻页不重复、不跳页；失败可重试。
- [ ] 快速切换标签、详情返回、小窗展开和弱网取消不触发意外刷新、回顶或旧数据覆盖。
- [ ] 保留视频点击后的昵称、标题、头像和封面预览；无预览时正常恢复。检查大字体与窄屏下骨架切换。
- [ ] 在真实平板按第 3 节做 A/B 对照，测量首卡、首图、慢帧占比与内存峰值。模拟器功能验证无法量化真机流畅度收益。

在仓库根目录运行相关回归检查（不安装到设备）：

```powershell
.\gradlew.bat :feature:home:testDebugUnitTest :core:feed:testDebugUnitTest :core:designsystem:testDebugUnitTest :app:assembleDebug
```

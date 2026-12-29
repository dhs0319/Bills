# 扫码与短信统一使用 Android HD 登录

**客户端已实现，真实短信和扫码对照待验收。** 以 Bills `dev` / `5463d85` 为改动前基线。新登录统一使用 `HD_LOGIN`，已保存账号继续按原有平台请求。

**兼容原则**　登录接口决定新会话的客户端身份。修改旧账号的平台标记会改变后续请求配置，却无法重新签发凭据，因此升级时保留原标记。

## 参考依据与取舍

| 来源 | 源码依据 | Bills 采用的部分 |
| --- | --- | --- |
| **BiliPai：主参考**（`2029a08`） | [短信请求使用 HD 配置](https://github.com/jay3-yy/BiliPai/blob/2029a0881b2ae3adb9074b5c7c1c68bf9d39b7c0/app/src/main/java/com/android/purebilibili/feature/login/LoginAppAuthPolicy.kt#L96-L105)；[短信登录](https://github.com/jay3-yy/BiliPai/blob/2029a0881b2ae3adb9074b5c7c1c68bf9d39b7c0/app/src/main/java/com/android/purebilibili/feature/login/LoginViewModel.kt#L464-L476)和[默认扫码登录](https://github.com/jay3-yy/BiliPai/blob/2029a0881b2ae3adb9074b5c7c1c68bf9d39b7c0/app/src/main/java/com/android/purebilibili/feature/login/LoginViewModel.kt#L1073-L1082)都显式保存 Android HD 平台。 | 参考“登录时用什么身份，成功后就记录什么平台”。这与 Bills 依据已保存平台选择业务请求配置的方式相符，不需要移植 BiliPai 的网络层。 |
| **PiliPlus：仅交叉核对短信请求**（`34bb65c`） | [发验证码](https://github.com/bggRGjQaUbCoE/PiliPlus/blob/34bb65ceec175f9eb7e2f1c9b79a5c81698b545a/lib/http/login.dart#L125-L142)和[提交短信登录](https://github.com/bggRGjQaUbCoE/PiliPlus/blob/34bb65ceec175f9eb7e2f1c9b79a5c81698b545a/lib/http/login.dart#L309-L324)都传 `mobi_app=android_hd`；[保存凭据](https://github.com/bggRGjQaUbCoE/PiliPlus/blob/34bb65ceec175f9eb7e2f1c9b79a5c81698b545a/lib/pages/login/controller.dart#L961-L967)时不记录令牌平台。 | 用来确认发码与提交应使用一致的客户端身份，不采用其账号存储或业务选路方案。 |

## 实现与兼容边界

1. [AuthRepository](../core/auth/src/main/java/com/dhs0319/bills/core/auth/AuthRepository.kt) 使用独立的 [HD_LOGIN 配置](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/BiliRestProfile.kt) 获取和轮询二维码、获取区号、发送短信、预校验和提交登录。登录请求不携带当前账号身份和票据。
2. [短信会话](../core/auth/src/main/java/com/dhs0319/bills/core/auth/SmsLogin.kt) 从首次发码绑定账号会话、号码和区号。极验回调沿用本次登录标识，用户主动重发时重新生成。修改号码、区号或离开页面会取消当前操作。切换账号或同一账号重新登录后，旧请求不能提交新会话。
3. [两种登录响应](../core/auth/src/main/java/com/dhs0319/bills/core/auth/QrLogin.kt) 共用解析器，支持顶层或嵌套令牌。新登录必须包含有效的账号标识、非空令牌、网页会话和 CSRF 字段。使用候选账号的 HD 配置请求 `mine`，通过[账号校验](../core/auth/src/main/java/com/dhs0319/bills/core/auth/MineProfile.kt)后才[保存](../core/auth/src/main/java/com/dhs0319/bills/core/auth/AuthStore.kt)。失败时保留原会话，不拼接旧账号的 Cookie。
4. 保留旧 `ANDROID`、`UNKNOWN` 和备份平台信息，游客保持匿名。只有重新登录并验证成功的账号才会替换为 `ANDROID_HD`。存储格式、播放协议和已有会话的过期处理保持原样。

### 登录 Cookie 的来源

短信提交和扫码确认共用 [登录响应处理](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/BiliRestClient.kt)。优先保留 JSON 中的有效字段，缺少网页会话、CSRF 或账号标识时，只从同一次成功响应的 `Set-Cookie` 补齐。发码、极验、等待扫码及历史会话均不参与合并，无需额外请求。

响应头中的 Cookie 必须适用于业务 API 根路径。同名响应头以最后一次设置为准，过期或已删除的值不能补缺。账号标识与令牌中的账号不一致，或合并后仍缺少网页会话或 CSRF 时，登录失败并保留原账号。相关用例见[凭据解析测试](../core/auth/src/test/java/com/dhs0319/bills/core/auth/QrLoginTest.kt)和[响应头测试](../infra/network-http/src/test/java/com/dhs0319/bills/infra/network/BiliRestProfileTest.kt)。

## 实机验收计划

在同一设备、构建和播放设置下，先记录尚未重新登录的普通 Android 短信测试账号，再用同一账号扫码登录，最后通过短信登录。缺少旧账号时将该组标记为未覆盖，不修改平台标记来模拟旧会话。

除下列抽查外，对照推荐与 FM 首批有效条数、续批和刷新，检查视频搜索、收藏、历史，以及回复与收到喜欢中的评论跳转。批次条数可以变化，重点检查是否提前结束、持续重复或出现鉴权失败。

### 必验：从短信发码到会话恢复

| 检查点 | 通过标准 |
| --- | --- |
| 发码与提交 | 区号、发码、验证码预校验（如触发）和提交使用同一 HD 登录配置。直接发码时能完成；服务端要求挑战时，完成挑战后仍能继续同一次登录。实测未遇到挑战时标为“未覆盖”，不要记作通过。 |
| 服务端认可新凭据 | 提交正确短信码后，用**这次短信返回的候选凭据**请求 `/x/v2/account/mine`，确认返回的 `mid` 与候选账号一致，再保存为 `ANDROID_HD`。仅收到短信、接口返回成功、看到旧头像或本地标记为 HD，都不足以判定通过。 |
| 重启、失败与切号 | 重启后仍是同一账号、平台仍为 HD，刷新账号资料能成功。短信码错误、校验失败或期间切号，都不能覆盖原会话。旧 `ANDROID`、`UNKNOWN` 账号未重新登录时不改标，游客保持匿名。 |

### 代表性抽查：三条业务路径

短信会话通过 `mine` 校验后再做以下对照。确认请求确实发出，不把已有缓存当作成功；不比较令牌值或要求动态内容逐条相同。

| 路径 | 怎么判定 |
| --- | --- |
| gRPC 读取：动态 | 两种登录分别刷新关注动态；验证 `DynAll` 能以当前账号成功返回，而不是显示缓存或退到游客态。 |
| REST 写入与 Cookie：稍后再看 | 选一个原本不在列表的视频，添加、刷新确认存在，再移除并刷新确认消失。移除还使用当前账号的 CSRF Cookie，能发现只读接口看不出的凭据问题。 |
| 播放权益：普通视频 | 同账号、同视频、同分 P 和设置，对照 `PlayViewUnite` 的可选画质，并实际播放同一档位。能播默认档不等于登录后的权益一致；不比较临时 CDN 地址。 |

**何时扩大范围：** 必验项和三条抽查均通过，且没有新的业务异常，就不默认重测全部 REST/gRPC。`mine` 不过，先定位短信请求与候选凭据，不继续测业务；只有写入失败，先区分添加与依赖 Cookie 的移除；只有播放异常，先对照取流返回的画质和音轨。另有一个明确的平台行为差异：[听视频无游标续批](../feature/home/src/main/java/com/dhs0319/bills/feature/home/listen/ListenHomeViewModel.kt#L38-L50)，宜用构造的“列表非空、无下一页游标”响应验证，不必等待线上恰好返回。其他异常再沿下方接口清单扩到同一调用链。

**本地验证**　运行 `:core:auth:testDebugUnitTest`、`:infra:network-http:testDebugUnitTest`、`:feature:auth:testDebugUnitTest`、`:feature:home:testDebugUnitTest` 和 `:app:assembleDebug`。另有[隔离存储测试](../core/auth/src/androidTest/java/com/dhs0319/bills/core/auth/QrLoginStorageTest.kt)覆盖重启、切号、备份导入和同账号重新登录，需在设备上运行。验收只记录必要的结果和业务错误码，不记录手机号、验证码、账号 ID、Cookie、令牌或签名材料。

## 新短信登录影响哪些接口？

**不止登录、推荐、动态、消息、搜索和播放。** 对新短信登录而言，除登录请求本身外，评论、收藏、历史、稍后再看、个人空间、直播、热门、专栏、听视频、下载取流和部分启动请求也会按 HD 身份发出。原扫码账号已走 HD；旧短信账号在成功重新登录前不变。接口地址不换，服务端是否返回相同数据或接受全部操作不能靠静态分析断言。

**盘点口径：** 以 `5463d85` 的 `app`、`feature`、`core`、`infra` 生产源码为范围，从实际发送请求的客户端反查调用方，展开帮助函数、动态选择的路径、登录/游客和回退分支。以下将同一 HTTP 方法和路径、同一 RPC 服务和方法跨调用方去重；分页、缓存重取、主备地址不单算。只在 `.proto` 中声明而未调用、注释示例、构建依赖、第三方 SDK 内部和系统浏览器自行发出的请求不计为 Bills 业务接口。CDN 和服务器下发的地址列为请求类型，不虚构固定 URL。

### 1. 统一 REST 客户端：56 个不同端点

[配置选择](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/BiliRestProfile.kt)决定客户端身份。[公共请求头](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/BiliHeaderBuilder.kt)另读取当前会话，因此“固定 APP”仅指**不会切 HD 配置**，不承诺整包逐字节相同。按本方案，**4 个短信端点直接改登录配置，45 个业务端点在新短信会话下改配置（含条件分支）；另 2 个扫码端点已是 HD，5 个业务端点固定普通 APP。**

| 场景与调用位置 | HTTP 方法与路径 | 新短信登录的影响 |
| --- | --- | --- |
| [短信登录](../core/auth/src/main/java/com/dhs0319/bills/core/auth/AuthRepository.kt) | GET `/x/passport-login/country`；POST `/x/passport-login/sms/send`、`/x/safecenter/captcha/pre`、`/x/passport-login/login/sms` | 原 `SMS` 配置统一为 `HD_LOGIN`，验证码预检按需调用。 |
| 扫码 | POST `/x/passport-tv-login/qrcode/auth_code`、`/x/passport-tv-login/qrcode/poll` | 原 `QR_LOGIN` 合并至 `HD_LOGIN`，继续使用 HD 身份。 |
| 账号校验、资料、退出 | GET `/x/v2/account/mine`、`/x/v2/account/myinfo`；POST `/x/passport-login/revoke` | 随会话 `APP` → `HD`。`mine` 是保存前对候选账号的验证，发码成功不能代替它。 |
| [首页推荐](../core/feed/src/main/java/com/dhs0319/bills/core/feed/FeedRepository.kt)、[兴趣](../core/feed/src/main/java/com/dhs0319/bills/core/feed/InterestRepository.kt)、[不感兴趣及撤销](../core/feed/src/main/java/com/dhs0319/bills/core/feed/FeedDislikeRepository.kt) | GET `/x/v2/feed/index`、`/x/v2/feed/uinterest`、`/x/feed/dislike`、`/x/feed/dislike/cancel` | 仅 `index` 是 `FEED` → `HD`，其余是 `APP` → `HD`。原 `FEED` 已带平板标识，但不是完整 HD 配置。 |
| [专栏推荐](../core/article/src/main/java/com/dhs0319/bills/core/article/ArticleRecommendRepository.kt) | GET `/x/article/recommends/plus` | `APP` → `HD`。 |
| [视频互动](../core/video/src/main/java/com/dhs0319/bills/core/video/VideoActionRepository.kt)、[收藏](../core/favorite/src/main/java/com/dhs0319/bills/core/favorite/FavoriteRepository.kt) | POST `/x/v2/view/like`、`/x/v2/view/dislike`、`/x/v2/view/coin/add`、`/medialist/gateway/coll/resource/deal`；GET `/x/v3/fav/tab/my_fav`、`/x/v3/fav/tab/fav`、`/x/v3/fav/folder/created/list-all`、`/x/v3/fav/folder/resources` | `APP` → `HD`。收藏夹查询、收藏变更在视频页和收藏页共享，不重复计数。 |
| [视频简介与推荐](../core/video/src/main/java/com/dhs0319/bills/core/video/WebVideoDetails.kt) | GET `/x/web-interface/archive/relation`、`/x/relation/relations`、`/x/space/acc/relation`、`/x/web-interface/archive/related` | 个性化分支 `APP` → `HD`；前三项游客跳过，`related` 游客仍用固定 `APP`。 |
| 同页的基础简介、UP 卡片、标签 | GET `/x/web-interface/view`、`/x/web-interface/card`、`/x/web-interface/view/detail/tag` | **固定 `APP`**，即使已登录也不按平台切换。不能把整个视频详情页归为 HD。 |
| [评论操作](../core/comment/src/main/java/com/dhs0319/bills/core/comment/CommentRepository.kt)、[表情](../core/comment/src/main/java/com/dhs0319/bills/core/comment/CommentEmoteRepository.kt) | POST `/x/v2/reply/action`、`/x/v2/reply/del`、`/x/v2/reply/add`；GET `/x/emote/user/panel`、`/x/emote/package` | `APP` → `HD`。表情包详情仅在缺失时补取；评论图片上传另见第 3 节。 |
| [历史](../core/history/src/main/java/com/dhs0319/bills/core/history/HistoryRepository.kt)、[稍后再看](../core/history/src/main/java/com/dhs0319/bills/core/history/WatchLaterRepository.kt) | POST `/x/v2/history/delete`、`/x/v2/history/toview/add`、`/x/v2/history/toview/del`；GET `/x/v2/history/toview/v2/list` | `APP` → `HD`；稍后再看删除还依赖已保存的 CSRF Cookie。 |
| [个人空间、投稿、合集、关注列表](../core/space/src/main/java/com/dhs0319/bills/core/space/SpaceRepository.kt) | GET `/x/v2/space`、`/x/v2/space/archive/cursor`、`/x/v2/space/season/videos`、`/x/v2/space/series`、`/x/v2/medialist/resource/list`、`/x/relation/fans`、`/x/relation/followings` | `APP` → `HD`；消息页“新关注者”也复用 `fans`。 |
| 同一空间页的合集索引、图文列表 | GET `/x/polymer/web-space/seasons_series_list`、`/x/polymer/web-dynamic/v1/opus/feed/space` | **固定 `APP`**。合集索引和点开后的合集视频列表不是同一请求。 |
| [搜索首页](../core/search/src/main/java/com/dhs0319/bills/core/search/SearchLandingRepository.kt) | GET `/x/v2/search/square`、`/x/v2/search/recommend` | `APP` → `HD`；命中缓存时不会因打开页面就发 `square`。实际搜索结果另走 gRPC。 |
| [直播推荐](../core/live/src/main/java/com/dhs0319/bills/core/live/LiveRecommendRepository.kt)、[进房与取流](../core/live/src/main/java/com/dhs0319/bills/core/live/LiveRepository.kt)、[弹幕](../core/live/src/main/java/com/dhs0319/bills/core/live/LiveRoomMessageRepository.kt) | GET `/xlive/app-interface/v2/index/feed`、`/xlive/app-room/v2/index/getRoomPlayInfo`、`/xlive/app-room/v1/index/getDanmuInfo`；POST `/xlive/app-room/v1/index/roomEntryAction`、`/xlive/app-room/v1/dM/sendmsg` | 五项都是 `APP` → `HD`，直播推荐不是首页的 `FEED`。收弹幕的 TCP 连接另列。 |
| [播放心跳、观看记录上报](../core/playback/src/main/java/com/dhs0319/bills/core/playback/RemotePlaybackReporter.kt) | POST `/x/report/heartbeat/mobile`、`/x/v2/history/report` | 实际上报时 `APP` → `HD`；与取播放地址是不同请求。 |

### 2. 公共 gRPC：39 个业务方法，另有 3 个启动或按需方法

以下用“服务 + 方法”表示完整 RPC，均走原地址。[公共客户端](../infra/network-grpc/src/main/java/com/dhs0319/bills/infra/grpc/BiliGrpcClient.kt)在发送时读取会话，[请求头构造器](../infra/network-grpc/src/main/java/com/dhs0319/bills/infra/grpc/GrpcHeaderBuilder.kt)据此选择应用标识、UA 和元数据。**新短信会话调用以下方法时会使用 HD 配置，但不意味着每个方法都会在登录时调用，也不意味着请求体或响应必然改变。**

| 场景 | 服务 | 方法（同服务内去重） |
| --- | --- | --- |
| [动态流、未读、详情](../core/dynamic/src/main/java/com/dhs0319/bills/core/dynamic/DynamicRepository.kt) | `bilibili.app.dynamic.v2.Dynamic` | `DynAll`、`DynAllPersonal`、`DynSpace` |
| 动态未读 | `bilibili.app.dynamic.v1.Dynamic` | `DynRed` |
| 图文详情 | `bilibili.app.dynamic.v2.Opus` | `OpusDetail` |
| 动态搜索、[空间投稿搜索](../core/space/src/main/java/com/dhs0319/bills/core/space/SpaceRepository.kt) | `bilibili.app.interface.v1.Space` | `SearchDynamic`、`SearchArchive` |
| [私信收发、未读、已读回执](../core/im/src/main/java/com/dhs0319/bills/core/im/ImRepository.kt) | `bilibili.im.interface.v1.ImInterface` | `GetTotalUnread`、`SyncFetchSessionMsgs`、`SendMsg`、`UpdateAck` |
| 消息入口和会话管理 | `bilibili.app.im.v1.im` | `GetQuickLinkUnread`、`SessionMain`、`SessionSecondary`、`PinSession`、`UnpinSession`、`DeleteSession` |
| 消息通知列表 | `bilibili.im.gateway.interface.v1.ImGatewayApi` | `MsgFeedMsgList` |
| [搜索默认词、建议](../core/search/src/main/java/com/dhs0319/bills/core/search/SearchRepository.kt) | `bilibili.app.interface.v1.Search` | `DefaultWords`、`Suggest3` |
| 综合与分类搜索 | `bilibili.polymer.app.search.v1.Search` | `SearchAll`、`SearchByType` |
| [评论读取、翻译、提及](../core/comment/src/main/java/com/dhs0319/bills/core/comment/CommentRepository.kt) | `bilibili.main.community.reply.v1.Reply` | `MainList`、`DetailList`、`DialogList`、`ReplyInfo`、`TranslateReply`、`AtSearch`。前五项在游客态有独立传输分支；`AtSearch` 需登录。 |
| [视频详情](../core/video/src/main/java/com/dhs0319/bills/core/video/VideoDetailRepository.kt) | `bilibili.app.viewunite.v1.View` | `View`（普通视频播放详情可先取 REST 简介；也存在直接调用该 RPC 的入口） |
| 视频页、空间页的关注等关系变更 | `bilibili.relation.interface.v1.RelationInterface` | `ModifyRelation`（两页共享；空间页还用于黑名单操作） |
| [播放](../core/playback/src/main/java/com/dhs0319/bills/core/playback/repository/VideoPlayerRepositoryImpl.kt)、[离线下载取源](../core/download/src/main/java/com/dhs0319/bills/core/download/VideoDownloadRepository.kt) | `bilibili.app.playerunite.v1.Player` | `PlayViewUnite`（在线与下载共享；已登录不会因统一平台而切到 Web） |
| [在线弹幕](../core/danmaku/src/main/java/com/dhs0319/bills/core/danmaku/VodDanmakuRepository.kt)、离线弹幕、[字幕轨道](../core/playback/src/main/java/com/dhs0319/bills/core/playback/subtitle/VideoSubtitleRepository.kt) | `bilibili.community.service.dm.v1.DM` | `DmSegMobile`、`DmSegCache`、`DmView`（三个不同方法） |
| [热门](../core/popular/src/main/java/com/dhs0319/bills/core/popular/PopularRepository.kt) | `bilibili.app.show.v1.Popular` | `Index` |
| [听视频推荐与取流](../core/listen/src/main/java/com/dhs0319/bills/core/listen/ListenRepository.kt) | `bilibili.app.listener.v1.Listener` | `RcmdPlaylist`、`PlayURL` |
| 历史列表与搜索 | `bilibili.app.interface.v1.History` | `CursorV2`、`Search` |
| [冷启动](../infra/coldstart/src/main/java/com/dhs0319/bills/infra/coldstart/ColdStartClient.kt) | `bilibili.app.coldstart.v1.ColdStart` | `GetColdStartDeferredData`；IP 查询是其内嵌业务项，不是另一次客户端 HTTP 请求。 |
| [可选 Gaia 上报](../infra/network-grpc/src/main/java/com/dhs0319/bills/infra/grpc/GaiaReporter.kt) | `bilibili.gaia.gw.Gaia` | `ExGetAxe`、`ExClimbAppleTrees`（受启动设置和上报条件控制） |

**有一处不仅改变请求头：** [听视频首页分页](../feature/home/src/main/java/com/dhs0319/bills/feature/home/listen/ListenHomeViewModel.kt#L38-L50)显式判断 `isHd`。当本次请求没有入站游标、返回非空列表且没有下一页游标时，HD 会话仍保留下一批入口，后续加载会再请求 `RcmdPlaylist`；普通 Android 在相同条件下结束。反过来，HD 也不等于所有字段自动变成平板参数：首页已有固定设备/列数参数，部分直播请求显式带普通版本，视频、下载和历史部分请求仍带固定画面尺寸。验收要看服务端结果，而非只比一个平台字符串。

### 3. 不经上述客户端的请求：凭据、固定配置与资源地址

| 调用链 | 地址或方法 | 与平台切换的关系 |
| --- | --- | --- |
| [评论上传](../core/comment/src/main/java/com/dhs0319/bills/core/comment/CommentRepository.kt)、[私信上传](../core/im/src/main/java/com/dhs0319/bills/core/im/ImImageUploader.kt) | POST `/x/dynamic/feed/draw/upload_bfs` | 两个调用点均用当前访问令牌、直连上传，不按 `isHd` 换 profile。**上传**与随后的**发评论 / 发私信**要分开验。 |
| [字幕回退与正文](../core/playback/src/main/java/com/dhs0319/bills/core/playback/subtitle/VideoSubtitleRepository.kt) | GET `/x/v2/subtitle/web/view` → `/x/player/v2`；GET 服务端下发的字幕 URL | `DmView` 未拿到轨道才尝试 Web；两次 Web 元数据请求可携带当前 Cookie，但用固定 Web UA；字幕正文不带账号 Cookie。 |
| [账号或游客票据](../infra/crypto/src/main/java/com/dhs0319/bills/infra/crypto/TicketGenerator.kt) | `bilibili.api.ticket.v1.Ticket/GetTicket` | gRPC 格式但**不是**公共 gRPC 客户端；按需直连，可用当前账号凭据，客户端元数据为固定配置，不能算作第 2 节的第 43 个 HD 方法。 |
| [游客评论分支](../core/comment/src/main/java/com/dhs0319/bills/core/comment/CommentRepository.kt#L307-L333) | 第 2 节 `Reply` 的五种读方法 | 没有访问令牌时手工封装并直发同一 RPC；不新增端点。新短信账号有令牌时走已登录分支。 |
| [直播消息连接](../core/live/src/main/java/com/dhs0319/bills/core/live/LiveRoomMessageRepository.kt) | 连接 `getDanmuInfo` 下发的 `host:port`；认证、心跳、消息确认 | **原始 TCP，不是 WebSocket。** 连接凭证和主机来自上游，上游 REST 会换 HD；Socket 本身读取账号 ID 等信息，使用固定客户端常量，不按 `isHd` 换协议。 |
| [游客 Web 取流](../infra/network-web/src/main/java/com/dhs0319/bills/infra/web/WebPlayUrlClient.kt) | GET `/x/web-frontend/getbuvid`、`/x/web-interface/nav`、`/x/player/wbi/playurl` | 无访问令牌、打开 Web 播放且视频标识有效时走此分支，并非已登录 gRPC 失败后的回退。新短信平台不直接改变这三项。 |
| [设备登记](../infra/crypto/src/main/java/com/dhs0319/bills/infra/crypto/BuvidFetcher.kt)、[游客及登录辅助](../infra/crypto/src/main/java/com/dhs0319/bills/infra/crypto/GuestIdGenerator.kt) | POST `/x/polymer/buvid/get`；GET `/x/passport-login/web/key`；POST `/x/passport-user/guest/reg` | 走各自的请求构造，不读取已保存账号的平台；处在启动或登录流程中不等于会随 `SMS` 配置切换。 |
| [点播、直播、听视频媒体](../infra/player/src/main/java/com/dhs0319/bills/infra/player/PlaybackDataSources.kt)、[DASH 索引](../infra/player/src/main/java/com/dhs0319/bills/infra/player/DashIndexRepository.kt)、离线下载 | 播放源下发的主备 CDN URL，按需 GET 或 Range；本地播放读文件 | 请求字节时不按登录平台选 profile。取源请求会变，**返回的曲目、画质或 URL 可能间接不同**。已缓存数据不一定发网。 |
| [图片与预热](../app/src/main/java/com/dhs0319/bills/AppInitializer.kt)、[图片加载器](../app/src/main/java/com/dhs0319/bills/BiliApplication.kt)、[保存原图](../core/common/src/main/java/com/dhs0319/bills/core/common/media/ImageSaver.kt) | HEAD `i0/i1/i2.hdslb.com`；Coil 加载图片 URL；保存时 GET 原图 URL | 资源连接不按账号平台选配置；同一业务返回不同封面 URL 是间接影响。 |
| [DNS](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/dns/BiliDns.kt) | Bili `/resolve`、阿里 `/{账号配置}/resolve`、腾讯 `/d`、Cloudflare `/dns-query` 或系统 DNS | 按 DNS 设置、网络、地区与缓存选用；非登录平台配置。 |
| [短信验证码页面](../feature/auth/src/main/java/com/dhs0319/bills/feature/auth/sms/GeetestDialog.kt)、[通用 WebView](../feature/webview/src/main/java/com/dhs0319/bills/feature/webview/WebViewScreen.kt)、[更新检查](../core/settings/src/main/java/com/dhs0319/bills/core/settings/update/AppUpdateChecker.kt) | 验证码 WebView 加载 `static.geetest.com/static/js/gt.0.4.9.js` 及 SDK 资源；通用 WebView 加载路由 URL；更新检查 GET 仓库 `latest.json` | 不按 `isHd` 构造请求；短信挑战是否发生由上游决定。通用 WebView 未发现应用生产导航注册；交给系统浏览器或下载器的请求不算 Bills 内置接口。 |

本地数据库、搜索历史、已发布记录、本地播放和缓存命中均不单增远端接口。清单说明的是**该提交中能从客户端源码追到的请求与条件**，不包含服务端内部转发，也不代表已实测每个服务端分支。

## 附录：Android HD 登录后的 4K 取流问题与修复方案

### 问题现象

统一扫码和短信为 Android HD 登录后，同一账号、同一视频分 P 出现 4K 丢失：

- 账号登录使用 `HD_LOGIN`，[凭据解析](../core/auth/src/main/java/com/dhs0319/bills/core/auth/QrLogin.kt#L79)保存 `ANDROID_HD`，业务请求默认跟随会话平台，见 [AuthSession.isHd](../core/auth/src/main/java/com/dhs0319/bills/core/auth/AuthStore.kt#L349)。
- [在线取流](../core/playback/src/main/java/com/dhs0319/bills/core/playback/repository/VideoPlayerRepositoryImpl.kt#L43) 调用 `PlayViewUnite`，请求为 `qn=80`、`fnval=4048`、`isNeedTrial=true`，由 [BiliGrpcClient](../infra/network-grpc/src/main/java/com/dhs0319/bills/infra/grpc/BiliGrpcClient.kt#L41) 与 [GrpcHeaderBuilder](../infra/network-grpc/src/main/java/com/dhs0319/bills/infra/grpc/GrpcHeaderBuilder.kt#L36)生成请求头。
- HD 身份下，响应中的 `qnPanel` 列出 4K（`120`）和 1080P60（`116`），但 `streamList` 中这两档是 `CONTENT_NOT_SET`，主备媒体地址均为 0；可播档位最高为 1080P（`80`）。
- 同一 HD 登录令牌，仅把 `PlayViewUnite` 的 gRPC 请求头换成普通 Android 客户端身份后，`120` 与 `116` 均返回 DASH 媒体，主备地址非空。
- 因此问题不在画质菜单高亮、默认选档、Media3 解码或 `qn` 请求值，而在服务端按**播放请求使用的客户端身份**下发了不同媒体内容。
- HD 身份的 `/x/v2/account/mine` 返回 `vip.status=0`，但同一令牌的普通 Android 取流身份仍能返回 4K；不能仅据此认定账号权益过期。
- [启动初始化](../app/src/main/java/com/dhs0319/bills/AppInitializer.kt#L93-L94)会把“需要4k”开关写回关闭，退出后再次启动也会保持关闭。该行为按现有设计保留；排查或验收前需先按现有流程打开开关，避免把开关状态误归因于登录方式。

### 修复方案

**目标：** 保留扫码和短信的 `HD_LOGIN` 登录、`ANDROID_HD` 会话与现有账号校验，仅让**在线点播**的 `PlayViewUnite` 使用普通 Android 客户端身份。不要切换登录平台，不要修改 `mine` 校验、Cookie 合并、切号隔离或其他业务请求。

1. 在公共 gRPC 层增加**单次请求**的客户端身份选择：
   - 在 `infra/network-grpc` 新增客户端身份枚举，例如 `GrpcClientIdentity { Account, AndroidPhone }`。
   - `BiliGrpcClient.call` 增加默认参数 `clientIdentity = Account`；`GrpcHeaderBuilder.build` 接收同一参数。默认路径仍使用 `session.appProfile`，现有调用不受影响。
   - `AndroidPhone` 映射到 `BiliRestProfile.APP`，只影响 `app-key`、`user-agent`、`x-bili-device-bin`、`x-bili-fawkes-req-bin`、`x-bili-metadata-bin` 等客户端标识与元数据；`mid`、令牌、`legalRegion`、票据、`authorization` 和鉴权失败复核仍来自原会话。
   - 不要为这次请求构造新的 `AuthSession`，不要修改 `AuthStore`。

2. 只修改在线点播调用：
   - 在 [VideoPlayerRepositoryImpl.fetchPlaybackSource](../core/playback/src/main/java/com/dhs0319/bills/core/playback/repository/VideoPlayerRepositoryImpl.kt#L43-L60) 的 `PlayViewUnite` 调用中显式传入普通 Android 身份。
   - 保持 `buildRequest` 的 `qn`、`fnval`、`isNeedTrial` 等业务参数不变；问题不在这些字段。
   - 游客 Web 取流分支与本次修复无关，保持现状。

3. 明确边界：
   - 不修改 [AppInitializer](../app/src/main/java/com/dhs0319/bills/AppInitializer.kt#L93-L94) 的“需要4k”清零逻辑，保持退出后再次启动仍关闭；复现或验收时按现有流程重新打开开关。
   - 不要只改 `qn=120` 或仅设置 `fourk`；HD 身份下即使列出 4K 面板，也可能没有媒体地址。
   - 不要把 HD 登录凭据保存为 `ANDROID`；候选账号的 `mine` 会改用普通 Android 配置，无法确认 HD 登录签发的账号。
   - 不要全局关闭 HD 会话；动态、消息、搜索、心跳、字幕和弹幕继续跟随当前会话。
   - [离线下载取源](../core/download/src/main/java/com/dhs0319/bills/core/download/VideoDownloadRepository.kt#L302-L322)虽然也调用 `PlayViewUnite`，但属于另一条业务链路；本方案默认不覆盖下载。若需下载 4K，应单独决定是否传入同一客户端身份并单独处理。

### 修复要点

- `qnPanel` 只描述可展示画质；播放器只能播放 `streamList` 中带实际媒体地址的流，不能用菜单是否出现“4K”判断修复效果。
- 修复应覆盖扫码和短信两种 HD 登录入口，使用支持 4K 的同一分 P，并在新播放会话中重新取流，避免小窗或缓存复用旧源；按现有设计先确认“需要4k”开关已打开。
- 本地回归应覆盖登录与 gRPC 默认行为；若实现单次身份选择，应补充请求身份映射测试，确保默认路径仍跟随会话、仅在线点播设例外。

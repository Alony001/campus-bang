# 校园帮 · 接口清单

> 基准：REST 风格，JSON 传输。与《数据库设计-01》的表结构和《产品蓝图-01》的功能域一一对应。
>
> **✅ 本文的路径与返回体原样有效（2026-11-30 晚确认）：** 技术路线已改为从零搭建 Spring Boot 3，
> 不再套用脚手架的 `/模块/资源/动作` 风格。`/api/xxx` 与 `{code,message,data}` 直接照本文实现，
> 响应包装用 `R<T>`（`code=0` 成功），形状与本文字段一致。见 `HANDOFF.md` 第 7 节。
>
> **⚠️ 会话失效机制已变更：** 本文「通用约定」与错误码 1002 提到的 `sys_user.token_version`
> **已作废**，不要再加这个字段。改用 Sa-Token 的 `is-concurrent: false`，见 `HANDOFF.md` 第 5 节。

## 一、通用约定

**鉴权**

除标注「公开」的接口外，均需请求头 `Authorization: <token>`（当前 Sa-Token 配置读取裸 token，不加 `Bearer` 前缀）。token 由 Sa-Token 签发与校验，会话失效时返回 1002。（原设计的 `sys_user.token_version` 比对已作废，不要实现。）

**统一响应体**

```json
{ "code": 0, "message": "ok", "data": {} }
```

`code = 0` 为成功，非 0 见错误码表。HTTP 状态码同时置位，便于网关与前端拦截器处理。

`data` 字段**始终存在**（全局 Jackson 配置是 `non_null`，`R.data` 单独标了 `ALWAYS`）。
没有数据时返回 `null`，不会整个字段消失——否则前端分不清「没有数据」和「接口变了」。
例：没有启用广告素材时，`GET /api/ads` 返回 `{"code":0,"message":"ok","data":null}`。

**分页**

请求参数 `page`（从 1 开始）、`size`（默认 10，最大 50）。响应：

```json
{ "list": [], "total": 128, "page": 1, "size": 10 }
```

**时间**：统一 `yyyy-MM-dd HH:mm:ss`，服务端时区 `Asia/Shanghai`。

**错误码**

| code | 含义 | HTTP | 常见触发 |
|---|---|---|---|
| 0 | 成功 | 200 | — |
| 1001 | 参数校验失败 | 400 | 标题为空、字数超限、举报理由不在白名单 |
| 1002 | 未登录或会话失效 | 401 | token 过期、被新登录挤下线（Sa-Token 判定） |
| 1003 | 无权限 | 403 | 非作者改帖、越权读会话、非管理员访问管理端 |
| 1004 | 资源不存在 | 404 | 帖子已删、用户不存在 |
| 1005 | 当前状态不允许该操作 | 200 | 已办结的帖再切状态、重复处置举报 |
| 2001 | 账号已存在 | 409 | 注册时 `userName` 或 `email` 重复 |
| 2002 | 账号或密码错误 | 401 | 登录失败（不区分哪个错） |
| 2003 | 账号被封禁 | 403 | `status = 0` |
| 2004 | 验证码无效或过期 | 200 | 邮箱验证码（V1，当前未启用） |
| 3001 | 内容不合规 | 200 | 命中敏感词（未实现） |
| 3002 | 操作过于频繁 | 200 | 限流（未实现） |
| 4001 | 会话不存在或无权访问 | 403 | 读他人会话 |
| 5000 | 服务器内部错误 | 500 | 未捕获异常 |

> **1005 用 HTTP 200 是刻意的**：它不是「请求错了」，是「请求没问题，但当前状态不允许」，
> 客户端应该刷新数据而不是弹错误提示。其余业务错误都配了真实状态码 ——
> 尤其是 2001／2002／2003 三个账号类错误，早期版本落在 `default` 分支返回 200，
> 只认状态码的客户端会把「账号被封」当成登录成功，2026-12-01 已修正并有单元测试锁住。

**限流**：发帖 5 分钟 3 条、评论 1 分钟 10 条、私信 1 分钟 20 条、发验证码 60 秒 1 条。超限返回 3002。

## 二、接口总表

### 2.1 认证 `/api/auth`

> **实现口径（2026-11-30 定稿，以本表为准）：** 原设计用「校园邮箱 + 验证码」注册，
> 但邮箱验证需要配置 SMTP，换一台机器就跑不通。中间试过邀请码准入，后来判断对课程演示是多余的门槛，
> **最终决定：不设准入控制，填账号、昵称、密码即可注册**。邮箱验证留作 V1。
> 字段名同步改为 `userName` / `nickName`。

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| POST | `/api/auth/register` | 公开 | 注册。body：`userName`、`nickName`、`password`；`email`、`campusDept`、`grade` 可选 | MVP ✅ |
| POST | `/api/auth/login` | 公开 | 登录。body：`userName`、`password`；返回 `token` 与用户摘要 | MVP ✅ |
| POST | `/api/auth/logout` | 登录 | 退出，清除会话（Sa-Token `logout`） | MVP ✅ |
| GET | `/api/auth/me` | 登录 | 当前用户信息（不含密码） | MVP ✅ |
| POST | `/api/auth/email-code` | 公开 | 发送邮箱验证码。body：`email`、`purpose` | V1（需 SMTP） |
| PUT | `/api/auth/password` | 登录 | 改密码。body：`oldPassword`、`newPassword` | V1 |

**登录返回体**

```json
{ "code": 0, "message": "ok",
  "data": { "token": "884fda4e-...", "userId": 1, "userName": "20220101",
            "nickName": "陈默", "role": 0, "authStatus": 2 } }
```

鉴权头：`Authorization: <token>`（不是 `Bearer <token>`，Sa-Token 直接读原值）。

### 2.2 用户 `/api/users`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/users/{id}` | 公开 | 个人主页：昵称、院系、年级、简介、办结数、发布数 | MVP |
| PUT | `/users/me` | 登录 | 改资料：昵称、头像、简介、院系、年级 | MVP |
| PUT | `/users/me/settings` | 登录 | 偏好设置，body：`smartAssist`（bool） | MVP |
| GET | `/users/{id}/posts` | 公开 | 某人的公开帖子，分页 | MVP |

### 2.3 帖子 `/api/posts`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/posts` | 公开 | 列表，参数 `board`、`keyword`、`status`、`page`、`size` | MVP ✅ |
| POST | `/posts` | 登录 | 发布，body：`boardCode`、`category`、`title`、`content`、`coverImage`、`deadline`、`capacity` | MVP ✅ |
| GET | `/posts/{id}` | 公开 | 详情，浏览量自增 | MVP ✅ |
| PUT | `/posts/{id}` | 作者 | 编辑标题、正文、分类、截止、封面；已结束的帖不可编辑 | MVP ✅ |
| DELETE | `/posts/{id}` | 作者／管理员 | 软删除 | MVP ✅ |
| PUT | `/posts/{id}/status?target=2\|3` | 作者 | 办结／撤回。`4` 由定时任务产生，作者传 4 返回 1005 | MVP ✅ |
| GET | `/posts/mine` | 登录 | 我的发布，可按状态过滤 | MVP ✅ |

### 2.4 评论 `/api/posts/{postId}/comments`

> 路径改为挂在帖子下（原来是扁平的 `/comments/{id}`）。好处是评论 id 天然被帖子约束，
> 不会出现「拿 A 帖的评论 id 去删 B 帖」这种越界。已按此实现并测试。

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/posts/{postId}/comments` | 公开 | 评论列表，按时间正序 | MVP ✅ |
| POST | `/api/posts/{postId}/comments` | 登录 | 发评论，body：`content`、`parentId`（可空） | MVP ✅ |
| PUT | `/api/posts/{postId}/comments/{id}` | 仅作者本人 | 改评论，body：`content` | MVP ✅ |
| DELETE | `/api/posts/{postId}/comments/{id}` | 作者／管理员 | 软删除，同时把帖子的 `comment_count` 减一 | MVP ✅ |

### 2.5 私信 `/api/conversations`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/conversations` | 登录 | 会话列表，按最后消息时间倒序，含对方昵称、帖子标题、最后一条、未读数 | MVP ✅ |
| POST | `/conversations` | 登录 | 发起会话，body：`postId`（可空）、`targetUserId`；已存在则返回原会话（幂等，靠唯一键） | MVP ✅ |
| GET | `/conversations/{id}/messages` | 参与方 | 消息列表，按时间正序；类型 2 过期后正文替换为「（联系方式已过期）」 | MVP ✅ |
| POST | `/conversations/{id}/messages` | 参与方 | 发消息，body：`content`、`type`（1 文本／2 临时联系方式）、`ttlHours`（类型 2 默认 24） | MVP ✅ |
| PUT | `/conversations/{id}/read` | 参与方 | 标记已读 | MVP ✅ |
| GET | `/conversations/unread-count` | 登录 | 总未读数，用于红点 | V1 |

> **权限是硬边界：** 非参与方读会话返回 `4001`，**管理员也没有豁免**。实测：林小雨与 admin 读陈默和赵一鸣的会话，都是 4001；admin 的会话列表为空。
> 会话唯一性由数据库唯一键 `(post_key, user_a_id, user_b_id)` 保证，`user_a_id` 取两人中较小者。

### 2.6 解析 `/api/parse`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| POST | `/parse/preview` | 登录 | 解析文本，返回建议板块、槽位、命中数与一句摘要。**不落库**，发帖页边输边调 | MVP ✅ |
| POST | `/parse/query` | 公开 | 解析搜索语句，返回建议的查询条件 | V1 |

> 发帖时后端会自动跑一遍解析：槽位写 `b_post.parsed_tags`、摘要写 `parsed_summary`、同时记一条 `b_parse_log`。
> 解析失败**不影响发帖**（整体 try-catch，只记一条 status=3 的失败日志）。

### 2.7 上传 `/api/upload`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| POST | `/api/upload/image` | 登录 | 单图上传，`multipart/form-data`，字段名 `file`；限 jpg／png／webp／gif，**5MB**；返回 `{url, size, type}` | MVP ✅ |

> **安全约束（都实测过）：**
> 1. 文件名不用用户传的，一律 `UUID + 从内容类型推出的扩展名`，防路径穿越
> 2. 不只看 `Content-Type`，还校验文件头（JPEG `FF D8 FF`、PNG `89 50 4E 47`、GIF `GIF8`、WEBP `RIFF....WEBP`）——把文本改名成 `.png` 会被拒，返回「这个文件不像图片」
> 3. 大小在应用层再判一次；Spring 的 `multipart.max-file-size` 是第一道，超限由全局异常处理转成 `1001 图片不能超过 5MB`（否则会是 500）
>
> 存盘路径 `./upload/yyyyMM/uuid.ext`，通过 `/upload/**` 静态映射直接访问。
> 原先写 2MB，实测手机照片常见 3-5MB，放宽到 5MB。

### 2.8 元数据 `/api/meta`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/meta/boards` | 公开 | 板块与各板块的分类选项 | MVP |
| GET | `/meta/schools` | 公开 | 学校列表（注册下拉用） | MVP |

### 2.9 统计 `/api/stats`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/stats/me/overview` | 登录 | 我的数据：浏览、评论、私信、办结、响应时长 | V1 |
| GET | `/stats/admin/overview` | 管理员 | 指标卡 + 趋势 + 漏斗，参数 `range=7d\|30d` | V1 |
| GET | `/stats/admin/boards` | 管理员 | 板块健康度：办结率、平均响应时长 | V1 |

### 2.10 管理 `/api/admin`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/admin/logs` | 管理员 | 操作日志查询，参数 `title`（模块名模糊）、`page`、`size`。非管理员返回 403 / `1003` | MVP ✅ |
| GET | `/admin/schools` | 管理员 | 学校列表与课表同步策略 | V1 |
| PUT | `/admin/schools/{id}/timetable-policy` | 管理员 | 切换课表同步级别，body：`level`、`authorizedBy`、`evidenceRef` | V1 |

### 2.11 扩展（V1 起）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST／DELETE | `/posts/{id}/favorite` | 收藏与取消 |
| GET | `/favorites` | 我的收藏 |
| POST | `/posts/{id}/join` | 组队报名 |
| DELETE | `/posts/{id}/join` | 取消报名 |
| GET | `/timetable` | 我的课表（按周） |
| POST | `/timetable/sync` | 绑定教务并一次性同步 |
| DELETE | `/timetable/binding` | 解绑并清除数据 |
| POST | `/reports` | 举报 |
| GET | `/admin/reports` | 举报队列 |
| PUT | `/admin/reports/{id}` | 处置举报 |

> 上表是**设计阶段的草案**，实际实现改成了下面 2.12—2.16 五节，路径与入参都不一样。
> 两处刻意的偏离：
> ① `POST /timetable/sync` **没有实现**，也不会有 —— 见《合规说明》1.1；
> ② 管理端接口统一收到 `/api/.../admin/...` 下，不再用裸 `/admin/...`，避免与静态资源路径混淆。

## 二·续、已实现的新增接口（2026-12-01）

以下五节全部**已实现并有联测覆盖**，与前面 2.1—2.10 同级。

### 2.12 收藏 `/api/posts`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| POST | `/api/posts/{id}/favorite` | 登录 | 切换收藏。返回 `{favorited, count}`；并发双击由唯一键兜底，计数不会多加 | V1 ✅ |
| GET | `/api/posts/{id}/favorite` | 登录 | 当前用户是否已收藏，返回布尔 | V1 ✅ |
| GET | `/api/posts/favorites` | 登录 | 我的收藏，分页。按收藏时间倒序，帖子被删的不出现 | V1 ✅ |

### 2.13 工具 `/api/tools`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/tools/calendar` | 登录 | 校历：`termStart`、`totalWeeks`、`currentWeek`、`inTerm`、`weekday`、`parity`（odd／even） | V1 ✅ |
| GET | `/api/tools/timetable` | 登录 | 我的课表全部条目，可传 `weekday` 筛 | V1 ✅ |
| GET | `/api/tools/timetable/week` | 登录 | 一周视图：`week`、`currentWeek`、`totalWeeks`、`list`。单双周在服务端过滤 | V1 ✅ |
| GET | `/api/tools/timetable/sync-status` | 登录 | 同步能力状态。**`canSync` 恒为 false**，`message` 说明原因 | V1 ✅ |
| GET | `/api/tools/timetable/template` | 登录 | CSV 模板，`text/csv` | V1 ✅ |
| POST | `/api/tools/timetable` | 登录 | 新增一节课。同格重复返回 1001 | V1 ✅ |
| PUT | `/api/tools/timetable/{id}` | 作者 | 改一节课 | V1 ✅ |
| DELETE | `/api/tools/timetable/{id}` | 作者 | 删一节课（软删除） | V1 ✅ |
| POST | `/api/tools/timetable/import` | 登录 | CSV 导入。body：`csv`、`mode`（`replace` 默认／`append`）。返回 `inserted`／`skipped`／`removed`／`failed`／`errors` | V1 ✅ |
| GET | `/api/tools/admin/policies` | 管理员 | 准入开关列表 | V1 ✅ |
| PUT | `/api/tools/admin/policies/{id}` | 管理员 | 切换级别。`id=0` 表示新建；L1 必须带 `grantParty` 与 `grantedAt` | V1 ✅ |
| GET | `/api/tools/deadlines` | 登录 | DDL 列表，可传 `done`。每项带 `remainHours`、`overdue`（服务端算） | V1 ✅ |
| GET | `/api/tools/deadlines/upcoming` | 登录 | 首页倒计时，参数 `limit`（默认 3，上限 20） | V1 ✅ |
| POST | `/api/tools/deadlines` | 登录 | 新增 | V1 ✅ |
| PUT | `/api/tools/deadlines/{id}` | 作者 | 修改 | V1 ✅ |
| PUT | `/api/tools/deadlines/{id}/done` | 作者 | 完成切换，参数 `done` | V1 ✅ |
| DELETE | `/api/tools/deadlines/{id}` | 作者 | 删除 | V1 ✅ |
| GET | `/api/tools/rooms` | 登录 | 空教室聚合。参数 `weekday`、`building`；每项带 `idleVotes`／`busyVotes`／`status`／`confidence`／`myVote` | V2 ✅ |
| GET | `/api/tools/rooms/buildings` | 登录 | 已出现过的楼名，给输入提示 | V2 ✅ |
| POST | `/api/tools/rooms/report` | 登录 | 上报。一人一格一天一票；未来日期与 7 天前返回 1001 | V2 ✅ |

### 2.14 治理 `/api/reports`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| POST | `/api/reports` | 登录 | 举报。body：`targetType`（post／comment／user）、`targetId`、`reasonCode`、`detail`。举报自己 1001，重复举报 1001 | V1 ✅ |
| GET | `/api/reports/mine` | 登录 | 我提交过的举报 | V1 ✅ |
| GET | `/api/reports/admin` | 管理员 | 审核队列。参数 `status`、`page`、`size`；每项带 `targetTitle`、`reporterNick`、`severity` | V1 ✅ |
| PUT | `/api/reports/admin/{id}/handle` | 管理员 | 处置。body：`action`（0 驳回／1 删内容／2 封禁／3 删并封）、`note`。重复处置 1005 | V1 ✅ |
| GET | `/api/reports/admin/pending-count` | 管理员 | 待处理数量，给导航红点 | V1 ✅ |
| PUT | `/api/admin/users/{id}/status` | 管理员 | 封禁／解封，参数 `status`（0／1）。封管理员返回 1003 | V1 ✅ |

### 2.15 洞察 `/api/stats`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/stats/author` | 登录 | 作者面板：`cards[4]`、`doneRate`、`avgResponseHours`（中位数）、`calendar[]`、`topPosts[]`、`updatedAt` | V1 ✅ |
| GET | `/api/stats/workbench` | 登录 | 学生工作台：`myPosts`、`unreadMessages`、`newReplies`、`pendingReports`、`favorites[]`、`credit` | V1 ✅ |
| GET | `/api/stats/admin` | 管理员 | 管理员看板。参数 `days`（夹在 7—30）：`cards[4]`、`trend[]`、`funnel[4]`、`boards[]`、`heatmap[]`、`staleNoReply[]`、`pendingReports[]`、`updatedAt` | V1 ✅ |
| POST | `/api/stats/admin/snapshot` | 管理员 | 手动补算某天快照，参数 `date`（只接受今天以前） | V1 ✅ |

> 三个面板是三个接口，不合并成「万能图表接口」——它们回答的问题完全不同，
> 合并只会得到一个参数越来越多的怪物。缓存 5 分钟，`updatedAt` 表示「这批数据什么时候算的」。

### 2.16 商业位 `/api/ads`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/ads?position=` | **公开** | 取一条可投放素材。没有启用素材时 `data` 为 `null`（字段仍在，不省略） | V2 ✅ |
| POST | `/api/ads/{id}/impression` | **公开** | 曝光计数 +1（CPM） | V2 ✅ |
| POST | `/api/ads/{id}/click` | **公开** | 点击计数 +1（CPC） | V2 ✅ |
| GET | `/api/ads/admin` | 管理员 | 素材列表 | V2 ✅ |
| POST | `/api/ads/admin` | 管理员 | 新建素材，**默认 `enabled=0`** | V2 ✅ |
| PUT | `/api/ads/admin/{id}` | 管理员 | 修改素材 | V2 ✅ |
| PUT | `/api/ads/admin/{id}/enabled` | 管理员 | 开关，参数 `enabled` | V2 ✅ |
| DELETE | `/api/ads/admin/{id}` | 管理员 | 删除素材 | V2 ✅ |
| GET | `/api/ads/admin/enabled-count` | 管理员 | 当前启用数量，用于证明「默认关闭」 | V2 ✅ |

> 取素材与计数对游客开放（`@SaIgnore`）—— 广告本来就要给未登录的人看。
> 品类黑名单在服务层强制校验，命中直接 1001，不因为出价高而放宽。

### 2.17 组队报名 `/api/posts`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| POST | `/api/posts/{id}/join` | 登录 | 报名。返回 `joinedCount`／`capacity`／`closed`。满员时自动把帖子置为已办结 | V1 ✅ |
| DELETE | `/api/posts/{id}/join` | 登录 | 取消报名。**满员关闭后返回 1005**（终态不可回退） | V1 ✅ |
| GET | `/api/posts/{id}/joins` | 登录 | 报名名单，带昵称 | V1 ✅ |
| GET | `/api/posts/joined` | 登录 | 我报名的帖子，分页 | V1 ✅ |

拒绝情形：报自己的名 1005、没有人数上限 1005、帖子已结束 1005、名额满 1005、重复报名 1005。

### 2.18 站内通知 `/api/notifications`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/notifications` | 登录 | 列表，参数 `unreadOnly`、`page`、`size`。未读在前 | V1 ✅ |
| GET | `/api/notifications/unread-count` | 登录 | 未读数，给 Tab 上的数字 | V1 ✅ |
| PUT | `/api/notifications/{id}/read` | 本人 | 标已读。别人的通知返回 1004（更新条件带 user_id） | V1 ✅ |
| PUT | `/api/notifications/read-all` | 登录 | 全部已读，返回影响条数 | V1 ✅ |

通知由三个动作产生：有人评论／回复、举报被处置、有人报名你的组队。**自己操作自己不产生通知。**

### 2.19 补充：查询解析、相似帖、教务同步

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/parse/query?q=` | **公开** | P3 查询解析。返回 `keyword`／`maxPrice`／`location`／`board`／`slots`。只跑本地规则，不读用户数据 | V1 ✅ |
| GET | `/api/posts/{id}/similar` | **公开** | P4 相似帖，参数 `limit`（默认 5，上限 10）。同板块、近 30 天、进行中，按同分类 + 标题共现词打分 | V1 ✅ |
| POST | `/api/tools/timetable/sync` | 登录 | 一次性同步课表。**双闸**：开关 L1（否则 1003）+ 有可用适配器（否则 1005）。body：`userName`、`password`、`adapterCode`（可选）。密码用完即弃 | V1 ✅ |
| DELETE | `/api/tools/timetable/sync` | 登录 | 解绑并清除已同步的课（`source=3`），手工与 CSV 的保留 | V1 ✅ |

`GET /api/posts` 新增可选参数 `maxPrice`：查 `parsed_tags->>'price'`，用于 P3 的价格上限筛选。

### 2.20 举报申诉 `/api/reports`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| POST | `/api/reports/{id}/appeal` | 被处置人 | 提交申诉。body：`reason`（10—500 字）。一人一案一次（重复 1001），非被处置人 1003 | V1 ✅ |
| GET | `/api/reports/penalties` | 登录 | 我受到的处置 + 申诉状态。不返回举报人是谁 | V1 ✅ |
| GET | `/api/reports/admin/appeals` | 管理员 | 复核队列，参数 `status`、`page`、`size`，带申诉人昵称与原处置 | V1 ✅ |
| PUT | `/api/reports/admin/appeals/{id}/review` | 管理员 | 复核。body：`decision`（1 维持／2 撤销）、`note`（必填）。**原处置人复核返回 1003** | V1 ✅ |

撤销（decision=2）不只是改状态：内容会从软删除恢复、账号会解封。
`PUT /api/admin/users/{id}/role?role=0|1` 用于「换一名管理员」——只有一名管理员时申诉流程走不完，
所以补了改角色接口（改完需重新登录才生效，角色缓存在会话里）。

### 2.21 关系：关注 / 通讯录 / 黑名单

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/users/{id}` | 登录 | 个人主页：昵称、院系、简介、办结数、关注/粉丝数、是否已关注/已拉黑/好友状态。**不返回邮箱与学号** | V2 ✅ |
| POST | `/api/users/{id}/follow` | 登录 | 关注。已关注幂等；关注自己 1001；被对方拉黑 1005 | V2 ✅ |
| DELETE | `/api/users/{id}/follow` | 登录 | 取消关注 | V2 ✅ |
| POST | `/api/users/{id}/block` | 登录 | 拉黑 | V2 ✅ |
| DELETE | `/api/users/{id}/block` | 登录 | 解除拉黑 | V2 ✅ |
| GET | `/api/relations/following` | 登录 | 我关注的人 | V2 ✅ |
| GET | `/api/relations/followers` | 登录 | 我的粉丝 | V2 ✅ |
| GET | `/api/contacts` | 登录 | 通讯录（已通过，双向合并、按人去重） | V2 ✅ |
| GET | `/api/contacts/requests` | 登录 | 别人申请我的，待处理 | V2 ✅ |
| POST | `/api/contacts` | 登录 | 申请加好友。body：`targetId`、`remark`（≤30）。反向申请自动通过；已是好友 1001 | V2 ✅ |
| PUT | `/api/contacts/{id}/accept` | 接收方 | 通过 | V2 ✅ |
| PUT | `/api/contacts/{id}/reject` | 接收方 | 拒绝 | V2 ✅ |
| PUT | `/api/contacts/{id}/remark` | 发起方 | 改备注（非发起方 1003） | V2 ✅ |
| DELETE | `/api/contacts/{id}` | 任一方 | 删除好友 | V2 ✅ |

**关注流**：`GET /api/posts?feed=following` 只返回我关注的人发的帖，游客访问返回 1002。
**个人主页的帖子**：`GET /api/posts?authorId={id}`。
**黑名单的边界**：只挡私信与关注，不屏蔽帖子 —— 混在一起用户就不知道自己到底屏蔽了什么。

### 2.22 组织 `/api/orgs`

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| GET | `/api/orgs` | 登录 | 组织列表，参数 `type=class|course|club`。带我的成员状态与待审核数 | V2 ✅ |
| GET | `/api/orgs/mine` | 登录 | 我加入的组织（含待审核） | V2 ✅ |
| GET | `/api/orgs/{id}` | 登录 | 详情：负责人、成员数、我的角色与状态 | V2 ✅ |
| POST | `/api/orgs` | 登录 | 创建。创建人自动成为负责人成员。同类型重名 1001 | V2 ✅ |
| PUT | `/api/orgs/{id}` | 负责人 | 改资料。非负责人 1003 | V2 ✅ |
| POST | `/api/orgs/{id}/join` | 登录 | 加入。`joinType=1` 返回 `pending=true`，不计入成员数 | V2 ✅ |
| DELETE | `/api/orgs/{id}/join` | 成员 | 退出。**负责人不能退自己的组织**（1005） | V2 ✅ |
| GET | `/api/orgs/{id}/members` | 登录 | 成员列表。负责人额外看到待审核的人 | V2 ✅ |
| PUT | `/api/orgs/{id}/members/{userId}` | 负责人 | 审核，参数 `approve=true|false`。拒绝直接删申请，可再申请 | V2 ✅ |

**圈内帖**：`GET /api/posts?orgId={id}`，非成员 1003、游客 1002；
发帖/编辑带 `orgId` 时也要求是成员 —— 否则圈内帖就成了绕过公开审核的通道。

### 2.23 多图与处置公示

| 方法 | 路径 | 权限 | 说明 | 阶段 |
|---|---|---|---|---|
| POST/PUT | `/api/posts` | 登录 | body 新增 `images`（最多 3 个地址，第 4 个 400/1001）与 `orgId`；第一张自动同步成 `coverImage` | V2 ✅ |
| GET | `/api/posts/{id}` | 视圈内 | 详情返回 `images`（最多三张） | V2 ✅ |
| GET | `/api/reports/public` | **公开** | 处置公示列表。只给「判了什么、为什么判」，**不给举报人与被处置人** | V1 ✅ |
| PUT | `/api/reports/admin/{id}/publish` | 管理员 | 公示／取消公示。未处置或驳回的案子 1005 | V1 ✅ |

## 三、关键接口详述

### 3.1 发帖 `POST /api/posts`

```json
{
  "boardCode": "trade",
  "category": "textbook",
  "title": "出《数据结构》第三版",
  "content": "九成新，有少量笔记，20 元，北区宿舍自取",
  "coverImage": null,
  "deadline": "2026-12-05 23:59:59",
  "capacity": null
}
```

服务端校验：标题 2～50 字、正文 1～2000 字；`boardCode` 必须是五个之一；`category` 必须属于该板块；`deadline` 必须晚于当前时间；`capacity` 仅 `team` 板块可填。

`news` 板块不参与状态机，`deadline` 与 `capacity` 忽略。

返回 `postId`。同时异步写 `parse_log`（若经过解析）。

### 3.2 列表 `GET /api/posts`

| 参数 | 类型 | 说明 |
|---|---|---|
| `board` | string | 板块代码，缺省为全部 |
| `category` | string | 板块内分类 |
| `kw` | string | 关键词，匹配标题或正文 |
| `status` | int | 1 还在／2 已解决／3 已取消／4 过期，缺省返回 1 与 4 |
| `sort` | string | `new`（默认）／`deadline`（即将截止） |
| `page` / `size` | int | 分页 |

默认只返回 `is_deleted = 0` 且 `status IN (1,4)` 的帖子——已办结的不进主列表，避免买家误以为还在售。要查已办结需显式传 `status=2`。

### 3.3 私信 `POST /api/conversations`

入参 `targetUserId` 与可选 `postId`。服务端把两个用户 id 排序后写入 `user_a_id`、`user_b_id`，再按唯一键查重：

- 已存在 → 直接返回该会话 `id`，不新建；
- 不存在 → 新建并返回。

**越权规则**：任何读写会话的接口都先校验当前用户是否为 `user_a_id` 或 `user_b_id`，否则返回 1003。管理员不例外。

不能给自己发信，`targetUserId == 当前用户` 返回 1001。

### 3.4 状态切换 `PUT /api/posts/{id}/status?target=2|3`

只允许作者操作，**只接受 `2`（办结）与 `3`（撤回）**。`4`（已过期）由定时任务产生，作者传入返回 1005。
当前已是终态时返回 1005——终态不可回退。切换成功写 `closed_at`。

> 实现备注：`target` 用查询参数而不是请求体，前端调用形如
> `PUT /api/posts/7/status?target=2`。定时任务 `PostExpireJob` 每日 02:00 扫 `deadline < now() AND status = 1`，置为 4。

## 四、页面与接口调用关系（按已实现的 18 个页面）

| 页面 | 主要接口 |
|---|---|
| 首页 `index.html` | `GET /api/posts`（含 `feed=following`）、`GET /api/ads?position=feed`、`GET /api/ads?position=mobile`、`GET /api/ads?position=side` |
| 登录 `login.html` | `POST /api/auth/login`、`POST /api/auth/register` |
| 搜索 `search.html` | `GET /api/posts`（keyword／board／category／status／today／sort／maxPrice）、`GET /api/posts/categories` |
| 详情 `post.html` | `GET /api/posts/{id}`（含 `images`）、`GET /api/posts/{id}/comments`、`POST /api/posts/{id}/comments`、`PUT /api/posts/{id}/status`、`POST /api/posts/{id}/favorite`、`POST /api/posts/{id}/join`、`GET /api/posts/{id}/similar`、`POST /api/reports`、`POST /api/conversations`、`GET /api/ads?position=detail` |
| 发帖 `publish.html` | `POST /api/parse/post`、`POST /api/upload/image`、`POST /api/posts`（含 `images`／`orgId`）、`GET /api/orgs/mine` |
| 消息 `inbox.html` | `GET /api/conversations`、`GET /api/notifications` |
| 聊天 `chat.html` | `GET /api/conversations/{id}/messages`、`POST /api/conversations/{id}/messages` |
| 我的 `mine.html` | `GET /api/auth/me`、`GET /api/posts/mine`、`PUT /api/posts/{id}/status`、`DELETE /api/posts/{id}` |
| 设置 `settings.html` | `GET /api/auth/me`、`PUT /api/auth/profile`、`POST /api/upload/image` |
| 工具 `tools.html` | `GET /api/tools/calendar`、`GET/POST/PUT/DELETE /api/tools/timetable*`、`GET /api/tools/timetable/sync-status`、`/api/tools/deadlines*`、`GET /api/tools/rooms`、`POST /api/tools/rooms/report` |
| 工作台 `workbench.html` | `GET /api/stats/workbench`、`GET /api/reports/penalties`、`POST /api/reports/{id}/appeal` |
| 我的数据 `stats.html` | `GET /api/stats/author` |
| 管理后台 `admin.html` | `GET /api/stats/admin`、`GET /api/reports/admin`、`PUT /api/reports/admin/{id}/handle`、`PUT /api/reports/admin/{id}/publish`、`GET /api/reports/admin/appeals`、`PUT /api/reports/admin/appeals/{id}/review`、`/api/ads/admin*`、`/api/admin/users*` |
| 个人主页 `user.html` | `GET /api/users/{id}`、`POST/DELETE /api/users/{id}/follow`、`POST /api/contacts`、`POST /api/conversations`、`GET /api/posts?authorId=` |
| 关注与通讯录 `relations.html` | `GET /api/relations/following`、`GET /api/relations/followers`、`GET /api/contacts`、`GET /api/contacts/requests`、`PUT /api/contacts/{id}/accept|reject|remark`、`DELETE /api/contacts/{id}` |
| 组织列表 `orgs.html` | `GET /api/orgs`、`GET /api/orgs/mine`、`POST /api/orgs` |
| 组织详情 `org.html` | `GET /api/orgs/{id}`、`GET /api/orgs/{id}/members`、`POST/DELETE /api/orgs/{id}/join`、`PUT /api/orgs/{id}/members/{userId}`、`GET /api/posts?orgId=` |
| 处置公示 `publicity.html` | `GET /api/reports/public`（**公开，无需登录**） |


## 五、与权限矩阵的对应

| 角色 | 可访问接口范围 |
|---|---|
| 游客 | `/auth/register`、`/auth/login`、`GET /posts`、`GET /posts/categories`、`GET /posts/{id}`、`GET /posts/{id}/comments`、`GET /ads`、`POST /ads/{id}/impression`、`POST /ads/{id}/click` |
| 学生 | 游客全部 + 发布、评论、私信、上传、解析、收藏、举报、课表／DDL／空教室、个人设置、我的发布、作者面板、工作台 |
| 作者 | 学生全部 + 对自己帖子的编辑、删除、状态切换 |
| 管理员 | 全部 + 日志查询、看板、准入开关、举报处置与封禁、商业位管理；**不含**读取他人会话内容 |

## 六、阶段划分

| 阶段 | 接口数 | 覆盖 |
|---|---|---|
| MVP（设计） | 28 | 认证、用户、帖子、评论、私信、解析 P1、上传、元数据、日志 |
| V1（设计） | 19 | 收藏、报名、课表、统计、学校策略、举报 |
| 设计合计 | 47 | — |
| **实际实现** | **110** | 见下 |

**110 个接口的分布**：认证 5、帖子 14、评论 4、私信 5、上传 1、解析 2、日志 1、健康检查 1、
工具 22、举报与封禁 7、申诉 4、公示 2、关系 14、组织 9、洞察 4、商业位 9、通知 4。

实际数比设计数多，原因是设计时把「工具」「洞察」「商业位」「通知」「关系」「组织」写成了「V1 起再说」的一句话，
真做起来才发现每个域都要一整套 CRUD + 管理端。**多出来的不是扩张，是把一句话补成可用的东西。**

设计范围中的 MVP 28 个接口对应 7 张表、5 个核心页面；当前实现是 110 个接口、26 张表、18 个页面。

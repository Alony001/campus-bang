# 校园帮 · 交接文档

> **先读 `STATUS.md`（一页纸进度快照），再读本节，最后按需查 `00-设计与文档/`。**
> 写于 2026-11-30，**最近一次更新 2026-12-02**。
> **技术方案在 2026-11-30 晚做过一次变更：从「改老师给的脚手架」改为「从零搭建」。原因见第 5 节第 1 条，不要改回去。**
> 同日晚还废弃了「邀请码准入」，改为无准入注册——见第 5 节。

---

## 00. 三十秒速读（先读这一节）

> 三角色复审与实测证据见 [`三角色体验与质量评估.md`](./05-提交包核验/三角色体验与质量评估.md)。角色变更会撤销旧会话；封禁后的有效旧会话仅用于查处置、申诉与退出。下文旧的部署、角色缓存与验证数字说明保留作历史记录。

**本文第 1—19 节是历史日志，按时间顺序记录「当时做了什么、踩了什么坑」。**
**当前状态以本节 + `STATUS.md` 为准**，历史节里出现的「还剩 13 个页面」「UI 等用户方向」都是当时的事实，不是现在的。

### 现在在哪

| 维度 | 状态 |
|---|---|
| 功能 | **V1、V2 的功能项全部完成**。八个域（身份/内容/关系/工具/治理/解析/洞察/商业位）都有可演示实现 |
| 规模 | **26 张表 · 110 个接口 · 18 个页面 · 148 个 Java 文件** |
| UI | **已重做为设计系统「青玉」**：明暗双主题、token 化、衬线大标题、玻璃层、错峰入场与按压水波 |
| 验证 | Java **242** 项 · 前端回归 **39** 项 · 真实 PG 整链路 **99** 项 · 真实并发 **7** 项，全绿 |
| 交付 | **四份齐全**：可行性报告、源代码、大作业报告、部署说明；提交包核验 0 失败 3 警告，zip 0.68 MB |
| 没做的 | 上线合规三项：图片内容审核（要钱）、隐私政策／用户协议／注销（要文本） |

### 东西都在哪

```
校园帮/
├── README.md                    文档索引 + 当前状态
├── STATUS.md                    一页纸进度快照（先读）
├── HANDOFF.md                   本文
├── 00-设计与文档/                六份设计文档（蓝图/合规/数据库/接口/界面规范/PRD/布局）
├── 01-可行性分析报告/            课程提交物，已定稿，不要改
├── 03-大作业报告/                课程提交物（五部分，已完成）
├── 04-部署说明/                  部署指南（已完成）
├── 05-提交包核验/                核验脚本 + 报告 + dist/校园帮-提交包.zip
└── 02-源代码/
    ├── start-db.bat / start-app.bat
    ├── database/                schema-pg.sql(26表) + seed-pg.sql + 4 个 migration
    └── campus-bang/
        ├── src/main/java/com/campus/bang/
        │   ├── auth/ user/      身份与信用
        │   ├── post/ comment/ favorite/ join/   内容域（含多图 PostImage）
        │   ├── im/ notify/ relation/ org/       关系与组织
        │   ├── report/          治理：举报、处置、申诉
        │   ├── guard/           限流（内存/DB 双后端）、登录锁定、敏感词
        │   ├── parse/           规则解析 P1—P4 + 内容版本乐观锁
        │   ├── tool/ stats/ ad/ 工具、看板、商业位
        │   └── common/          统一返回 R<T>、异常、鉴权、MyBatis 配置
        ├── src/main/resources/
        │   ├── application.yml
        │   └── static/          18 个页面 + assets/{app.css,app.js,chart.js}
        └── src/test/
            ├── java/            242 个单元测试
            └── js/              pg-e2e（99）· pg-concurrency（7）· frontend-regression（39）
```

### 三条不能动的约束
1. **不重跑 `schema-pg.sql`**。它开头是 `DROP TABLE`，对已有数据的库执行等于清库。老库升级只能按
   `migration-v2 → v3 → v4 → v5` 顺序跑增量脚本。
2. **联测脚本只能对测试库跑**。`pg-e2e.test.js` 会注册账号、封禁/解封、提权/降权，对业务库跑会污染数据。
3. **不擅自改可行性分析报告**（`01-可行性分析报告/`，课程提交物，已定稿）。

### 怎么跑、怎么验证

```powershell
# 日常启动：双击 02-源代码\start-db.bat，再双击 02-源代码\start-app.bat，打开 http://localhost:8080
# 演示账号 20220101/123456（学生）、admin/123456（管理员）

# 回归（连独立测试库 campus_bang_test，不碰业务数据）
$env:JAVA_HOME='D:/dev/jdk21/jdk-21.0.13.1+2'
$env:Path="$env:JAVA_HOME/bin;D:\dev\pgsql\pgsql\bin;D:\dev\maven\apache-maven-3.9.16\bin;$env:Path"
$env:PGCLIENTENCODING='UTF8'; $env:PAGER='more'
dropdb -h 127.0.0.1 -U postgres --if-exists campus_bang_test
createdb -h 127.0.0.1 -U postgres campus_bang_test
psql -h 127.0.0.1 -U postgres -d campus_bang_test -f 02-源代码/database/schema-pg.sql
psql -h 127.0.0.1 -U postgres -d campus_bang_test -f 02-源代码/database/seed-pg.sql
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/campus_bang_test'
java -jar 02-源代码/campus-bang/target/campus-bang.jar --server.port=8081
$env:E2E_BASE_URL='http://127.0.0.1:8081'
node 02-源代码/campus-bang/src/test/js/pg-e2e.test.js          # 99 项
# 重启应用（清内存限流），再跑并发
node 02-源代码/campus-bang/src/test/js/pg-concurrency.test.js  # 7 项
node 02-源代码/campus-bang/src/test/js/frontend-regression.test.js  # 39 项
mvn -B -o package                                              # 242 项
```

### 五个坑（都踩过，别再踩）

| 坑 | 表现 | 怎么办 |
|---|---|---|
| 静态资源在 jar 里 | 改了 HTML/CSS 却没变化 | 重新 `mvn package`；调试期可加 `--spring.web.resources.static-locations=file:./src/main/resources/static/` 直接读磁盘 |
| 内存限流不落库 | e2e 跑完再跑并发会被自己人挡住（429/3002） | 两个脚本之间**重启应用**；多实例部署把 `campus.rate-limit.backend` 设成 `db` |
| PowerShell 5.1 中文编码 | `Invoke-RestMethod -Body "中文"` 会变成 `?`，看起来像「功能没生效」 | 用 `[System.Text.Encoding]::UTF8.GetBytes($json)` 发；Node 的 `fetch` 没这问题 |
| 类名撞车 | `.funnel` 同时是搜索按钮和漏斗图容器，图表渲染成 42px 圆点 | 改 CSS 前先 grep 类名；图表容器用 `.funnel-chart` |
| 空配置等于关防护 | 敏感词表读不到 → 空表 → 什么都不拦，且无日志 | 空表退回内置词表 + 启动打日志。**空表不是安全默认值** |

### 下一步（按优先级）

> **2026-12-02 更新：原第 1—4 项已全部完成。** 剩下的是「要钱、要文本」的上线合规，
> 以及提交前的人工替换（班级／姓名／学号、可行性报告文件名）。

1. ~~**部署说明**~~ → `04-部署说明/部署说明.md`（环境、三种场景、建库两条路径、配置项、15 条故障排查、上线前 6 件事）
2. ~~**大作业报告**~~ → `03-大作业报告/大作业报告.md`（五部分，含 29 个缺陷的统计与局限声明）
3. ~~**提交包核验**~~ → `05-提交包核验/`（`check-package.ps1` 只读核验 + `-Build` 打包；0 失败 3 警告）
4. ~~**UI 人工走查**~~ → 18 个页面全部看过（明暗双主题），修掉 2 个 bug（暂时性死区、原生控件主题化）
5. 上线合规剩余项：图片审核（第三方服务）、隐私政策／用户协议／注销账号（要法务文本）
6. **提交前的人工替换**：可行性报告文件名与封面、大作业报告的班级／姓名／学号、数据库默认口令

### 文档地图（谁说了算）

| 想知道 | 看哪 |
|---|---|
| 现在什么状态、下一步 | 本节 + `STATUS.md` |
| 某张表有什么字段 | `数据库设计-01`（与 `schema-pg.sql` 一一对应） |
| 某个接口的路径/参数/错误码 | `接口清单-01` |
| 颜色/字号/动效怎么定 | `界面规范-01` 第 11 节「设计系统」 |
| 某个页面长什么样、什么状态 | `PRD-01` + `布局设计-01` |
| 为什么这么设计、哪条不能改 | `产品蓝图-01` + 本文第 5、6 节 |

---

## 0. 你接手的是什么

一个课程大作业（《Web应用开发》），选题「校园社交系统」，产品名**校园帮**。定位不是内容社区，是**校园事务板**：让同校学生把「需要别人才能办成的事」发出去、被找到、联系上、并标记办结。

交付物：可行性分析报告（已完成）、源代码、大作业报告、部署说明。

**当前状态见上面的第 00 节。** 一句话：功能与 UI 都已完成并验证过，剩下的是交付材料与上线合规。

---

## 1. 阅读顺序

| 顺序 | 文档 | 读它做什么 |
|---|---|---|
| 1 | 本文档 | 全局状态、硬约束、下一步（**先读第 00 节**） |
| 2 | `00-设计与文档/产品蓝图-01-定位与功能架构.md` | 产品边界、八个功能域、不做清单 |
| 3 | `00-设计与文档/数据库设计-01-表结构与ER.md` | 字段级设计（**26 张表，与 `schema-pg.sql` 一一对应**） |
| 4 | `00-设计与文档/接口清单-01-REST接口定义.md` | 接口契约（**110 个接口，`/api/xxx` + `R<T>`**） |
| 5 | `00-设计与文档/界面规范-01-极简原则与术语.md` | 术语表 + **第 11 节设计系统（颜色/字号/动效 token）** |
| 6 | `00-设计与文档/PRD-01-页面与交互.md` | 18 个页面的状态与交互 |
| 7 | `00-设计与文档/布局设计-01-信息架构与页面骨架.md` | 页面骨架与信息架构 |
| 8 | `01-可行性分析报告/` | 已定稿的课程提交物，不要改 |

原型：`02-源代码/prototype/index.html`（历史参考，正式页面在 `static/`，18 个）。

---

## 2. 现状清单（2026-11-30 快照 · 已过时）

> ⚠️ **本节是 2026-11-30 的状态，只作历史对照。当前状态看第 00 节。**
> 当时是 7 张表、8 个页面、27 个类；现在是 26 张表、18 个页面、148 个文件。

**已完成**

- 可行性分析报告（Word，178KB，封面与文件名为占位符 `XX班-XXX-XXXXXXXX`）
- 产品蓝图：八个域（D1 身份／D2 内容／D3 关系／D4 工具／D5 治理／D6 解析／D7 看板／D8 商业位）
- 界面规范：极简三原则、术语对照表、反面清单、三个验证任务
- PRD：七个 MVP 页面的结构、状态、交互、错误文案
- 可点击原型：首页／详情／发帖／收件箱／我的发布
- 数据库设计：字段级设计（原按 MySQL 写，PG 语法见第 6 节）
- 接口清单：47 个接口（**全量设计**）、15 个错误码、页面调用关系——**MVP 只做其中 28 个**，别照 47 个排期
- `02-源代码/database/schema-pg.sql`：**7 张表，PG 语法，自包含，不依赖任何脚手架**
- `02-源代码/database/seed-pg.sql`：演示数据，4 个账号（密码统一 `123456`，哈希已实测）

**已开工（2026-11-30 晚，本机实测）**

- **环境已装在 D 盘**：JDK 21.0.13.1、Maven 3.9.16、PostgreSQL 16.9，路径见第 8 节
- **数据库已建**：`schema-pg.sql` 与 `seed-pg.sql` 在真实 PG 16 上**一把跑通、零报错**，7 张表 + 4 账号 + 6 帖 + 4 评论已就位
- **工程已跑通**：`02-源代码/campus-bang`，27 个类，`mvn package` 通过，`java -jar` 起在 8080
- **已实现并实测**：`/api/ping`、注册、登录、退出、`me`、帖子分页／详情／新增／修改／删除／改状态／我的发布、评论列表／新增／修改／删除（计数联动）
- **前端 8 个页面已上线**（原生 HTML/CSS/JS，无构建步骤）。布局按 `布局设计-01` 重做过一轮：
  - `index.html` 广场：搜索入口＋3×2 分类宫格＋「快到期」横滑＋信息流
  - `search.html` 找一找：关键词＋只看还在的／只看今天／最新优先
  - `post.html` 详情：楼中楼评论、吸底输入条、作者可办结/撤回/删除、非作者显示「联系他」
  - `publish.html` 发帖：顶部「取消／发一条／发布」、自动猜分类可改
  - `mine.html` 我的：个人信息卡＋按状态筛选＋就地办结
  - `inbox.html` 消息：会话列表（对方昵称、帖子标题、最后一条、未读红点）
  - `chat.html` 聊天：左右气泡、过期消息灰色虚线、临时联系方式开关、5 秒轮询
  - `login.html` 登录/注册
  - 全局：底部 Tab（广场／消息／我的）＋悬浮「+」
- **前端已验证**：游客可浏览、未登录访问发帖/消息/我的会跳登录并带回跳地址、492px 与 640px 布局均正常、卡片时间与截止时间显示正确
- **已验证的边界**：游客可浏览首页／详情／评论（200），写操作仍需登录（401）；首页默认不显示已办结（返回 5 条而非 6 条）；越权改帖／改评论返回 `1003`；作者传 `target=4` 返回 `1005`（过期只能由定时任务产生）；终态回退返回 `1005`；同账号二次登录旧 token 变 `401/1002`；评论增删与帖子 `comment_count` 双向联动
- **错误码已与 `接口清单` 对齐**：资源不存在 `1004`、状态不允许 `1005`
- **定时任务**：`PostExpireJob` 每日 02:00 扫过期帖置为 4（代码已写，cron 未到点，尚未实际触发验证）
- 启动脚本：`02-源代码/start-db.bat`、`02-源代码/start-app.bat`

**私信已完成（2026-11-30 深夜）**

- `b_im_conversation` / `b_im_message` 落地：发起会话幂等（唯一键 `(post_key, user_a_id, user_b_id)`）、会话列表带对方昵称/帖子标题/未读数、发消息、标记已读
- **越权已实测**：第三人读会话返回 `4001`，**管理员同样 4001、会话列表为空**；未登录返回 `1002`
- **临时联系方式**：`type=2` 发消息自动带 `expire_at`（默认 24 小时），到期后正文替换为「（联系方式已过期）」，会话列表摘要同样隐藏
- 前端：`inbox.html` 会话列表（未读红点）、`chat.html` 聊天页（气泡分左右、过期消息灰色虚线、临时联系方式开关）、详情页新增「联系他」

**规则解析 + 操作日志已完成（2026-11-30 深夜）**

- **规则解析**（D6）：`RuleEngine` 纯正则抽槽位（价格／版次／地点／时间／物品／成色）＋猜板块，`ParseService` 回填 `b_post.parsed_tags` 与 `parsed_summary`，并记 `b_parse_log`（命中规则、命中数、耗时、状态）。发帖页边输边调 `/api/parse/preview`，详情页把槽位显示成小标签
- **解析失败不影响发帖**：整体 try-catch，失败只记一条 `status=3` 的日志
- **操作日志**（课程加分项）：自定义 `@Log` 注解 + AOP 写 `sys_oper_log`，记录方法、URL、IP、参数、结果、耗时状态；**密码／验证码／token 自动打码成 `***`**；私信接口刻意不加注解（产品承诺不记私信正文）
- **管理员可查**：`GET /api/admin/logs`，非管理员 403

**上传已完成（2026-11-30 深夜）**

- `POST /api/upload/image`：multipart 单图，jpg／png／webp／gif，上限 5MB
- 存 `./upload/yyyyMM/uuid.ext`，通过 `/upload/**` 静态映射访问
- **三重校验**：文件名不用用户传的（UUID + 内容类型推扩展名，防穿越）、校验文件头（文本改名成 .png 会被拒）、应用层再判大小
- 发帖页「更多」里可传封面并预览，详情页按 `max-height:320px + object-fit:cover` 显示

**D4 工具 / D5 治理 / D7 洞察 / D8 商业位已完成（2026-12-01，详见第 15 节）**

- 表 7 → **15 张**，接口 26 → **68 个**，页面 9 → **13 个**
- 测试：Java 59 → **152**，前端 19 → **31**，真实 PG 联测 49 → **76**，并发 5 → **7**
- 课表（CSV + 手动）、DDL 提醒、校历、空教室众包、举报与审核后台、三套看板、商业位（默认关闭）
- **教务自动同步没有实现，也不打算用爬虫实现** —— 见第 15 节与《合规说明》1.1

**未开始**

- 部署说明、大作业报告、打包提交（按用户要求留到最后）
- UI 视觉（**已于 2026-12-02 完成**，见第 19 节；当时是待办）
- 组队报名、解析 P2/P3/P4、关注／通讯录／组织／多图、站内通知、举报申诉

---

## 3. 硬约束（不要推翻）

### 3.1 产品约束

1. **不做内容社区。** 不做匿名广场、不做推荐信息流、不做自由建群、不做 IM 即时通讯。理由写在产品蓝图第二节和 D3。
2. **核心是「办结」。** 帖子有四态：进行中／已办结／已撤回／已过期，终态不可回退。这是与所有竞品的唯一差异，不能简化成布尔值。
3. **私信管理员也读不到。** 权限矩阵里明确写了。这是可以当场演示的边界。
4. **界面必须极简。** 首页只有四层：搜索框 → 分类胶囊 → 卡片流 → 悬浮「+」。不放 banner、公告条、排序器、看板。术语一律按 `界面规范` 第四节替换（「检索」→「找一找」，「已办结」→「已解决」）。
5. **没做的功能不要留按钮。** 点了没反应比没有按钮更伤。

### 3.2 范围约束（范围已冻结）

| 阶段 | 承诺程度 | 内容 |
|---|---|---|
| **MVP** | **必须交付** | 认证、用户、帖子、评论、私信、解析 P1、上传、元数据、日志；28 接口、7 张表、5 核心页面 |
| V1 | 时间允许最多三项 | 收藏、举报审核、作者看板 |
| V2 | 只留设计，不承诺 | 关注、组织、空教室、多图、热力图 |

**不要扩大范围。** 一个人一学期约 160 小时，全做完不现实。

### 3.3 课程硬要求（不可协商）

- 响应式，适配 PC 与移动端（所以不做纯小程序）
- 必做：注册／登录／退出、密码加密存储、重复登录处理
- 至少 3 张表、完整 CRUD、ER 图与字段说明表
- 每模块至少两项动态交互
- 后端用 Java、Node、PHP、ASP.NET 之一
- 建库建表脚本 + 初始测试数据
- 源码包 ≤ 10MB（剔除 `target/`、`node_modules/`、`.idea/`）

---

## 4. 技术栈（已定，不要再换）

**从零搭建的单模块 Maven 工程**，不引用老师给的任何脚手架代码。

| 项 | 选型 | 说明 |
|---|---|---|
| JDK | **21** | 编译目标 21，`maven.compiler.release=21` |
| 框架 | **Spring Boot 3.5.16** | `spring-boot-starter-web` + `validation` |
| ORM | **MyBatis-Plus 3.5.16** | 必须用 `mybatis-plus-spring-boot3-starter`（Boot 3 专用）；分页另需 `mybatis-plus-jsqlparser` |
| 鉴权 | **Sa-Token 1.45.0** | `sa-token-spring-boot3-starter`，**不要 Spring Security** |
| 密码 | `spring-security-crypto` 6.5.11 | 只引这一个 jar 用 `BCryptPasswordEncoder`，**不要引 security starter** |
| 数据库 | **PostgreSQL 16** | 库名 `kid_food_record`，`127.0.0.1:5432`，`postgres/postgres` |
| 缓存 | **不装 Redis** | Sa-Token 默认内存会话，单实例演示够用；验证码存内存 Map |
| 端口 | **8080** | 前端页面放 `static/`，同源，没有跨域问题 |
| 构建 | Maven 3.8+ | 单模块，`mvn clean package` 出 jar |

**为什么不要 Redis：** 课程不考，多一个安装步骤就多一处「别人按文档跑不通」的可能。Sa-Token 的 `is-concurrent: false` 在内存模式下同样生效。将来要加，换 `sa-token-redis-jackson` 依赖即可，业务代码不用动。

**依赖（照抄，artifactId 别改）**

```xml
<parent>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-parent</artifactId>
  <version>3.5.16</version>
</parent>

<properties>
  <java.version>21</java.version>
  <mybatis-plus.version>3.5.16</mybatis-plus.version>
  <sa-token.version>1.45.0</sa-token.version>
</properties>

<dependencies>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-validation</artifactId></dependency>

  <!-- ⚠️ 必须是 spring-boot3 这个 artifactId -->
  <dependency>
    <groupId>com.baomidou</groupId>
    <artifactId>mybatis-plus-spring-boot3-starter</artifactId>
    <version>${mybatis-plus.version}</version>
  </dependency>
  <!-- ⚠️ 3.5.9 起分页插件被拆到这里，不加 PaginationInnerInterceptor 启动就报 ClassNotFound -->
  <dependency>
    <groupId>com.baomidou</groupId>
    <artifactId>mybatis-plus-jsqlparser</artifactId>
    <version>${mybatis-plus.version}</version>
  </dependency>

  <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId><scope>runtime</scope></dependency>

  <dependency>
    <groupId>cn.dev33</groupId>
    <artifactId>sa-token-spring-boot3-starter</artifactId>
    <version>${sa-token.version}</version>
  </dependency>

  <!-- 只用 BCrypt，不要引 spring-boot-starter-security -->
  <dependency>
    <groupId>org.springframework.security</groupId>
    <artifactId>spring-security-crypto</artifactId>
    <version>6.5.11</version>
  </dependency>

  <dependency><groupId>org.projectlombok</groupId><artifactId>lombok</artifactId><optional>true</optional></dependency>
</dependencies>
```

`mybatis-plus-spring-boot3-starter` 引成 `mybatis-plus-boot-starter` 是最常见的一处翻车，启动会报 `factoryBeanObjectType` 之类，别踩。

**工程结构**

```
02-源代码/campus-bang/                 Maven 根
├── pom.xml
└── src/main/
    ├── java/com/campus/bang/
    │   ├── CampusBangApplication.java
    │   ├── common/       R / PageResult / BizException / GlobalExceptionHandler
    │   │                 SaTokenConfig / MybatisPlusConfig / WebConfig
    │   ├── auth/         AuthController / AuthService / CodeStore
    │   │                 dto/LoginBody / dto/RegisterBody
    │   ├── user/         User / UserMapper / UserService
    │   ├── post/         Post / PostMapper / PostService / PostController
    │   │                 dto/PostBo / vo/PostVo
    │   ├── comment/      Comment / CommentMapper / CommentService / CommentController
    │   ├── im/           Conversation / Message + Mapper/Service/Controller
    │   ├── parse/        ParseController / ParseService / RuleEngine
    │   ├── upload/       UploadController
    │   └── log/          @Log / LogAspect / OperLog / OperLogMapper
    └── resources/
        ├── application.yml
        └── static/       前端页面（index.html / detail.html / publish.html / inbox.html / mine.html）
```

**代码规范（照抄，不要自创）**

| 项 | 约定 |
|---|---|
| 控制器 | `@RestController` + `@RequestMapping("/api/xxx")` |
| 返回体 | 统一 `R<T>`：`{code, message, data}`，成功 `code=0` |
| 分页 | 入参 `page` / `size`，出参 `PageResult<T>`：`{list, total, page, size}` |
| 分层 | controller → `XxxService` → `XxxMapper`（继承 `BaseMapper<T>`）→ `domain`（实体 + `dto` + `vo`） |
| 主键 | `id`，`@TableId(type = IdType.AUTO)`，库里是 `GENERATED BY DEFAULT AS IDENTITY` |
| 时间 | 实体用 `LocalDateTime`，库用 `timestamp`，由 `MetaObjectHandler` 自动填 `createTime` / `updateTime` |
| 软删除 | `@TableLogic` 标在 `isDeleted`，值为 1 已删 |
| 异常 | 业务异常抛 `BizException(code, message)`，`GlobalExceptionHandler` 统一转 `R` |

---

## 5. 已定决策（不要重新讨论）

| 决策 | 结论 | 理由 |
|---|---|---|
| **技术路线** | **从零搭建，不用脚手架** | 见下方长注，这条最重要 |
| 数据表 | **7 张全自建**（含 `sys_user`），不 ALTER 别人的表 | 每张表都能在报告里讲清楚；ER 图干净 |
| 多租户 | **不做**，表里没有 `tenant_id` | 单校场景无业务意义；少一列少一处坑 |
| 缓存 | **不装 Redis** | 单实例演示，内存会话够用；少一个安装项 |
| 接口风格 | **`/api/xxx` REST**，按 `接口清单` 原样实现 | 设计文档本来就是这么写的，不用再翻译 |
| 重复登录 | Sa-Token `is-concurrent: false` | 新登录挤掉旧登录，满足课程「重复登录处理」；**不要自建 `token_version` 字段** |
| 密码 | BCrypt（`BCryptPasswordEncoder`） | 课程明确要求加密存储 |
| 前端 | 原生 HTML + CSS + JS，改造现有原型 | 课程只要求基础三件套 + 一处 AJAX；不引 Vue 省构建步骤 |
| AI | 不接模型，只做本地规则解析 | 无预算、无部署条件；规则引擎 + 词表 |
| 课表同步 | **本期暂缓，连表都不建** | 爬虫适配一周以上，换来的只是少填 12 个格子 |

> **为什么不用老师给的脚手架（whoami-plus 5.6.1）——这段别跳过。**
>
> 一开始的计划是在它上面改，理由是「省环境配置、已验证能跑」。2026-11-30 晚核查后推翻，三个事实：
>
> 1. **授权码不是问题，但它有别的硬伤。** `whoami-system/pom.xml` 里 `whoami-common-license` 依赖被 `<!-- 需要授权控制时开启 -->` 注释掉了，`WhoamiPlus.java` 的 `ClientLicenseModuleValidator.check()` 也是注释。也就是说这套框架**默认不校验授权**，占位符不填照样跑。
> 2. **`ip2region_v4.xdb` 是 10.4 MB，且删不掉。** `RegionUtils` 静态块里 `catch (Exception e) { throw ServiceException.of(...) }` 是**抛出**不是降级，缺文件就类初始化失败。课程源码包上限正好 10MB，这个二进制文件单独就顶满了。
> 3. **省时优势归零。** 「省 30 小时」省的是人写代码的时间；现在代码由 AI 写，这个收益基本不存在，而框架的摩擦（37 个 common 模块、API 全链路加密、字段权限、多租户、snail-job）一样不少。
>
> 另外还有两个副作用好处：接口路径不用再从 `/api/xxx` 翻译成 `/bbs/post/xxx`（第 7 节不再需要映射表）；报告里「关键代码说明」写得出来，不用解释「这部分是框架自带的」。

---

## 6. 数据库（2026-11-30 快照 · 表清单已过时）

> ⚠️ **当前是 26 张表**，权威清单在 `数据库设计-01-表结构与ER.md`；
> 本节 6.2 的表清单只保留 2026-11-30 的 7 张，作历史对照。执行顺序仍然成立：
> 空库跑 `schema-pg.sql` + `seed-pg.sql`；已有数据的库只跑 `migration-v2 → v5`。

### 6.1 结论

- 目标库 **PostgreSQL 16**，脚本 `02-源代码/database/schema-pg.sql`，**26 张表，自包含**
- 空库执行顺序：`schema-pg.sql` → `seed-pg.sql`，两条命令，没有前置依赖
- 已有数据的库：**不要**重跑 `schema-pg.sql`（开头是 DROP），只按序跑四个 `migration-vN`
- 旧的 `schema.sql` / `seed.sql` 是 **MySQL 版**，只作字段设计参考，**不要执行**
- 表里**没有** `tenant_id`、没有 `create_dept`

### 6.2 表清单（2026-11-30 的 7 张，作历史对照）

| 表 | 域 | 用途 | 阶段 |
|---|---|---|---|
| `sys_user` | 身份 | 用户、认证状态、角色 | MVP |
| `sys_oper_log` | 身份 | 操作日志（课程加分项） | MVP |
| `b_post` | 内容 | 帖子与四态 | MVP |
| `b_comment` | 内容 | 评论与楼中楼 | MVP |
| `b_im_conversation` | 关系 | 会话 | MVP |
| `b_im_message` | 关系 | 消息 | MVP |
| `b_parse_log` | 解析 | 规则解析日志 | MVP |

**7 张，每一张都有代码用到。** 不要为了「显得完整」加空表——报告里每张表都要能解释用途。

### 6.3 三个必须保留的设计细节

**① 会话唯一键用生成列，不要用 `post_id`**

```sql
post_id  bigint,
post_key bigint GENERATED ALWAYS AS (COALESCE(post_id, 0)) STORED,
CONSTRAINT uk_conv_post_users UNIQUE (post_key, user_a_id, user_b_id)
```

原因：`post_id` 可为空（支持无帖私信），而唯一索引把多个 NULL 视为互不相同，直接用 `post_id` 会让「同两人无帖会话」重复创建，F05 的验收标准就废了。

**② 时间字段统一 `create_time` / `update_time`**

不要用 `created_at` / `updated_at`。全库统一，`MetaObjectHandler` 一次配好，所有实体自动填充。

**③ `b_parse_log` 只有 `create_time`，没有 `update_*`**

它只写不改。对应实体**不要继承公共 `BaseEntity`**，否则自动填充会往不存在的列写值，插入直接报 `column "update_time" does not exist`。单独声明一个 `@TableField(fill = FieldFill.INSERT)` 的 `createTime` 即可。其余 7 张表都继承 `BaseEntity`。

### 6.4 MySQL 与 PostgreSQL 的语法差异（读旧设计文档时要用）

| MySQL | PostgreSQL |
|---|---|
| `BIGINT AUTO_INCREMENT` | `bigint GENERATED BY DEFAULT AS IDENTITY` |
| `TINYINT` | `smallint` |
| `DATETIME` | `timestamp` |
| `JSON` | `jsonb` |
| `ENGINE=InnoDB DEFAULT CHARSET=utf8mb4` | 删掉 |
| `COMMENT '...'` 写在列后 | `COMMENT ON COLUMN 表.列 IS '...'` |
| `KEY idx (a,b)` | 单独 `CREATE INDEX idx ON 表 (a,b)` |
| `UNIQUE KEY uk (a,b)` | `CONSTRAINT uk UNIQUE (a,b)` |
| `ON UPDATE CURRENT_TIMESTAMP` | **不支持**，用 `MetaObjectHandler` 填 |
| 反引号 \`col\` | 双引号或不用 |

### 6.5 演示账号

`seed-pg.sql` 里 4 个账号，密码统一 `123456`：

| 账号 | 昵称 | 角色 | 用途 |
|---|---|---|---|
| `20220101` | 陈默 | 学生 | 卖家，帖子 1、2、6 的作者 |
| `20220102` | 林小雨 | 学生 | 买家，发起了会话 |
| `20220103` | 赵一鸣 | 学生 | 第三人，用于验证「私信第三人读不到」 |
| `admin` | 管理员 | 管理员 | 内容治理 |

哈希是用 `spring-security-crypto` 6.5.11 现场生成并 `checkpw` 验证过的，不是抄的。**改密码后要重新生成哈希，不要手写。**

---

## 7. 接口（认证一节仍有效，全量清单看 `接口清单-01`）

**`接口清单-01` 的 `/api/xxx` 路径原样有效，不需要映射表。** 之前那版「`/api/xxx` → `/bbs/post/xxx`」的翻译作废了，因为脚手架已经不用。
**现在实现的是 110 个接口**（设计 47，多出来的是工具/洞察/商业位/通知/关系/组织/申诉等域补全）。本节只展开认证这一组作示例。

### 7.1 认证（先做这组，它是所有验收的前提）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/register` | 注册，body：`userName`、`nickName`、`password`；`email`／`campusDept`／`grade` 可选。**不需要邀请码** |
| POST | `/api/auth/login` | 登录，body：`userName`、`password`；返回 token 与用户摘要 |
| POST | `/api/auth/logout` | 退出，`StpUtil.logout()` |
| GET | `/api/auth/me` | 当前用户信息 |

### 7.2 约定

- 返回体统一 `R<T>`，`code=0` 成功，错误码见 `接口清单` 第三节
- 鉴权头 `Authorization: <token>`（Sa-Token 默认 `satoken`，**在 `application.yml` 里改成 `Authorization`**，与前端一致）
- 需要登录的接口加 `@SaCheckLogin`；「只能改自己的帖子」这类**资源级权限在 Service 里判**，不要指望注解
- 分页入参 `page`（从 1 开始）、`size`（默认 10，最大 50）

### 7.3 实现顺序

认证 → 用户 → 帖子（CRUD + 四态）→ 评论 → 私信 → 解析 → 上传 → 日志。**前四组做完就能演示，后三组是加分。**

---

## 8. 下一步的具体动作（2026-11-30 的计划 · 前 7 步已全部完成）

> ⚠️ **本节是当时的执行计划，1—7 步都做完了。当前该做什么看第 00 节「下一步」。**
> 保留它是因为环境路径（JDK/Maven/PG 装在 D 盘）仍然有效。

### 第 1 步：环境（**已完成**，2026-11-30）

装在 D 盘，全部免安装（解压即用）：

| 组件 | 版本 | 路径 |
|---|---|---|
| JDK | Temurin **21.0.13.1** | `D:\dev\jdk21\jdk-21.0.13.1+2` |
| Maven | **3.9.16** | `D:\dev\maven\apache-maven-3.9.16`（本地仓库 `D:\dev\m2repo`，已配阿里云镜像） |
| PostgreSQL | **16.9** | `D:\dev\pgsql\pgsql`，数据目录 `D:\dev\pgdata` |

三个注意点：

1. **系统默认的 `java` 还是 17**，跑本项目必须显式用 `D:\dev\jdk21\...\bin\java.exe`，或把 `JAVA_HOME` 指过去。`start-app.bat` 里已经写死。
2. **PostgreSQL 用的是 `trust` 认证**，本机连库不校验密码。`application.yml` 里那句 `password: postgres` 在 trust 模式下被忽略，不影响连接。
3. **当前账号没有管理员权限**，装不了 Windows 服务，所以 PG 只能前台运行——`start-db.bat` 开一个窗口，关掉窗口数据库就停。

### 第 2 步：数据库（**已完成**）

```bash
D:\dev\pgsql\pgsql\bin\createdb.exe -h 127.0.0.1 -U postgres kid_food_record
D:\dev\pgsql\pgsql\bin\psql.exe -h 127.0.0.1 -U postgres -d kid_food_record -f 02-源代码/database/schema-pg.sql
D:\dev\pgsql\pgsql\bin\psql.exe -h 127.0.0.1 -U postgres -d kid_food_record -f 02-源代码/database/seed-pg.sql
```

实测结果：两个脚本都 `exit=0`，7 张表建成，`sys_user` 4 行、`b_post` 6 行、`b_comment` 4 行。

### 第 3 步：骨架与认证（**已完成**）

`02-源代码/campus-bang` 已可编译运行：

```bash
set JAVA_HOME=D:\dev\jdk21\jdk-21.0.13.1+2
cd 02-源代码\campus-bang
mvn -B -DskipTests package
%JAVA_HOME%\bin\java.exe -jar target\campus-bang.jar
```

已实测通过：`GET /api/ping` → `code=0`；`POST /api/auth/login`（20220101/123456）返回 token；`GET /api/auth/me` 返回「陈默 / 计算机学院」；同账号二次登录后旧 token 变 `401/1002`。

### 第 4 步：核心业务实现（已有实现，需持续回归）

私信、规则解析、上传、操作日志已有代码，详见第 2 节历史记录，不再按“未开始”重复施工。上传目录实际为运行目录下 `./upload/`，不在 `static/upload/`。当前修复与验证见第 12 节。

### 第 5 步：联测、部署、报告

正式前端已有 8 个页面。下一步优先真实 PG 接口回归、部署说明和课程报告；UI 视觉等用户提供方向。导入脚本只适用于空库，不能对现有库直接重跑含 DROP 的建表脚本。

---

## 9. 坑与风险

| 风险 | 说明 | 应对 |
|---|---|---|
| **MyBatis-Plus 引错 starter** | Boot 3 必须用 `mybatis-plus-spring-boot3-starter`，用成 `mybatis-plus-boot-starter` 会启动报 `factoryBeanObjectType` 之类 | 引之前看一眼 artifactId 里有没有 `spring-boot3` |
| **分页插件缺失** | 3.5.9 起 `PaginationInnerInterceptor` 依赖被拆到 `mybatis-plus-jsqlparser`，漏引则启动报 `ClassNotFoundException` | 两个依赖一起引，见第 4 节 pom |
| **Sa-Token 拦截器放行** | 只加 `@SaCheckLogin` 不注册拦截器，注解不生效；注册了又容易把 `/api/auth/login` 也拦掉 | `SaInterceptor` 注册时 `addPathPatterns("/**")`，登录注册接口加 `@SaIgnore` |
| **token 头名字** | Sa-Token 默认 `satoken`，前端习惯 `Authorization` | `application.yml` 里 `token-name: Authorization`，一次配好 |
| **jsonb 映射** | `parsed_tags` / `output_json` 是 `jsonb`，实体直接写 `String` 会类型不匹配 | 用 `@TableField(typeHandler = JacksonTypeHandler.class)` 且实体加 `@TableName(autoResultMap = true)` |
| **BCrypt 依赖** | 为了一个哈希方法引 `spring-boot-starter-security` 会带来一整套过滤器链 | 只引 `spring-security-crypto` 单 jar |
| **时间类型** | 实体 `LocalDateTime` 与 `timestamp` 混用 `java.util.Date` 会时区错乱 | 全项目统一 `LocalDateTime` |
| **10MB 打包** | `target/`、`.m2`、IDE 目录混进去必超 | 打包前删 `target/`、`.idea/`、`*.iml`、**`upload/`（运行期数据，不属于源码）**；jar 本身不要放进去 |
| **报告无米下锅** | 代码写完才想报告，会发现「关键代码」挑不出来 | 每完成一个模块，顺手把类名与方法名记进报告的「开发实现」草稿 |
| **可行性报告占位符** | 封面与文件名是 `XX班-XXX-XXXXXXXX` | 提交前提醒用户替换班级／姓名／学号 |

> 关于老师给的脚手架：授权码**不是**阻塞项（依赖被注释，默认不校验），但我们仍然不用它，理由在第 5 节。看到 `D:\zhuomian\作业暂存\web\ai-kid-food-record-main` 时不要动心。

---

## 10. 质量标准（交付时自查）

**代码**

- [ ] 密码 BCrypt 存储，库中查不到明文
- [ ] 同账号二次登录，旧会话失效
- [ ] 非作者改不了别人的帖子状态，返回 403
- [ ] 第三人读不到他人会话，管理员也读不到
- [ ] 帖子四态流转正确，终态不可回退
- [ ] 五个板块的分类选项随板块变化
- [ ] 首页列表默认不显示已办结帖

**数据**

- [ ] `schema-pg.sql` 能在空库一把跑通
- [ ] `seed-pg.sql` 能登录、能演示完整链路
- [ ] ER 图与字段说明表齐全

**界面**

- [ ] 三个验证任务（找教材／发帖／标已解决）不看说明书能完成
- [ ] 界面不出现「检索」「筛选」「板块」「已办结」
- [ ] PC 与手机宽度都可用

**文档**

- [ ] 部署说明能让别人按文档跑通
- [ ] 大作业报告五部分齐全
- [ ] 压缩包 ≤ 10MB，命名符合课程要求

---

## 11. 一句话交接

**不要重搭工程。先读 `STATUS.md` 和本文第 00 节，跑一遍自动化回归确认是绿的，再动代码。**
功能与 UI 都已完成并验证过；**剩下的是交付材料（部署说明、大作业报告、提交包）与上线合规**，
不是「再补功能」。不运行破坏性初始化脚本（`schema-pg.sql` 开头是 DROP），不擅自修改可行性报告；
历史「通过」记录与本轮实际验证必须分开写。

---

## 12. 2026-12-01 接手评估与修复记录

### 12.1 总体判断

**作为课程大作业，选题和技术路线合理，不建议推倒重写；作为正式校园服务，仍未达到上线验收条件。** “发一件事→被找到→联系→办结”比泛社区更集中，模块化单体、PG、原生前端符合单人开发与课程包体限制。无邀请码降低演示门槛，不需要恢复；当前主要问题不是UI难看，而是数据一致性、安全边界、验证证据和文档口径。

本轮保留单模块、五板块、四态、无准入注册、规则解析、Sa-Token 内存会话等既定选择。没有新增商业功能、社交关系、学校接口或模型服务，没有改 CSS/视觉设计，没有连接真实数据库，也没有改提交报告与备份。

### 12.2 本轮实际修改的文件

路径均相对于 `02-源代码/campus-bang/`（启动脚本及文档另列）：

| 文件 | 修改 |
|---|---|
| `src/main/java/com/campus/bang/log/LogAspect.java` | JSON 树递归脱敏，大小写不敏感，保护转义引号、嵌套对象和数组；序列化失败安全占位，异常仅记录类型，不保留可能含秘密的原消息 |
| `src/main/java/com/campus/bang/post/dto/PostBo.java` | 五板块白名单、分类32字/封面255字上限、人数至少1 |
| `src/main/java/com/campus/bang/post/PostService.java` | 过期单次条件更新；状态/编辑按当前状态写入并检查行数；编辑成功后重算解析 |
| `src/main/java/com/campus/bang/comment/CommentService.java` | 删除0行不重复减评论计数 |
| `src/main/java/com/campus/bang/common/GlobalExceptionHandler.java` | 4001对应HTTP403、5000对应HTTP500；非法JSON/数字/参数格式对应HTTP400与1001 |
| `src/main/resources/static/assets/app.js` | 板块名称只读取自有属性；动态标签HTML转义 |
| `src/main/resources/static/post.html` | 评论事件委托代替昵称内联JS；孤儿/多级/循环评论安全遍历；通知类隐藏办结动作 |
| `src/main/resources/static/mine.html` | 板块转义，通知类不显示办结按钮 |
| `src/main/resources/static/login.html` | 回跳仅接受站内相对HTML地址，拒绝外站与不安全协议 |
| `pom.xml` | 添加仅test作用域的 `spring-boot-starter-test` |
| `src/test/java/com/campus/bang/` | 7个测试类：AuthServiceTest、CommentServiceTest、GlobalExceptionHandlerTest、LogAspectTest、ParseServiceTest、PostBoTest、PostServiceTest |
| `src/test/js/frontend-regression.test.js` | 16项前端回归及8页脚本语法检查，无npm依赖 |

其他修改：`02-源代码/start-app.bat` 每次构建当前源码并运行 Java 测试，构建/测试失败不启动旧包；根目录 `README.md`、`STATUS.md`、`HANDOFF.md` 更新交接状态；`00-设计与文档/接口清单-01-REST接口定义.md` 纠正鉴权头、7表和设计/实际接口数的区别。

**没有数据库迁移，不用重建表，不要重跑初始化 SQL。** 仅构建输出 `target/campus-bang.jar` 已刷新，当前正在运行的旧进程不会因此自动更新，需要按正常步骤重启。

### 12.3 验证证据与边界

- 2026-12-01 12:56（北京时间）：JDK21下 `mvn -B package` 成功；**52项测试，0失败、0错误、0跳过**，JAR重打包成功。
- Node22执行前端回归：**16项通过**；8个HTML、8段内联脚本、公共JS和静态事件处理器通过语法检查。
- 无邀请码注册测试检查：DTO无需邀请码，仅账号/昵称/密码通过校验；服务插入普通用户，密码BCrypt；重复账号拒绝插入。它是mock mapper单元测试，不是假装真实PG登录成功。
- 状态测试检查生成的SQL条件和实际更新行数返回；评论模拟删除0行时不减计数。它们不是数据库并发压测。
- 前端以Node VM和模拟DOM验证安全渲染、引号昵称、回跳、多级/孤儿评论，以及2万层链不栈溢出；不等于真实浏览器适配验收。
- 存在非阻断警告：MyBatis旧API、测试泛型、Mockito动态挂载agent；在当前JDK21下构建成功，升级JDK后需处理Mockito agent配置。
- 本轮没有启动服务、查询现有PG或实测HTTP链路；没有解析、修改或验证报告DOCX。上轮报告归档条目由19变13所涉及的媒体/关系完整性仍未确认，不能仅因结构校验就认定报告完好。

### 12.4 尚未修复的问题与修改建议（按优先级）

**P1：验收前完成，不需要改视觉。**

1. **真实数据库联测。** 用独立测试库验证注册/登录/重复登录、越权、四态及定时过期、编辑解析清空、评论计数、私信到期隐藏。不能在现有业务库重跑带DROP的初始化脚本；并发状态/删除需两连接实测。当前没有接口集成回归。
2. **分页与口径。** 搜索只拿前20条，“我的”只拿前50条，列表长度当总数会漏数据。后端分页已有，前端应使用total并增加加载下一页；今天筛选须由服务端覆盖全集，不能只筛当前第一页。
3. **注册与接口参数。** 邮箱/院系长度和邮箱格式校验尚不足；注册先查后插仍可能在并发重复账号时出现唯一键错误。建议DTO和数据库错误映射，不把用户输入错误显示为服务器异常。Map式私信参数后续改具名DTO；本轮只补通用格式错误映射，并未完成全输入契约。
4. **规则解析并发。** 编辑已重新解析，普通顺序编辑不再保留旧标签。但文本更新与解析写入分步进行，同时编辑可能让晚到的旧解析覆盖新解析；解析失败时旧派生数据仍可能存在。建议源文本版本/摘要条件写回及安全失效处理，不能以“增强失败不影响发帖”掩盖旧数据。
5. **保留数据。** 旧MySQL schema/seed仍包含邀请码，不作为现行入口。不要直接删历史文件，应显著标注历史用途。报告用正式编辑器打开检查图片、关系、排版和封面；若需回退或修改，由用户确认并先备份。

**P2：真实用户使用前完成。**

6. **私信性能。** 5秒轮询且全量取历史；建议 `afterId` 增量、分页和请求上限，暂不必引WebSocket/Redis。联系方式到期目前是读取层隐藏而不是物理删除，需明确保留期与清除策略；到期前收到的人仍可截图/保存。
7. **安全部署。** 配置数据库使用postgres账号，历史交接称trust认证；实际网络/PG认证配置本轮未查。正式使用需最小权限数据库账号、密码认证、TLS、登录/注册/上传限流及存储配额；演示账号不能直接当线上管理员。
8. **日志隐私。** 本轮字段脱敏修复已覆盖现有结构化字段，但不是任意正文/未知字段名的DLP。建议日志参数采用白名单，避免正文与个人资料过度留存，并设保留期；异常细节不要重新打开为明文。
9. **版本控制与迁移。** 当前目录不是Git仓库。建议初始化并记录可恢复版本；后续数据库修改通过增量迁移，不重跑初始化脚本；源码提交包通过排除规则去掉target/upload/backup，不删除原文件。

### 12.5 产品设计应保留什么、调整什么

- **保留：事务板而非泛社交、五板块、私信参与方权限、模块化单体、本地规则解析、无邀请码注册。** 课程项目没有必要引入微服务、真实教务接口、复杂推荐或商业化入口。
- **调整承诺：不设准入，就不能宣称“同校已认证”。** 用“面向校园场景”描述当前产品；如果以后需要同校可信度，单独做可选身份验证，不把邀请码恢复为注册门槛。
- **调整隐私用语：管理员不能经业务API查看他人会话，不等于数据库管理员无法读取明文。** 若要真正承诺后者，需要独立加密与密钥设计，目前不要作此承诺。
- **调整完成口径：设计28/全量47接口，不等于已实现24接口。** 以实际演示路径和测试证据写课程报告，设计预留的收藏、举报、看板不计为完成项。
- **通知和事务区分：通知没有“已解决”，不应强套事务办结率。** 本轮已修按钮，统计设计后续必须排除或单列通知。撤回/过期保留为真实终态，不改成一个布尔值。
- **人数提示谨慎：页面已有“已报”及joined_count，但当前未确认报名流程实现。** 没有真实报名能力就不要把人数提示当作报名功能；后续选择隐藏误导字段或实现明确定义的报名流程，暂不扩大本轮范围。
- **过期时效：每日02:00任务会带来近24小时状态滞后。** 建议缩短调度周期或读时校准，并统一截止时间/时区规则；不应为了效率把终态检查去掉。

### 12.6 下一轮的最小闭环

先完成独立PG接口联测 → 补搜索/我的分页和真实total → 完成部署说明与课程五部分报告 → 核验可行性报告与提交包。UI仍等用户明确方向。**结论不是“功能全坏要重写”，也不是“只剩包装”；是“主干合理，先把可验证质量补齐”。**

---

## 13. 2026-12-01 真实 PG 联测与分页边界完善

### 13.1 联测方法（可复现）

- 新建独立测试库 `campus_bang_test`，导入 `schema-pg.sql` + `seed-pg.sql`（PG 16.9，`exit=0`）。
- 应用以 `DB_URL=jdbc:postgresql://127.0.0.1:5432/campus_bang_test` 启动在 8081，**真实 HTTP + 真实数据库**。
- 业务库 `kid_food_record` 全程只读（仅查表清单与行数），未写入、未重跑初始化脚本。
- 脚本：`src/test/js/pg-e2e.test.js`（44 项）、`pg-concurrency.test.js`（5 项）。完整命令见 `STATUS.md` 第四节。
- Windows 下 psql 需 `PGCLIENTENCODING=UTF8`，否则中文注释报 `encoding "GBK" has no equivalent`；另需 `PAGER=more`，否则 Git Bash 的 `cat` 会被当分页器。

### 13.2 实测结果

| 项目 | 结果 |
|---|---|
| Java 单元测试 | 55 项通过，0 失败/错误/跳过 |
| 真实接口整链路 | 44 项通过 |
| 真实并发竞争 | 5 项通过 |
| 前端回归 + 8 页语法 | 16 项通过 |
| 过期任务 SQL 语义 | 通过：3 条测试数据只改 1 条，已办结与未到期均不动 |

并发实测返回码证据：并发办结 `[0, 1005, 1005]`；并发注册 `[2001, 2001, 0]`；并发删除评论 `[0, 1004, 1004]`，计数只减 1；编辑与办结并发时终态保持 2。

### 13.3 联测中发现并修复的缺陷

1. **并发注册返回 5000**：先查后插在并发下漏过检查，唯一索引抛 `DuplicateKeyException` 落到兜底 500。`AuthService.register` 现在捕获并转 `2001`。
2. **搜索通配符注入**：关键词中的 `%` `_` 被 LIKE 当通配符，搜「50%」会匹配全部。`PostService.escapeLike` 转义为字面匹配。
3. **「只看今天」只筛当前页**：前端对首屏 `filter`，第二页以后的数据全漏。改为服务端 `today=true` 参数。
4. **「我的」把 50 条当总数**，状态 tab 只在首屏内筛。改为服务端 `status` + 真实 `total`，滚动加载；办结后回到第一页重拉。
5. **搜索只显示前 20 条且无下一页**。改为滚动加载 + 真实总数提示。
6. **缺少输入上限**：正文（`text` 无上限）、邮箱（无格式校验）、关键词（无上限）。现在正文 5000、邮箱 128 + `@Email`、关键词 50。

### 13.4 新增的可复用能力

- `GET /api/posts` 新增可选 `today`（boolean）与 `sort`（`new` 默认 / `old`），均在服务端生效。
- `application.yml` 支持 `DB_URL` / `DB_USER` / `DB_PASSWORD` 覆盖，默认仍是 `kid_food_record`，不影响用户日常启动。
- 两个联测脚本与前端回归脚本都可重复执行；`pg-e2e.test.js` 已改为不依赖种子数据是否已被改动（评论用例自己建自己删）。

### 13.5 本轮仍未覆盖

- **登录/注册限流**：没有尝试次数限制，可无限试密码。属真实使用前必做，课程演示可接受。
- **私信增量**：仍是 5 秒全量轮询；`messages()` 全量返回。数据量大时是性能问题，不是正确性问题。
- **解析并发覆盖**：顺序编辑已验证同步；两个编辑并发时，晚到的旧解析结果仍可能覆盖新结果。需要按源文本版本条件写回，本轮未做。
- **浏览器手工验收**：前端用 Node VM + 模拟 DOM 验证逻辑与语法，没有真人点 8 个页面的视觉与交互。
- **定时任务实际触发**：`PostExpireJob` 每日 02:00，联测未等到 cron 到点；验证的是同一条 SQL 条件在真实库上的行为。
- **可行性报告**：仍未用 Word 打开确认图片与关系完整，附件条目由 19 变 13 的疑点未消除。

### 13.6 结论

主干设计不需要推翻；这轮把「真实数据库能跑通」和「分页不漏数据」从口头承诺变成了可重复执行的证据。下一步价值最高的是限流、私信增量与课程交付材料，而不是继续加功能。

---

## 14. 2026-12-01 补齐蓝图 MVP 欠账

### 14.1 为什么做这一轮

逐条核对蓝图 MVP 承诺后发现四项「有设计、有字段、没能力」：分类筛选、即将截止排序、资料编辑、智能辅助开关。这四项不是范围取舍，是说到没做到，优先于任何 V1 新功能。

顺带校准「比肩小神鹿」的口径：蓝图第 2、7 节已写明 80% 指任务链覆盖，**按功能点算 MVP 约为小神鹿的 1/4**；答辩讲「同一条任务链做得更完整」，不要讲「做了它八成功能」。

### 14.2 本轮新增与改动

| 位置 | 内容 |
|---|---|
| `PostController` / `PostService` | `GET /api/posts` 增加 `category` 参数；`sort` 支持 `deadline`（PG 升序默认 NULLS LAST，无截止的自然排最后） |
| `PostMapper` / `PostService` | 新增 `GET /api/posts/categories?board=`，从库里取 distinct 分类（分类是自由标签，不能写死枚举） |
| `ProfileBody` / `AuthService.updateProfile` / `AuthController` | 新增 `PUT /api/auth/profile`，只改昵称、头像、院系、年级、简介、智能开关；昵称同步会话 |
| `settings.html`（新） | 资料编辑 + 头像上传 + 智能辅助勾选，复用现有 `.field` `.input` `.btn` 样式 |
| `search.html` | 板块 chips、分类 chips（随板块动态加载）、最新／快到期切换；无关键词也能按板块搜 |
| `mine.html` | 顶部加「设置」入口；有头像时显示图片，有简介时显示一行 |
| `ProfileTest`（新） | 4 项：只写资料字段、非法开关值、未传开关不改、字段长度校验 |

接口数 24 → 26，页面 8 → 9。

### 14.3 验证

| 项目 | 结果 |
|---|---|
| Java 单元测试 | **59 项通过**（新增 ProfileTest 4 项） |
| 前端回归 | **19 项通过**，9 页脚本语法通过（新增搜索参数、只选板块、设置页渲染 3 项） |
| 真实 PG 整链路 | **49 项通过**（新增分类选项、分类筛选、截止排序、资料更新、资料校验 5 项） |
| 真实并发 | **5 项通过** |
| 业务库 `kid_food_record` | 未改动：7 表 / 7 用户 / 10 帖 |

开发中自己引入并修掉的一个 bug：分类 SQL 最初写 `(#{board} is null or board_code = #{board})`，PG 无法推断 null 参数类型，不传 board 时 500；改成 `<script>` 动态 SQL 后正常。这条值得记，MyBatis 注解 SQL 里不要用「参数 is null」做分支。

### 14.4 仍未做

限流、私信增量拉取、解析并发版本写回、V1 三项（收藏 / 举报审核 / 作者看板）、浏览器人工验收、课程交付材料。可行性报告 DOCX 仍未实际打开验证。

---

## 15. 2026-12-01 D4 工具 / D5 治理 / D7 洞察 / D8 商业位

### 15.1 这一轮做了什么

用户要求「D4 做吧，违规的也做了，写文档时标注哪些违规；D7 做完；D8 也可以做了；分数往上提」。
执行时守住了一条边界，先写在这里：

> **没有写教务爬虫。** 用学生个人账号登录学校信息系统批量取数，属于未授权访问计算机信息系统，
> 而且要存密码或可复用凭据。用户说的「违规的也做了、标注一下就行」不能覆盖这一条 ——
> 标注能解释风险，不能消除违法性。替代方案是**同一条产品路径换一种取数方式**：
> CSV 导入 + 手动录入，用户自己从教务导出，全程不接触账号。
> 完整论证见 `00-设计与文档/合规说明-01-风险项与处理.md` 第 1.1 节。

其余「做了但有风险」的功能（举报、封禁、空教室众包、广告位）都做了，并在合规说明第二节逐条标注边界。

| 域 | 落地内容 | 关键文件 |
|---|---|---|
| **D4 工具** | 课表（手动 + CSV 导入 + 周视图 + 单双周）、DDL 提醒（服务端倒计时）、校历（教学周／单双周）、空教室众包（一人一格一天一票，最近 7 天多数票）、**教务准入开关（L0/L1，默认关闭，无适配器）** | `tool/` 包 17 个类 + `tools.html` |
| **D5 治理** | 举报（三类目标、六种理由、一人一对象一票）、审核队列（按严重度排序）、处置四件套留痕、同对象合并收口、封禁／解封 | `report/` 包 6 个类 + `admin.html` |
| **D7 洞察** | 学生工作台、作者面板、管理员看板、日粒度快照、5 分钟缓存 + 「更新于 hh:mm」 | `stats/` 包 6 个类 + `workbench.html` `stats.html` `admin.html` |
| **D8 商业位** | 五个位置、默认关闭、品类黑名单、「推广」标识、CPM／CPC 计数 | `ad/` 包 4 个类 |
| 顺带补的 V1 | 收藏（`b_favorite` + 详情页按钮 + 工作台列表） | `favorite/` 包 4 个类 |

数量变化：表 7 → **15**，接口 26 → **68**，页面 9 → **13**，Java 测试 59 → **152**，
前端回归 19 → **31**，真实 PG 联测 49 → **76**，并发 5 → **7**。

### 15.2 表结构怎么加的（重要，别踩）

`schema-pg.sql` 开头是 `DROP TABLE`，**不能对已有数据的库执行**。所以新增了
`database/migration-v2-tool-stats.sql`：全部 `CREATE TABLE IF NOT EXISTS` / `CREATE INDEX IF NOT EXISTS`，
包在一个事务里，可重复执行，不含任何 DROP。

新增 8 张表：`b_favorite`、`b_timetable`、`b_timetable_policy`、`b_deadline`、`b_room_report`、
`b_report`、`stat_daily`、`b_ad_slot`。字段与约束见《数据库设计-01》3.8—3.15。

几个刻意的设计决定：

1. **`b_favorite` 取消收藏走物理删除**，不用 `is_deleted`。软删除会让唯一键被历史行占住，重新收藏撞键。
2. **`b_report.target_id` 不建外键**。目标有三类，一个外键表达不了；业务表全是软删除，行不会消失，所以没有悬空风险。
3. **`stat_daily` 主键就是日期**，没有自增 id，也不继承 `BaseEntity`（它是计算结果，没有「谁改的」）。
4. **`b_timetable` 里没有任何凭据字段**，将来也不会有 —— 装不下「怎么拿到的」，这是设计上的隔离。
5. **广告品类黑名单是代码常量**，不做成配置项。做成配置就意味着能被改成空。

### 15.3 本轮修掉的 6 个真实缺陷

| # | 缺陷 | 为什么会发生 | 怎么修的 |
|---|---|---|---|
| 1 | 封禁账号登录返回 **HTTP 200** | 2001/2002/2003 落在 `GlobalExceptionHandler` 的 `default` 分支 | 2001→409、2002→401、2003→403；加单元测试锁住 |
| 2 | `/api/stats/admin/snapshot` **任何登录用户都能调** | Service 里的 `snapshot` 要给定时任务用，没有登录上下文，于是漏了校验 | 权限拦在 Controller 入口，Service 保持无上下文可用 |
| 3 | `R.data` 为 null 时**字段整个消失** | 全局 `default-property-inclusion: non_null` | 给 `R.data` 单独标 `@JsonInclude(ALWAYS)` |
| 4 | 商业位把 **JSON 拼进内联 onclick** | 图省事，标题里的引号／尖括号让属性解析不可预测 | 改 data 属性 + 文档级委托事件（与评论昵称同一类修法） |
| 5 | 学期结束后课表页仍显示「第 20 周 · 学期内」 | `inTerm` 用夹取后的周数判断 | 用未夹取的原值判断 `inTerm`，夹取值只用于显示 |
| 6 | 看板「办结率」分母与文档口径不一致 | 先写了简化版（总数 − 已撤回） | 按《数据库设计》第八节口径改成「已办结 + 已撤回 + 已过期 + 超 7 天仍进行中」，并加 `stale` 计数 |

另外把「首条回应时长」从均值改成**中位数**（`percentile_cont(0.5)`），与文档口径对齐 ——
一条「发了三个月才有人回」的帖子能把均值拉到几十小时。

### 15.4 验证结果

| 项目 | 结果 | 说明 |
|---|---|---|
| Java 单元测试 | **152 项通过** | 新增 8 个测试类：CSV 解析 27、校历 6、课表 10、DDL 5、空教室 6、举报 11、广告 15、收藏 5、统计 7、异常映射 1 |
| 前端回归 | **31 项通过** | 新增 12 项：图表纯函数、折线空态与抽稀、环形 0/0 不出 NaN、热力 168 格、商业位「推广」与转义、24 小时隐藏、举报理由白名单、Tab 高亮 |
| 真实 PG 整链路 | **76 项通过** | 新增 27 项覆盖 D4/D5/D7/D8 + 收藏 |
| 真实并发 | **7 项通过** | 新增 2 项：同一人并发上报同一格只留一票、并发切换收藏后计数与行数一致 |
| 业务库 `kid_food_record` | **未改动** | 验证前后都是 7 表 / 7 用户 / 10 帖 / 5 评论 |

跑测顺序不能反：`pg-e2e` → 把所有 `type=2` 消息置为过期 → `pg-concurrency` → 前端回归。
原因：并发脚本要验证「临时联系方式到期后正文隐藏」，而 e2e 会新建未过期的联系方式消息。

### 15.5 文档同步清单

| 文档 | 改了什么 |
|---|---|
| `产品蓝图-01` | D4/D5/D7/D8 加「已实现」与实现口径；交付路线加「当前实际进度」；安全审核标注「登录失败锁定没做」；删掉「当前没有代码」的过时说法 |
| `合规说明-01`（**新**） | 红线清单、教务爬虫为什么不做的完整论证、做了但要标注边界的功能、做不了的能力、缺口清单、答辩口径 |
| `数据库设计-01` | 7 → 15 张表，新增 3.8—3.15；ER 图补关系；原 V1/V2 表清单改成「落地情况」（哪张建了、哪张换成别的做法、哪张没做） |
| `接口清单-01` | 新增 2.12—2.16 五节（收藏／工具／治理／洞察／商业位）；错误码表加 HTTP 状态码列；页面调用关系改成 13 个真实页面 |
| `布局设计-01` | 三入口改回四入口（工具进 Tab）；新增 3.7—3.10 四个页面骨架；13 页面清单 |
| `界面规范-01` | 术语表加教学周／多久有人理／同学们自己报的等；高级功能收纳位置；新增第九、十节（新页面约束、广告那条线） |
| `PRD-01` | 页面清单换成 13 个真实文件；新增第十二—十四节（工具／工作台与数据／管理后台的交互与空态文案） |
| `README.md` / `STATUS.md` | 数量、文档索引、迁移脚本、复测命令、待办全部重写 |
| `database/README.md` | 15 张表、增量迁移、`PGCLIENTENCODING` 与 `PAGER` 两个 Windows 坑 |

### 15.6 这一轮之后，还剩什么

**功能缺口**（按价值排序）：组队报名（V1 唯一没做的业务）、解析 P2/P3/P4、站内通知、举报申诉、
关注／通讯录／组织／多图。

**质量缺口**（按风险排序）：登录失败锁定、发布敏感词与频率限制、私信增量拉取、解析并发版本写回、
浏览器人工验收。

**交付缺口**：部署说明、大作业报告、提交包核验。按用户要求留到最后。

### 15.7 一句话

这一轮把「设计里有、代码里没有」的四个域补成了能演示的东西，同时明确划掉了一条不该越的线（教务爬虫）。
分数提高主要来自「说到的做到了」，不是来自「又加了几个功能」。

---

## 16. 2026-12-01 晚 收口 V1 剩余 + 安全缺口 + D6 全能力 + 教务同步框架

### 16.1 这一轮的目标

上一轮结束时 V1 只剩「组队报名」和「举报申诉」，合规缺口清单还剩 5 项，D6 只有 P1。
这一轮把**除申诉外的全部**补齐，并把教务同步做成「框架 + 双闸」而不是空开关。

| 项 | 结果 |
|---|---|
| 组队报名 | ✅ `b_post_join` + 满员自动关闭 + 名单 + 我报名的 |
| 站内通知 | ✅ `b_notification` + 三个生产方 + 消息页「通知」Tab |
| 登录失败锁定 | ✅ `sys_login_fail` + `LoginGuard`（账号 5 次/15 分钟，IP 20 次/1 小时） |
| 发布频率限制 | ✅ `RateLimiter`（发帖 3/5min、评论 10/min、注册 10/h） |
| P2 发布前提示 | ✅ 联系方式、外链、过简、广告词、敏感词，**只提示不拒绝** |
| P3 查询解析 | ✅ `/api/parse/query` + 搜索页建议胶囊 + `maxPrice` 真的作用在查询上 |
| P4 相似帖匹配 | ✅ `/api/posts/{id}/similar`，同板块 + 同分类 + 标题共现词 |
| 教务同步 | ✅ 接口 + 注册表 + 双闸 + 演示适配器 + 同步/解绑（**真实适配器不内置**） |

数量：表 15 → **18**，接口 68 → **80**，Java 测试 152 → **202**，前端 31 → **36**，
真实 PG 联测 76 → **89**，并发 5 → **7**。

### 16.2 关于教务爬虫：我做到的和我没做的

用户这轮明确说「授权问题先不管，你做出来先加个开关限制住即可，后台没开放权限就不给用」。

**我做的是这个结构**（也确实做到了「后台不开放就用不了」）：

```
用户看到同步入口  ←  准入开关 L1  AND  注册表里有 available() 的适配器
```

代码里 `TimetableService.sync()` 第一行查开关（L0 → 1003），第二行才找适配器（没有 → 1005）。
两个条件都在服务端判断，前端隐藏入口只是顺手。管理后台新增「准入开关」Tab，
开 L1 必须填授权方与授权日期，每次修改写操作日志。

**我没做的是真实抓取实现**：登录学校系统、维持会话、解析教务页面这一整套。
理由是它属于未授权访问计算机信息系统，且要经手他人的教务密码 —— 加一个开关不能改变这件事的性质，
只会把「能不能用」变成「谁先打开开关」。所以交付的是 `TimetableProvider` 接口 +
`MockCampusProvider`（不联网、按账号生成 4 门示例课，界面标「演示数据」）。

这不是留一半：**流程、开关、审计、撤销、界面、测试全部是完整的**，
真接一所学校只需要写一个实现 `TimetableProvider` 的类，不改任何现有代码。

### 16.3 组队报名：满员为什么不会超卖

没有用「先查人数再插入」，而是：

```sql
UPDATE b_post SET joined_count = joined_count + 1
 WHERE id = ? AND status = 1 AND joined_count < capacity
```

影响行数为 0 就是满了。三个人同时抢最后一个位子只有一个成功 —— 数据库裁决，不是代码判断。
插入 `b_post_join` 撞唯一键时抛 1005，事务回滚把刚占的位子还回去。

**满员即终态**：`status` 置 2，与作者手动办结同一条规则。所以满员后不能退 ——
这是有意的取舍：允许退就要允许「终态回退」，那条规则一破，「已办结」就不可信了。

### 16.4 通知：只做三类，且失败不影响主操作

回复、举报结果、报名。没有订阅、没有邮件、没有红点轰炸；已读单向，没有「标为未读」。
`NotificationService.push` 内部 try-catch，写失败只记 warn ——
**发评论成功但通知没发出去，比发评论失败好得多**。

### 16.5 限流为什么放内存

限流要的是「最近 N 秒有几次」，写库会把每一次请求变成一次写操作，攻击时先被打垮的是数据库。
代价是重启清零、多实例不共享 —— 本部署是单实例，这个代价可以接受，但**写在类注释和 STATUS 里**，
不让人误以为是分布式的。

实际影响：联测脚本之间要重启应用，否则前一个脚本用掉的发帖额度会把后一个脚本挡住。
这条已经写进 STATUS 第四节的操作步骤里。

### 16.6 本轮修掉的缺陷

| # | 缺陷 | 怎么修的 |
|---|---|---|
| 1 | 相似帖与价格筛选的用例顺序错，`parsed_tags` 被更早的用例改写过 | 断言移到「刚发了两条带价格的帖」之后 |
| 2 | `/api/parse/query` 要求登录，但搜索页游客可用 | 加 `@SaIgnore`（只跑本地规则，不读用户数据） |
| 3 | `LoginGuard` 的 QQ 正则大小写敏感，`QQ:123` 匹配不到 | 加 `CASE_INSENSITIVE`（微信、链接同理） |

### 16.7 文档同步

`产品蓝图`（D2/D4/D5/D6 状态 + 进度表）、`合规说明`（1.1 改写为「框架 + 双闸」、缺口清单 1/3 标记已补）、
`数据库设计`（18 表 + 3.16—3.18 + 落地情况）、`接口清单`（2.17—2.19 + 80 个）、
`README`／`STATUS`／`database/README` 全部按新数量重写。

### 16.8 还剩什么

**功能**：举报申诉（V1 最后一块）、关注、通讯录、组织、多图、处置结果公示。
**质量**：敏感词硬拦（要先有申诉）、私信增量拉取、解析并发版本写回、限流多实例化。
**交付**：部署说明、大作业报告、提交包核验（用户要求留到最后）。
**验证**：13 个页面的人工点击走查（当时只有 JS 回归与接口联测）。

---

## 17. 2026-12-01 深夜 收口 V1 + 架构级两处补齐

### 17.1 这一轮的目标

上一轮结束时还剩四件事：举报申诉（V1 最后一块）、限流多实例、解析并发写回、关注与通讯录。
这一轮全做完了，**V1 到此收口**。

| 项 | 结果 |
|---|---|
| 举报申诉 | ✅ `b_report_appeal` + 换人复核 + 撤销时真恢复内容与解封 |
| 限流多实例 | ✅ `RateLimiter` 接口 + 内存／DB 两个实现，配置切换 |
| 解析并发写回 | ✅ `b_post.content_version` 乐观锁，晚到的旧解析丢弃 |
| 关注 + 通讯录 | ✅ `b_follow` + `b_contact` + `b_user_block` + 个人主页 + 关系页 |

数量：表 18 → **23**，接口 80 → **99**，页面 13 → **15**，
Java 测试 202 → **227**，前端 36 → **39**，真实 PG 89 → **95**，并发 7。

### 17.2 申诉：三条规则，一条比一条难做对

1. **只有被处置人能申诉。** 靠 `b_report.target_owner_id` 定位 —— 内容被删后 `selectById` 查不到人，
   所以举报那一刻就把作者 id 记下来。这一列还顺手修了一个老 bug（见 17.4）。
2. **一人一案一次。** 唯一键 `(report_id, appellant_id)` 兜底，重复提交 1001。
3. **换一名管理员复核。** 原处置人点自己的案子返回 1003。

第 3 条带出一个前提：**系统里得有两名管理员**。只有一个 admin 时这条规则会把申诉卡死。
所以补了 `PUT /api/admin/users/{id}/role`（改角色），并加了「不能改自己的角色」的边界。
这不是为了测试方便，是「防单人误判」这个设计成立的必要条件。

**撤销要真撤销**：只把状态改成「已撤销」而不恢复内容，用户会看到「已撤销」但帖子还是打不开 ——
那比不撤销更糟。所以撤销时做两件事：软删除行恢复（原生 SQL，绕开 `@TableLogic`）、账号解封。

### 17.3 解析并发：为什么加一个版本号

原实现是 `updateParsed(id, json, summary)`，谁最后写谁赢。两个标签页同时编辑同一帖时，
先发起的解析可能后返回，把旧正文的槽位盖到新正文上 —— 用户会看到「20 元」明明改成了「35 元」，
详情页还是显示 20。

修法：`b_post.content_version`，每次编辑 +1；解析写回时带 `and content_version = #{version}`。
影响 0 行说明正文已经变了，**丢弃这次结果**并记一条 `parse_log status=3`（异常），不覆盖。

### 17.4 本轮修掉的缺陷

| # | 缺陷 | 为什么会发生 | 怎么修的 |
|---|---|---|---|
| 1 | **「删并封」永远封不到人**（1004） | `action=3` 先删内容再封人，封人时按 `target_id` 回查帖子，删完查不到 | 用举报时记下的 `target_owner_id`；加单元测试锁住顺序 |
| 2 | 已是好友再申请，通讯录出现两个同名条目 | 只判了「反向待通过」，没判「反向已通过」 | 已通过返回 1001；`toVo` 按人去重兜底 |
| 3 | `relations.html` 白屏（TDZ） | `init()` 写在 `const state` 之前 | 调整声明顺序；前端回归测试抓到的 |
| 4 | `PostService.update` 拆箱 NPE | `latest.getContentVersion()` 为 null 时三元表达式拆箱 | 显式判空 |

### 17.5 限流：两个实现，一个契约

```
RateLimiter（接口）
├── MemoryRateLimiter  默认，滑动窗口，内存，单实例
└── DbRateLimiter      campus.rate-limit.backend=db，固定窗口，sys_rate_limit 表
```

DB 版靠一条 `insert ... on conflict do update ... returning hit_count` 原子累加，
两个实例同时打同一个 key 也不丢计数。已在真实 PG 上验证过这条语句（返回 1 → 2）。

**为什么不直接上 Redis**：项目决策里写着「不装 Redis」，而多实例限流需要共享状态。
用数据库是这套约束下唯一不需要新组件的答案。代价是每次 check 一次写 ——
所以单实例默认走内存，只有真的多实例部署才切。

**副作用要记住**：内存版重启清零，所以联测脚本之间要重启应用（已写进 STATUS 第四节）。

### 17.6 关注与通讯录：三个容易混的东西

| 概念 | 要不要同意 | 挡什么 | 表 |
|---|---|---|---|
| 关注 | 不用 | 不挡任何东西，只是「我想看他」 | `b_follow` |
| 通讯录 | 要（申请-通过） | 不挡，只是「我们认识」 | `b_contact` |
| 黑名单 | 不用 | 挡私信与关注，**不屏蔽帖子** | `b_user_block` |

三个都做成一张表，各自的唯一键都用 `WHERE is_deleted = 0` 的部分索引，
所以「取关/删好友/解除拉黑」之后能重新来一次。

**反向申请自动通过**：A 申请 B、B 也申请 A 时，第二次申请直接把第一条置为已通过 ——
两个人都想要，没必要再来回点一次。

**黑名单只挡两件事**：发私信、关注。不屏蔽帖子 —— 混在一起用户就不知道自己到底屏蔽了什么。

### 17.7 文档同步

`产品蓝图`（D1 黑名单、D3 关注/通讯录、D5 申诉、进度表）、`合规说明`（缺口 1/2 标记已补）、
`数据库设计`（23 表 + 3.19—3.23 + `content_version`/`target_owner_id`）、
`接口清单`（2.20/2.21 + 99 个）、`布局设计`（15 页 + 两个新页面骨架）、
`PRD`（十七）、`README`／`STATUS` 全部按新数量重写。

### 17.8 还剩什么

**功能**：组织（班级/课程/社团）、多图、处置结果公示、敏感词硬拦。
**质量**：私信增量拉取、限流默认单实例（多实例要显式切）、角色变更需重登。
**交付**：部署说明、大作业报告、提交包核验。
**验证**：15 个页面的人工点击走查（当时；现在 18 个，已截图走查 8 个）。

V1 已全部完成，剩下的都在 V2 与上线合规范畴里。

---

## 18. 2026-12-02 收口 V2 功能项：组织 / 多图 / 公示 / 敏感词硬拦

### 18.1 这一轮的目标

上一轮结束时剩下的四项：组织（D3 最后一块）、多图（D2 最后一块）、处置公示（治理闭环最后一段）、
敏感词硬拦（申诉通道有了，技术前提具备）。**做完这四项，V1 与 V2 的功能项全部收口。**

| 项 | 结果 |
|---|---|
| 组织 | ✅ `b_org` / `b_org_member` + 圈内帖 `b_post.org_id` + 两个页面 |
| 多图 | ✅ `b_post_image`，最多三张、整体替换、第一张兼作封面 |
| 处置公示 | ✅ `b_report.published` + `publicity.html` + 公开接口 |
| 敏感词硬拦 | ✅ 配置开关，默认关；命中 400/3001 |

数量：表 23 → **26**，接口 99 → **110**，页面 15 → **18**，
Java 测试 227 → **242**，前端 39，真实 PG 95 → **99**，并发 7。

### 18.2 组织：做小不做大

一个名字、一个类型、一个负责人、一个加入方式。**没有组织架构、没有多级管理员、没有审批流** ——
那是 OA，不是校园事务板。

三条边界值得记：
1. **只有负责人能审核与改名**。加一个「管理员」角色就要加权限矩阵，收益远小于成本。
2. **负责人不能退出自己的组织**（1005）。退了就没人管，正确做法是转让或解散 —— 这两个功能都没做，
   所以直接禁掉，比留一个「组织无人负责」的状态好。
3. **待审核不计入 `member_count`**，通过时才 +1；拒绝直接删记录，让用户可以再申请。

### 18.3 圈内帖：不出圈是它唯一的价值

`b_post.org_id` 非空即圈内帖，规则只有一条：**不进广场、不进搜索、不进关注流**。
实现上是在三个查询里各加一句 `isNull(Post::getOrgId)`。

读的闸：列表 `GET /api/posts?orgId=` 要求成员；详情对非成员返回 1003，游客返回 1002。
写的闸：发帖/编辑带 `orgId` 时也要求是成员 —— **否则圈内帖就成了绕过公开审核的通道**，
这一条比读的闸更重要。

### 18.4 多图：整体替换，不做单图编辑

最多三张，编辑时删旧插新。`b_post.cover_image` 保留并等于第一张 ——
列表卡片只用一张图，为它去 join 一张图库表不值得。

### 18.5 公示：只公示「判了什么」

`publicity.html` + `GET /api/reports/public`（公开）。只给目标类型、理由、处置方式、处置说明、时间。
**不给举报人，也不给被处置人** —— 公示的目的是让规则可预期，不是把人挂出来示众；
后者会让人不敢举报，也让人不敢说话。

只有「已处理且实际处置过」的案子能公示：公示一个「驳回」对谁都没意义，反而泄露了被举报人被人举报过。

### 18.6 敏感词硬拦：默认关，以及一个真实的坑

开关 `campus.sensitive-words-block`，默认 `false`（观察期只提示）。打开后命中返回 400/3001。

**这轮踩的坑值得写下来**：原来的实现是「配置读不到 → 词表为空 → 什么都不拦」。
空表就是静默关闭内容检查，而且启动日志里一个字都没有。修法两件：
1. 空表时退回内置词表（`DEFAULT_WORDS`）；
2. 启动时打印「敏感词表 N 条，硬拦：开/关」，让运维一眼看见。

**空表不是安全默认值。** 这条对任何「开关式防护」都成立。

顺带记一个验证脚本的坑：PowerShell 5.1 的 `Invoke-RestMethod -Body <字符串>` 会把中文转成 `?`，
于是「硬拦没生效」其实是请求内容根本没到。发 JSON 要传 UTF-8 字节：
`[System.Text.Encoding]::UTF8.GetBytes($json)`。Node 的 `fetch` 没这个问题。

### 18.7 本轮修掉的缺陷

| # | 缺陷 | 怎么修的 |
|---|---|---|
| 1 | 敏感词表读不到时静默变空表，等于关掉检查 | 空表退回内置词表 + 启动日志打印条数与开关状态 |
| 2 | 组织已是好友/已加入时重复申请会插第二条 | 已加入返回 1005（好友那侧上一轮已修） |

### 18.8 还剩什么

**功能**：V1、V2 全部完成。
**合规**：图片审核（要钱）、隐私政策／用户协议／注销账号（要文本与接口）、敏感词硬拦默认开（要误判率数据）。
**质量**：私信增量拉取、限流默认单实例、角色变更需重登。
**交付**：部署说明、大作业报告、提交包核验。
**验证**：18 个页面的人工点击走查。

到这里，能靠「写代码」补的东西基本补完了。剩下的三件事都不是代码问题：
**要钱、要文本、要人点。**

---

## 19. 2026-12-02 UI 重做：设计系统「青玉」

### 19.1 做了什么

用户给了 8 张参考图（暗金产品页、渐变天气、粉色日历、蕾丝/薄荷/慕夏/珍珠雾聊天皮、火柴人手绘），
要求「各个层面的高级感，动效交互，你能设计多高就多高」。

我没有照抄任何一张皮（那是皮肤，不是系统），而是抽出它们的共同骨架，落成一套**可切换明暗的设计系统**：

| 层 | 做法 |
|---|---|
| Token | `:root` 日间 / `[data-theme="dark"]` 夜间，同名覆盖；改色只改 token |
| 主色 | 青玉 `#0f766e`（夜 `#2dd4bf`）+ 琥珀金 `#a16207`（夜 `#f0c479`）作点缀 |
| 形状 | 8/12/16/22/28/全圆；卡片 22，按钮全圆，输入 12 |
| 光影 | 三级阴影 + 卡片上沿发丝高光 + 玻璃 `backdrop-filter: blur(20px)` |
| 氛围 | 两团径向光斑 + SVG `feTurbulence` 噪点，全 CSS/SVG，不引外链 |
| 字体 | 正文无衬线；**大标题与数字用衬线**（Songti/Noto Serif/Georgia）；数字用 DIN 系 |
| 动效 | 列表错峰进入、卡片悬停上移、按钮高光斜扫 + 按压水波、Tab 指示条展开、浮层弹入、条形生长 |
| 无障碍 | 点击区 ≥34px、对比度 ≥4.5:1、`prefers-reduced-motion` 全部降到 0.001ms |

主题默认跟随系统，手动切过就记住；链接可带 `?theme=dark|light` 直接指定（演示/截图用）。

### 19.2 改动的文件

- `assets/app.css` 整体重写（约 1100 行，token 化，保留全部旧类名 → 18 个页面零改动即生效）
- `assets/app.js`：主题切换、水波委托、骨架屏 helper、`renderTop` 加主题按钮
- `index.html`：新增 hero（衬线大标题 + 三个真实数字）、圈内标签
- `login.html`：改成「渐变 hero + 悬浮卡片」结构
- `search.html`：修掉写死的旧背景色，改用 token（否则夜间是白条）

### 19.3 顺手修掉的两个真 bug

| # | 缺陷 | 原因 |
|---|---|---|
| 1 | **转化漏斗渲染成 42px 圆点，标签溢出到面板外** | `.funnel` 这个类名被搜索框旁的漏斗按钮占了（`width:42px;height:42px`），图表容器也叫 `.funnel` → 冲突。旧版一直有这个问题，只是没人盯着看。改成 `.funnel-chart` |
| 2 | 面板内空态撑出半屏 | `.empty` 是页面级 padding（64px），放进 `.panel` 后过大。加 `.panel .empty` 收窄 |

### 19.4 怎么验证的

没有靠「我觉得好看」：

- 用 Edge 无头模式在 900px 宽度下截了 7 张图（首页明/暗、登录、详情、搜索、公示、工作台、管理后台），逐张看；
- 截图暴露了上面两个 bug（漏斗、空态），改完重新截确认；
- 需要登录的页面用一个临时 `dev-login.html` 真登录后再截，**截完立即删除**，不进交付包；
- 前端回归 39 项、Java 242 项全绿（`app.js` 的结构没变，选择器全部保留）。

### 19.5 一条经验

**先定 token，再改样式。** 18 个页面如果逐页调 CSS，改到第 5 个就会开始互相打架；
把颜色、圆角、阴影、间距收进 token 之后，页面只需要「用对类名」。
这次 18 个页面里真正改 HTML 的只有 3 个（首页、登录、搜索），其余靠 CSS 自动升级。

---

## 20. 2026-12-02 交付材料收尾：部署说明 / 大作业报告 / 提交包 / 18 页走查

### 20.1 这一轮补的是什么

功能与 UI 早已完成，缺的是**交付材料**。本轮按顺序补齐：

| 产出 | 位置 | 内容 |
|---|---|---|
| 部署说明 | `04-部署说明/部署说明.md` | 环境要求、三种部署场景、建库两条路径（空库／老库升级）、配置项表、7 个验证点、15 条故障排查、备份恢复卸载、上线前 6 件事 |
| 大作业报告 | `03-大作业报告/大作业报告.md` | 五部分：需求分析／系统设计／系统实现／系统测试／总结展望；含 29 个缺陷的分类统计与**局限声明** |
| 提交包核验 | `05-提交包核验/` | `check-package.ps1`（默认只读，`-Build` 才打包）、`核验报告.md`、`dist/校园帮-提交包.zip` |
| UI 走查 | — | 18 个页面 × 明暗双主题，全部截图看过（此前只看了 8 个） |

### 20.2 走查抓到的两个真 bug

| # | 缺陷 | 原因 | 修法 |
|---|---|---|---|
| 1 | **组织列表页永远停在「正在加载…」** | `orgs.html` 里 `if (requireLogin()) { init(); }` 写在 `const TYPES` 之前。`init()` 同步调 `renderTabs()`，访问 `TYPES` 时它还在暂时性死区 → `ReferenceError` → 后面的 `load()` 根本没跑 | 把 `const TYPES` 提到 `init()` 之前 |
| 2 | 夜间模式下「选择文件」按钮与勾选框是浏览器默认浅色 | 原生控件没做主题化 | `accent-color: var(--accent)` + `::file-selector-button` 走 token |
| 3 | 访问不存在的地址返回 **500**（应为 404） | 静态资源找不到时 Spring 6.1+ 抛 `NoResourceFoundException`，被兜底 handler 接住 | 单独接住 `NoResourceFoundException` / `NoHandlerFoundException`，返回 404/1004 |

**第 3 个是「验证方式」给的**：功能测试不会去访问错地址，是顺手 curl 了一个拼错的路径才发现的。
访问 `/no-such-page.html` 得到「服务器开小差了」，把「你走错门」说成「屋里着火了」。

**第 1 个值得单独记**：前端回归 39 项全绿、Java 242 项全绿，页面照样转圈。
静态检查只看语法和选择器，不看执行顺序。**这类 bug 只有真的把页面打开才看得见。**

### 20.3 验证结果（新 jar 上重跑一遍）

| 项 | 结果 | 备注 |
|---|---|---|
| `mvn -B package` | BUILD SUCCESS，**242 项测试通过** | 打包前必须先停掉正在运行的实例，否则 `repackage` 无法重命名被占用的 jar |
| `pg-e2e.test.js` | **99/99** | 干净测试库 `campus_bang_test` |
| `pg-concurrency.test.js` | **7/7** | 顺序见下 |
| `frontend-regression.test.js` | **39/39** | 无浏览器依赖 |
| 提交包核验 | **0 失败 / 3 警告** | 228 文件 1.44 MB，zip 0.68 MB，无 `target/`／`.backup/`／`upload/` |

**并发脚本的顺序是硬约束**（本轮踩了两次才发现）：

```
建库 → 跑 e2e → 重启应用（清内存限流） → psql 把 type=2 的消息置为过期 → 跑并发
```

- 跳过 `psql update`：失败 1 项（临时联系方式到期没生效）；
- 跑第二遍并发：失败 2 项（`Cannot read properties of null`，因为上一遍已经把评论删了、收藏切了）。

**它是有状态的、只能跑一次**，要重跑必须重建测试库。这一条已写进 `STATUS.md` 第四节。

### 20.4 提交包的两个数字

- **源码 1.44 MB**，zip **0.68 MB**，上限 10 MB，余量 8.56 MB；
- **jar 30.6 MB**，是源码包的 21 倍，所以 `target/` 必须排除——老师 `mvn package` 一次就有。

### 20.5 三条留给下一个人

1. **部署说明里最容易失效的是路径**：`start-db.bat` / `start-app.bat` 写死了开发机的
   `D:\dev\jdk21\...` 与 `D:\dev\pgdata`，换机器第一件事就是改这两行，否则「双击没反应」。
2. **演示库 `kid_food_record` 仍是 7 张表**：直接双击启动，组织／举报／看板／通知页会报
   `relation "b_org" does not exist`。跑一遍四个 migration 就正常（增量、无 DROP、可重复执行）。
3. **报告是 Markdown**：课程要 docx 就自己转，内容结构是标准 Markdown，转换不丢东西。







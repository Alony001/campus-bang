# 数据库脚本说明

## 目标库

**PostgreSQL 16**，库名 `kid_food_record`。**不依赖任何脚手架**，空库两条命令建完。

| 文件 | 状态 | 说明 |
|---|---|---|
| `schema-pg.sql` | **现行（空库初始化）** | **26 张表**，自包含（含 `sys_user`）。**开头有 DROP，不能对已有数据的库跑** |
| `seed-pg.sql` | **现行** | 演示数据，4 个账号密码统一 `123456` |
| `migration-v2-tool-stats.sql` | 现行（增量） | 7 → 15 张：收藏、工具四张、治理、洞察、商业位 |
| `migration-v3-join-notify-guard.sql` | 现行（增量） | 15 → 18 张：组队报名、站内通知、登录失败计数 |
| `migration-v4-appeal-relation.sql` | 现行（增量） | 18 → 23 张：申诉、DB 限流、关注、通讯录、黑名单；加 `content_version`、`target_owner_id` |
| `migration-v5-org-media-publicity.sql` | 现行（增量） | 23 → 26 张：组织、组织成员、帖子多图；加 `org_id`、`published` |
| `schema.sql` / `seed.sql` | 已废弃 | MySQL 版本，仅作字段设计参考，不要执行 |

四个 migration 全部 `IF NOT EXISTS` / 带 `DO $$` 判断，无 DROP，可重复执行。

## 执行顺序

**空库（新环境、测试库）**：

```bash
createdb -U postgres kid_food_record
psql -U postgres -d kid_food_record -f schema-pg.sql
psql -U postgres -d kid_food_record -f seed-pg.sql
```

**已有数据的库（业务库升级，按顺序四个都跑）**：

```bash
psql -U postgres -d kid_food_record -f migration-v2-tool-stats.sql
psql -U postgres -d kid_food_record -f migration-v3-join-notify-guard.sql
psql -U postgres -d kid_food_record -f migration-v4-appeal-relation.sql
psql -U postgres -d kid_food_record -f migration-v5-org-media-publicity.sql
```

**二选一，不要都跑。** 空库跑 schema 就够；老库只能跑 migration，跑 schema 会清空数据。

## 26 张表

| 表 | 域 | 用途 |
|---|---|---|
| `sys_user` | 身份 | 用户、认证状态、角色 |
| `sys_oper_log` | 身份 | 操作日志（课程加分项） |
| `sys_login_fail` | 身份 | 登录失败计数与临时锁定（账号 5 次／IP 20 次） |
| `sys_rate_limit` | 身份 | 限流计数（多实例共享，`rate-limit.backend=db` 时启用） |
| `b_post` | 内容 | 帖子与四态；`content_version` 解析乐观锁、`org_id` 圈内帖 |
| `b_comment` | 内容 | 评论与楼中楼 |
| `b_favorite` | 内容 | 收藏（取消走物理删除） |
| `b_post_join` | 内容 | 组队报名（一人一帖一条有效记录） |
| `b_post_image` | 内容 | 帖子配图，最多三张，编辑整体替换 |
| `b_im_conversation` | 关系 | 会话 |
| `b_im_message` | 关系 | 消息（含临时联系方式，带过期） |
| `b_notification` | 关系 | 站内通知（回复／举报结果／有人报名） |
| `b_follow` | 关系 | 关注，单向 |
| `b_contact` | 关系 | 通讯录好友申请与关系 |
| `b_user_block` | 关系 | 黑名单（只挡私信与关注） |
| `b_org` | 组织 | 班级／课程／社团 |
| `b_org_member` | 组织 | 组织成员与审核状态 |
| `b_parse_log` | 解析 | 规则解析日志 |
| `b_timetable` | 工具 | 课表条目（**不含任何教务凭据**） |
| `b_timetable_policy` | 工具 | 教务同步准入开关（L0 默认关闭） |
| `b_deadline` | 工具 | 作业与 DDL 提醒 |
| `b_room_report` | 工具 | 空教室众包上报 |
| `b_report` | 治理 | 举报与处置留痕；`published` 处置公示 |
| `b_report_appeal` | 治理 | 申诉，一人一案一次 |
| `stat_daily` | 洞察 | 日粒度统计快照 |
| `b_ad_slot` | 商业 | 广告位（默认关闭） |

表里**没有** `tenant_id`、没有 `create_dept`。主键统一叫 `id`（`stat_daily` 例外，主键是日期）。

## 必须记住的设计点

**1. 会话唯一键用生成列 `post_key`，不是 `post_id`**

```sql
post_key bigint GENERATED ALWAYS AS (COALESCE(post_id, 0)) STORED,
CONSTRAINT uk_conv_post_users UNIQUE (post_key, user_a_id, user_b_id)
```

`post_id` 可为空（支持无帖私信），而唯一索引把多个 NULL 视为互不相同。直接用 `post_id`，「同两人无帖会话」会重复创建，F05 的验收标准就废了。

**2. 时间字段统一 `create_time` / `update_time`**

全库一致，`MetaObjectHandler` 一次配好。**不要用 `created_at` / `updated_at`**，否则自动填充不生效。

**3. `b_parse_log` / `stat_daily` / `b_post_image` 不继承 `BaseEntity`**

它们只写不改（或由任务写入），没有 `update_*`。对应实体不要继承公共 `BaseEntity`，否则插入会报 `column "update_time" does not exist`。

**4. `b_favorite` 的取消收藏是物理删除**

不用 `is_deleted`。软删除会让唯一键 `(user_id, post_id)` 被历史行占住，取消后重新收藏撞键。这是全库唯一的例外，写在注释里。

**5. `b_report.target_id` 没有外键**

目标是 post／comment／user 三类，一个外键表达不了。业务表全是软删除，行不会消失，所以不会出现悬空引用。
但 `b_report.target_owner_id` **必须有**：内容被删后 `selectById` 查不到人，申诉就没法确认「谁是受害者」。

**6. 部分唯一索引一律带 `WHERE is_deleted = 0`**

关注、通讯录、拉黑、组织成员、申诉都是「删了还能再来一次」。
写成全表唯一，用户取关后就永远关注不回来了。

**7. 解析结果按 `content_version` 条件写回**

```sql
update b_post set parsed_tags = ... where id = ? and content_version = ?
```

两个标签页同时编辑时，晚到的旧解析影响 0 行、直接丢弃。不带版本号就是「谁最后写谁赢」，用户会看到改过的价格被旧值盖回去。

## 演示数据

| 账号 | 昵称 | 角色 | 用途 |
|---|---|---|---|
| `20220101` | 陈默 | 学生 | 卖家，帖子 1、2、6 的作者；5 门课、3 条 DDL；「计算机学院 2022 级」负责人 |
| `20220102` | 林小雨 | 学生 | 买家，发起会话；关注了陈默；给赵一鸣发过好友申请 |
| `20220103` | 赵一鸣 | 学生 | 第三人，验证越权不可穿透；「羽毛球社」负责人 |
| `admin` | 管理员 | 管理员 | 内容治理、申诉复核、商业位、准入开关 |

密码统一 `123456`，哈希由 `spring-security-crypto` 6.5.11 现场生成并 `checkpw` 验证，不是抄的。

## 验证语句

```sql
SELECT COUNT(*) FROM information_schema.tables
 WHERE table_schema='public' AND table_type='BASE TABLE';        -- 26
SELECT COUNT(*) FROM b_post;                                     -- 6
SELECT COUNT(*) FROM sys_user;                                   -- 4
SELECT id, title, status FROM b_post WHERE board_code='trade';   -- 两条同名，状态 1 与 2
SELECT post_id, post_key FROM b_im_conversation;                 -- post_key = 1
SELECT COUNT(*) FROM b_org;                                      -- 2
SELECT school_name, level FROM b_timetable_policy;               -- 本校 0
SELECT COUNT(*) FROM b_ad_slot WHERE enabled = 1;                -- 0，默认关闭
SELECT COUNT(*) FROM b_report WHERE status = 0;                  -- 1，待处理
```

## 验证状态

脚本已在 **PostgreSQL 16.9** 上实际执行通过（最近一次 2026-12-02，独立测试库 `campus_bang_test`）：
**26 张表**、4 个账号、6 帖、4 评论、5 门课、3 条 DDL、2 条报名、2 条通知、1 关注、1 好友申请、2 个组织、1 条待处理举报、2 条关闭的广告素材，`exit=0`，零报错。

**不要对已有业务库重跑 `schema-pg.sql`**：脚本开头有 `DROP TABLE ... CASCADE`，会清空现有数据。
业务库升级按顺序跑四个 migration；联测请新建独立库：

```bash
createdb -h 127.0.0.1 -U postgres campus_bang_test
psql -h 127.0.0.1 -U postgres -d campus_bang_test -f schema-pg.sql
psql -h 127.0.0.1 -U postgres -d campus_bang_test -f seed-pg.sql
```

## Windows 上的两个坑（都踩过）

1. **中文注释报 `encoding "GBK" has no equivalent`**
   → `set PGCLIENTENCODING=UTF8`（PowerShell：`$env:PGCLIENTENCODING='UTF8'`）。

2. **`'cat' 不是内部或外部命令`**
   → psql 读 `PAGER` 环境变量，而 Git Bash 的 `cat` 在纯 Windows 环境下不可执行。
   解决：`set PAGER=more`，或在命令里加 `-P pager=off`。

另外：PowerShell 里 `psql ... | Select-Object -First 2` 会**提前关闭管道**，把 psql 进程杀掉，
导致脚本只执行了一半（表建了一半，seed 报 `relation "b_post" does not exist`）。
要么不加 `-First`，要么用 `| Out-Null`。

## 已知风险

- 脚本是「空库初始化」而非增量迁移：后续改表结构要另写 migration，不能重跑本脚本。
- `b_post.content` 为 `text`，应用层限制 5000 字；`b_comment.content` 500 字；`b_im_message.content` 1000 字。绕过应用直接写库不受这些限制。
- `b_post_image` 在编辑帖子时**整体替换**（先删后插），没有图片级历史；帖子被删时图片行一起删。
- 旧 `schema.sql` / `seed.sql` 是 MySQL 版本且含已废弃的邀请码设计，仅作历史参考，不是现行初始化入口。

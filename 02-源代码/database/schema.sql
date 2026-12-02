-- ============================================================
-- ⚠️ 已废弃：本文件是 MySQL 版本，仅作字段设计参考，不要执行。
--    目标库已改为 PostgreSQL（脚手架 whoami-plus 默认），
--    请使用 schema-pg.sql + seed-pg.sql。
--    改造说明见 HANDOFF.md 第 6 节。
-- ============================================================

-- ============================================================
-- 校园帮 · 建库建表脚本
-- 目标：MySQL 8.0+ / InnoDB / utf8mb4
-- 用法：mysql -u root -p < schema.sql
-- 说明：脚本可重复执行（先 DROP TABLE，不 DROP DATABASE）
-- ============================================================

CREATE DATABASE IF NOT EXISTS campus_help
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

USE campus_help;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS parse_log;
DROP TABLE IF EXISTS gov_operation_log;
DROP TABLE IF EXISTS im_message;
DROP TABLE IF EXISTS im_conversation;
DROP TABLE IF EXISTS comment;
DROP TABLE IF EXISTS post;
DROP TABLE IF EXISTS sys_timetable_policy;
DROP TABLE IF EXISTS sys_invite_code;
DROP TABLE IF EXISTS sys_email_code;
DROP TABLE IF EXISTS sys_user;
DROP TABLE IF EXISTS sys_school;

SET FOREIGN_KEY_CHECKS = 1;

-- ------------------------------------------------------------
-- 1. 学校
-- 邮箱域做成配置，加一所学校只插一行，不改代码
-- ------------------------------------------------------------
CREATE TABLE sys_school (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  name          VARCHAR(64)     NOT NULL                COMMENT '学校全称',
  email_domain  VARCHAR(64)     NOT NULL                COMMENT '校园邮箱后缀，如 stu.example.edu.cn',
  status        TINYINT         NOT NULL DEFAULT 1      COMMENT '1 启用 0 停用',
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_email_domain (email_domain)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学校';

-- ------------------------------------------------------------
-- 2. 用户
-- token_version：每次登录 +1，JWT 内版本不一致即拒绝，实现旧会话失效
-- ------------------------------------------------------------
CREATE TABLE sys_user (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  nickname       VARCHAR(32)     NOT NULL                COMMENT '昵称 2-16 字',
  email          VARCHAR(128)    DEFAULT NULL            COMMENT '校园邮箱，认证依据',
  password_hash  VARCHAR(72)     NOT NULL                COMMENT 'BCrypt，固定 60 字符',
  school_id      BIGINT UNSIGNED DEFAULT NULL,
  dept           VARCHAR(64)     DEFAULT NULL            COMMENT '院系',
  grade          SMALLINT        DEFAULT NULL            COMMENT '入学年份',
  avatar_url     VARCHAR(255)    DEFAULT NULL,
  bio            VARCHAR(200)    DEFAULT NULL,
  auth_status    TINYINT         NOT NULL DEFAULT 0      COMMENT '0 游客 1 待验证 2 已认证',
  smart_assist   TINYINT         NOT NULL DEFAULT 1      COMMENT '智能辅助开关 1 开 0 关',
  role           TINYINT         NOT NULL DEFAULT 0      COMMENT '0 学生 1 管理员',
  token_version  INT UNSIGNED    NOT NULL DEFAULT 0,
  status         TINYINT         NOT NULL DEFAULT 1      COMMENT '1 正常 0 封禁',
  last_login_at  DATETIME        DEFAULT NULL,
  created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_email (email),
  KEY idx_school_dept (school_id, dept),
  KEY idx_auth (auth_status),
  CONSTRAINT fk_user_school FOREIGN KEY (school_id) REFERENCES sys_school (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户';

-- ------------------------------------------------------------
-- 3. 邮箱验证码
-- ------------------------------------------------------------
CREATE TABLE sys_email_code (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  email       VARCHAR(128)    NOT NULL,
  code        CHAR(6)         NOT NULL,
  purpose     TINYINT         NOT NULL                COMMENT '1 注册 2 找回密码 3 换绑',
  expire_at   DATETIME        NOT NULL,
  used_at     DATETIME        DEFAULT NULL            COMMENT '非空即已使用',
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_email_purpose (email, purpose, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='邮箱验证码';

-- ------------------------------------------------------------
-- 4. 邀请码（邮箱域不可用时的兜底准入）
-- ------------------------------------------------------------
CREATE TABLE sys_invite_code (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  code        CHAR(12)        NOT NULL,
  school_id   BIGINT UNSIGNED NOT NULL,
  created_by  BIGINT UNSIGNED DEFAULT NULL,
  used_by     BIGINT UNSIGNED DEFAULT NULL,
  expire_at   DATETIME        DEFAULT NULL,
  used_at     DATETIME        DEFAULT NULL,
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code),
  KEY idx_school (school_id),
  CONSTRAINT fk_invite_school FOREIGN KEY (school_id) REFERENCES sys_school (id),
  CONSTRAINT fk_invite_user FOREIGN KEY (used_by) REFERENCES sys_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='邀请码';

-- ------------------------------------------------------------
-- 5. 帖子
-- status：1 进行中 2 已办结 3 已撤回 4 已过期（终态不可回退）
-- ------------------------------------------------------------
CREATE TABLE post (
  id              BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT,
  user_id         BIGINT UNSIGNED  NOT NULL,
  board_code      VARCHAR(24)      NOT NULL               COMMENT 'lost/trade/team/course/news',
  category        VARCHAR(32)      DEFAULT NULL           COMMENT '板块内分类',
  title           VARCHAR(100)     NOT NULL,
  content         TEXT             NOT NULL,
  cover_image     VARCHAR(255)     DEFAULT NULL,
  status          TINYINT          NOT NULL DEFAULT 1     COMMENT '1 进行中 2 已办结 3 已撤回 4 已过期',
  deadline        DATETIME         DEFAULT NULL,
  capacity        SMALLINT UNSIGNED DEFAULT NULL          COMMENT '组队人数上限',
  joined_count    SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  view_count      INT UNSIGNED     NOT NULL DEFAULT 0,
  comment_count   INT UNSIGNED     NOT NULL DEFAULT 0,
  favorite_count  INT UNSIGNED     NOT NULL DEFAULT 0,
  parsed_tags     JSON             DEFAULT NULL           COMMENT '规则提取的结构化属性',
  parsed_summary  VARCHAR(500)     DEFAULT NULL           COMMENT '评论串摘要（V2）',
  is_deleted      TINYINT          NOT NULL DEFAULT 0     COMMENT '软删除',
  closed_at       DATETIME         DEFAULT NULL           COMMENT '进入终态时间',
  created_at      DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_board_status_time (board_code, status, created_at DESC),
  KEY idx_user_time (user_id, created_at DESC),
  KEY idx_status_deadline (status, deadline),
  KEY idx_title (title(32)),
  CONSTRAINT fk_post_user FOREIGN KEY (user_id) REFERENCES sys_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='帖子';

-- ------------------------------------------------------------
-- 6. 评论（parent_id 非空即楼中楼）
-- ------------------------------------------------------------
CREATE TABLE comment (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  post_id     BIGINT UNSIGNED NOT NULL,
  user_id     BIGINT UNSIGNED NOT NULL,
  parent_id   BIGINT UNSIGNED DEFAULT NULL            COMMENT 'NULL 为一级评论',
  content     VARCHAR(500)    NOT NULL,
  is_deleted  TINYINT         NOT NULL DEFAULT 0,
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_post_time (post_id, created_at),
  KEY idx_parent (parent_id),
  CONSTRAINT fk_comment_post FOREIGN KEY (post_id) REFERENCES post (id),
  CONSTRAINT fk_comment_user FOREIGN KEY (user_id) REFERENCES sys_user (id),
  CONSTRAINT fk_comment_parent FOREIGN KEY (parent_id) REFERENCES comment (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='评论';

-- ------------------------------------------------------------
-- 7. 会话
-- 唯一键必须用 post_key 而不是 post_id：
-- post_id 可为 NULL，MySQL 唯一索引中多个 NULL 视为互不相同，
-- 直接用 post_id 会让「同两人无帖会话」重复创建。
-- post_key 由生成列把 NULL 归一为 0，唯一键才真正生效。
-- ------------------------------------------------------------
CREATE TABLE im_conversation (
  id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  post_id          BIGINT UNSIGNED DEFAULT NULL,
  post_key         BIGINT UNSIGNED GENERATED ALWAYS AS (IFNULL(post_id, 0)) STORED,
  user_a_id        BIGINT UNSIGNED NOT NULL           COMMENT '两个 id 中较小者',
  user_b_id        BIGINT UNSIGNED NOT NULL           COMMENT '两个 id 中较大者',
  last_message_at  DATETIME        DEFAULT NULL,
  created_at       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_post_users (post_key, user_a_id, user_b_id),
  KEY idx_a_time (user_a_id, last_message_at DESC),
  KEY idx_b_time (user_b_id, last_message_at DESC),
  CONSTRAINT fk_conv_post FOREIGN KEY (post_id) REFERENCES post (id) ON DELETE SET NULL,
  CONSTRAINT fk_conv_user_a FOREIGN KEY (user_a_id) REFERENCES sys_user (id),
  CONSTRAINT fk_conv_user_b FOREIGN KEY (user_b_id) REFERENCES sys_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话';

-- ------------------------------------------------------------
-- 8. 消息
-- type=2 为临时联系方式，expire_at 到期后正文不再返回给对端
-- ------------------------------------------------------------
CREATE TABLE im_message (
  id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  conversation_id  BIGINT UNSIGNED NOT NULL,
  sender_id        BIGINT UNSIGNED NOT NULL,
  content          VARCHAR(1000)   NOT NULL,
  type             TINYINT         NOT NULL DEFAULT 1  COMMENT '1 文本 2 临时联系方式',
  expire_at        DATETIME        DEFAULT NULL,
  is_read          TINYINT         NOT NULL DEFAULT 0,
  created_at       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_conv_time (conversation_id, created_at),
  KEY idx_unread (conversation_id, is_read),
  CONSTRAINT fk_msg_conv FOREIGN KEY (conversation_id) REFERENCES im_conversation (id),
  CONSTRAINT fk_msg_sender FOREIGN KEY (sender_id) REFERENCES sys_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='消息';

-- ------------------------------------------------------------
-- 9. 操作日志（只追加，不提供修改与删除接口）
-- ------------------------------------------------------------
CREATE TABLE gov_operation_log (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id      BIGINT UNSIGNED DEFAULT NULL,
  action       VARCHAR(48)     NOT NULL             COMMENT 'LOGIN/POST_CREATE/POST_CLOSE/...',
  target_type  VARCHAR(24)     DEFAULT NULL         COMMENT 'post/comment/user',
  target_id    BIGINT UNSIGNED DEFAULT NULL,
  ip           VARCHAR(45)     DEFAULT NULL,
  detail       VARCHAR(500)    DEFAULT NULL         COMMENT '只记事实，不记密码与私信正文',
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at DESC),
  KEY idx_action_time (action, created_at DESC),
  CONSTRAINT fk_log_user FOREIGN KEY (user_id) REFERENCES sys_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='操作日志';

-- ------------------------------------------------------------
-- 10. 解析日志
-- 不接模型，因此没有 token 与费用字段
-- ------------------------------------------------------------
CREATE TABLE parse_log (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id      BIGINT UNSIGNED DEFAULT NULL,
  task_type    VARCHAR(24)     NOT NULL             COMMENT 'EXTRACT/HINT/QUERY/MATCH',
  ref_type     VARCHAR(24)     DEFAULT NULL,
  ref_id       BIGINT UNSIGNED DEFAULT NULL,
  input_hash   CHAR(32)        DEFAULT NULL         COMMENT '入参哈希，不存原文',
  rule_hit     VARCHAR(64)     DEFAULT NULL,
  hit_count    TINYINT         NOT NULL DEFAULT 0   COMMENT '命中槽位数，0 表示未识别',
  output_json  JSON            DEFAULT NULL,
  latency_ms   INT UNSIGNED    DEFAULT NULL,
  status       TINYINT         NOT NULL DEFAULT 1   COMMENT '1 命中 2 未命中 3 异常',
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_type_time (task_type, created_at DESC),
  KEY idx_status (status, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='解析日志';

-- ------------------------------------------------------------
-- 11. 课表同步策略（V1 起用；当前阶段功能暂缓，表结构先建好）
-- level：0 未谈拢关闭 1 谈拢后开
-- ------------------------------------------------------------
CREATE TABLE sys_timetable_policy (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  school_id      BIGINT UNSIGNED NOT NULL,
  level          TINYINT         NOT NULL DEFAULT 0   COMMENT '0 关闭 1 已授权',
  authorized_by  VARCHAR(64)     DEFAULT NULL,
  authorized_at  DATETIME        DEFAULT NULL,
  evidence_ref   VARCHAR(255)    DEFAULT NULL         COMMENT '凭据存放位置，不存凭据本身',
  adapter_key    VARCHAR(48)     DEFAULT NULL,
  note           VARCHAR(255)    DEFAULT NULL,
  created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_school (school_id),
  KEY idx_level (level),
  CONSTRAINT fk_policy_school FOREIGN KEY (school_id) REFERENCES sys_school (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='课表同步策略';

-- ============================================================
-- 建表完成。共 11 张表（MVP 10 张 + 课表策略表）。
-- 下一步执行 seed.sql 写入初始测试数据。
-- ============================================================

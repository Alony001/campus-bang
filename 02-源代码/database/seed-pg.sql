-- ============================================================
-- 校园帮 · 演示数据（PostgreSQL 16）
-- 前置：schema-pg.sql 已执行
--
-- 三个演示账号，密码统一 123456（BCrypt 哈希已用 spring-security-crypto 6.5.11 实测通过）
--   20220101 / 123456  甲 · 陈默    卖家
--   20220102 / 123456  乙 · 林小雨  买家
--   20220103 / 123456  丙 · 赵一鸣  第三人（用于验证「私信第三人读不到」）
-- ============================================================

-- ------------------------------------------------------------
-- 用户
-- ------------------------------------------------------------
INSERT INTO sys_user (id, user_name, nick_name, email, password, campus_dept, grade, auth_status, role, bio) VALUES
  (1, '20220101', '陈默',   'chenmo@campus.edu.cn',  '$2a$10$t5Q2yA0eVPZcGE6hTTVKs.eDXPW27QDpGkLFo5MXXl3td7jrat2WG', '计算机学院',   2022, 2, 0, '大三，常出二手教材'),
  (2, '20220102', '林小雨', 'linxy@campus.edu.cn',   '$2a$10$ZTvoGZ5s4vxQZFrKHkY4vecRGhsfNP4AqNDyHpnU..ynxALDfG1QC', '外国语学院',   2023, 2, 0, '找书、找队友'),
  (3, '20220103', '赵一鸣', 'zhaoym@campus.edu.cn',  '$2a$10$bGrp0Vx75CFevtv1BCkgdOz9tacWbbDjThgkvo/Vp0L.W3A6LY9oa', '机械工程学院', 2021, 2, 0, '路过帮顶'),
  (4, 'admin',    '管理员', 'admin@campus.edu.cn',   '$2a$10$t5Q2yA0eVPZcGE6hTTVKs.eDXPW27QDpGkLFo5MXXl3td7jrat2WG', '信息中心',     NULL, 2, 1, '内容治理')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 帖子
-- id=1、2 为同名不同状态的两条教材帖，用于验证「首页默认不显示已办结」
-- 甲=1（卖家）／乙=2（买家）／丙=3（第三人）
-- ------------------------------------------------------------
INSERT INTO b_post (id, user_id, board_code, category, title, content, status, deadline, capacity, joined_count, view_count, create_time) VALUES
  (1, 1, 'trade',  'textbook', '出《数据结构》第三版', '九成新，有少量铅笔笔记，20 元，北区宿舍楼下自取。', 1, '2026-12-20 23:59:59', NULL, 0, 128, '2026-11-28 10:20:00'),
  (2, 1, 'trade',  'textbook', '出《数据结构》第三版', '已出，感谢。', 2, '2026-11-25 23:59:59', NULL, 0, 96, '2026-11-20 09:00:00'),
  (3, 3, 'lost',   'card',     '捡到一张校园卡，姓名最后一个字是「婷」', '今天中午在图书馆三楼自习区捡到，已交到图书馆一楼服务台。', 1, '2026-12-10 23:59:59', NULL, 0, 210, '2026-11-29 13:40:00'),
  (4, 2, 'team',   'ball',     '周三晚羽毛球，缺两人', '体育馆 3 号场，19:00-21:00，水平随意，AA 场地费。', 1, '2026-12-03 18:00:00', 4, 2, 88, '2026-11-29 20:15:00'),
  (5, 2, 'course', 'network',  '计算机网络期末给分怎么样', '听说张老师的课平时分占比高，有上过的同学说说吗。', 1, NULL, NULL, 0, 143, '2026-11-30 08:05:00'),
  (6, 1, 'news',   NULL,       '期末考试安排已发布', '请到教务处网站查看，本文仅作提醒。', 1, NULL, NULL, 0, 320, '2026-11-30 09:00:00')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 评论：乙问版次，甲答第三版（对应 F04 的公开问答验收）
-- ------------------------------------------------------------
INSERT INTO b_comment (id, post_id, user_id, parent_id, content, create_time) VALUES
  (1, 1, 2, NULL, '请问是第三版吗？', '2026-11-28 11:02:00'),
  (2, 1, 1, 1,    '对，第三版，机械工业出版社那本。', '2026-11-28 11:15:00'),
  (3, 2, 3, NULL, '来晚了。', '2026-11-26 15:30:00'),
  (4, 3, 1, NULL, '帮顶，希望失主看到。', '2026-11-29 14:10:00')
ON CONFLICT (id) DO NOTHING;

-- 同步评论计数
UPDATE b_post p
SET comment_count = (SELECT COUNT(*) FROM b_comment c WHERE c.post_id = p.id AND c.is_deleted = 0)
WHERE EXISTS (SELECT 1 FROM b_comment c WHERE c.post_id = p.id);

-- ------------------------------------------------------------
-- 会话与消息：乙就帖子 1 联系甲
-- user_a_id 取较小值、user_b_id 取较大值，唯一键才成立
-- ------------------------------------------------------------
INSERT INTO b_im_conversation (id, post_id, user_a_id, user_b_id, last_message_at, create_time) VALUES
  (1, 1, 1, 2, '2026-11-28 11:20:00', '2026-11-28 11:18:00')
ON CONFLICT (id) DO NOTHING;

INSERT INTO b_im_message (id, conversation_id, sender_id, content, type, is_read, create_time) VALUES
  (1, 1, 2, '同学你好，书还在吗？', 1, 1, '2026-11-28 11:18:00'),
  (2, 1, 1, '在的，第三版，今晚七点北区宿舍楼下可以吗？', 1, 0, '2026-11-28 11:20:00')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 规则解析日志：发帖时自动抽取的槽位，用于 D6 解析域的演示
-- ------------------------------------------------------------
INSERT INTO b_parse_log (id, user_id, task_type, ref_type, ref_id, rule_hit, hit_count, output_json, latency_ms, status) VALUES
  (1, 1, 'EXTRACT', 'post', 1, 'textbook@book_title+price', 3, '{"book":"数据结构","version":"第三版","price":20,"location":"北区宿舍"}'::jsonb, 4, 1),
  (2, 2, 'EXTRACT', 'post', 4, 'team@time+venue',           2, '{"time":"周三19:00-21:00","venue":"体育馆3号场"}'::jsonb, 3, 1),
  (3, 3, 'EXTRACT', 'post', 3, 'lost@item+place',           2, '{"item":"校园卡","place":"图书馆三楼"}'::jsonb, 3, 1)
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 收藏：乙收藏了甲的教材帖（对应「我收藏的还在售吗」）
-- ------------------------------------------------------------
INSERT INTO b_favorite (id, user_id, post_id, create_time) VALUES
  (1, 2, 1, '2026-11-28 11:25:00'),
  (2, 3, 4, '2026-11-30 09:30:00')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 课表：甲的 5 门课（手工录入形态，source=1）
-- 周二 3-4 节与周四 3-4 节是同一门课拆的两行
-- ------------------------------------------------------------
INSERT INTO b_timetable (id, user_id, course_name, teacher, location, weekday, start_section, end_section, week_start, week_end, week_type, color, source) VALUES
  (1, 1, '数据结构',   '王建国', '教三 201', 1, 1,  2,  1, 16, 0, 0, 1),
  (2, 1, '计算机网络', '张丽',   '教三 305', 2, 3,  4,  1, 16, 0, 1, 1),
  (3, 1, '计算机网络', '张丽',   '教三 305', 4, 3,  4,  1, 16, 0, 1, 1),
  (4, 1, '操作系统',   '李强',   '教二 108', 3, 5,  6,  1, 16, 0, 2, 1),
  (5, 1, '体育（羽毛球）', '陈刚', '体育馆',   5, 7,  8,  2, 16, 2, 3, 1)
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 教务同步准入开关：本校默认 L0 关闭
-- 没有任何 adapter 实现，这一行只是把「默认关闭」写进数据里
-- ------------------------------------------------------------
INSERT INTO b_timetable_policy (id, school_name, level, remark) VALUES
  (1, '本校', 0, '未与学校达成书面授权，L0 关闭；课表走 CSV 导入与手动录入')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- DDL 提醒：甲的三条作业
-- ------------------------------------------------------------
INSERT INTO b_deadline (id, user_id, course_name, title, due_at, remind_at, done, ref_post_id) VALUES
  (1, 1, '数据结构',   '实验四 图的遍历',       '2026-12-05 23:59:00', '2026-12-04 20:00:00', 0, NULL),
  (2, 1, '计算机网络', '第三章课后习题',        '2026-12-08 23:59:00', '2026-12-07 20:00:00', 0, NULL),
  (3, 1, '操作系统',   '课程设计开题报告',      '2026-11-28 23:59:00', NULL,                  1, NULL)
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 空教室众包：周三 5-6 节，教二 108 两人报占用、一人报空闲
-- ------------------------------------------------------------
INSERT INTO b_room_report (id, building, room_no, weekday, start_section, end_section, busy, report_date, reporter_id) VALUES
  (1, '教二', '108', 3, 5, 6, 1, CURRENT_DATE, 1),
  (2, '教二', '108', 3, 5, 6, 1, CURRENT_DATE, 3),
  (3, '教二', '108', 3, 5, 6, 0, CURRENT_DATE, 2),
  (4, '教三', '201', 1, 1, 2, 0, CURRENT_DATE, 2),
  (5, '教三', '305', 2, 3, 4, 1, CURRENT_DATE, 3)
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 举报：丙举报帖子 5 疑似广告，待处理（管理员演示队列里有活干）
-- ------------------------------------------------------------
INSERT INTO b_report (id, target_type, target_id, reason_code, detail, reporter_id, status) VALUES
  (1, 'post', 5, 'spam', '正文末尾带了一个外部链接，看着像引流。', 3, 0)
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 广告位：两条素材都 enabled=0
-- 默认关闭不是「没数据」，是「有数据但关着」，这样开启流程可演示
-- ------------------------------------------------------------
INSERT INTO b_ad_slot (id, position, title, subtitle, link_url, advertiser, category, enabled, weight) VALUES
  (1, 'feed',   '图书馆自习室延长开放', '考试周 22:30 闭馆，凭校园卡入馆', 'https://example.edu.cn/library', '校图书馆', 'campus', 0, 10),
  (2, 'mobile', '校园二手市集 · 每月一场', '本周六 9:00 北区广场', 'https://example.edu.cn/market', '学生会', 'campus', 0, 5)
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 统计快照：近三天，只用于让趋势图有历史可画
-- 当天数据由接口实时补算，不写进快照
-- ------------------------------------------------------------
INSERT INTO stat_daily (stat_date, post_count, done_count, comment_count, new_user_count, active_user_count, conv_count, msg_count) VALUES
  (CURRENT_DATE - 2, 4, 1, 6, 1, 3, 1, 5),
  (CURRENT_DATE - 1, 6, 2, 9, 2, 4, 2, 11)
ON CONFLICT (stat_date) DO NOTHING;

-- ------------------------------------------------------------
-- 组队报名：帖子 4「周三晚羽毛球，缺两人」上限 4 人，已报 2 人
-- 报名的是甲(1)与丙(3)，作者是乙(2)——作者不能报自己的名
-- ------------------------------------------------------------
INSERT INTO b_post_join (id, post_id, user_id, create_time) VALUES
  (1, 4, 1, '2026-11-29 21:00:00'),
  (2, 4, 3, '2026-11-30 09:12:00')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 站内通知：甲的两条（一条未读、一条已读）
-- ------------------------------------------------------------
INSERT INTO b_notification (id, user_id, type, title, body, ref_type, ref_id, is_read, create_time) VALUES
  (1, 1, 'reply',   '林小雨 回复了你的帖子', '请问是第三版吗？', 'post', 1, 0, '2026-11-28 11:02:00'),
  (2, 1, 'join',    '有人报名了你的组队',   '周三晚羽毛球，缺两人（2/4）', 'post', 4, 1, '2026-11-29 21:00:00')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 关系：乙关注甲；乙向丙发了一条好友申请（待通过）
-- ------------------------------------------------------------
INSERT INTO b_follow (id, follower_id, followee_id, create_time) VALUES
  (1, 2, 1, '2026-11-28 11:30:00')
ON CONFLICT (id) DO NOTHING;

INSERT INTO b_contact (id, user_id, contact_id, remark, status, create_time) VALUES
  (1, 2, 3, '球友', 0, '2026-11-30 10:00:00')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 组织：一个班级、一个社团；甲是班级负责人，丙是社团负责人
-- ------------------------------------------------------------
INSERT INTO b_org (id, name, org_type, intro, owner_id, join_type, member_count, create_time) VALUES
  (1, '计算机学院 2022 级', 'class', '本年级通知与互助', 1, 1, 2, '2026-11-20 09:00:00'),
  (2, '羽毛球社', 'club', '每周三晚体育馆，AA 场地费', 3, 0, 2, '2026-11-22 10:00:00')
ON CONFLICT (id) DO NOTHING;

INSERT INTO b_org_member (id, org_id, user_id, role, status, create_time) VALUES
  (1, 1, 1, 1, 1, '2026-11-20 09:00:00'),
  (2, 1, 2, 0, 1, '2026-11-20 10:00:00'),
  (3, 2, 3, 1, 1, '2026-11-22 10:00:00'),
  (4, 2, 1, 0, 1, '2026-11-23 11:00:00')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- 修正自增序列（显式插入 id 后必须做，否则后续 insert 会主键冲突）
-- ------------------------------------------------------------
SELECT setval(pg_get_serial_sequence('sys_user', 'id'),          (SELECT COALESCE(MAX(id),1) FROM sys_user));
SELECT setval(pg_get_serial_sequence('b_post', 'id'),            (SELECT COALESCE(MAX(id),1) FROM b_post));
SELECT setval(pg_get_serial_sequence('b_comment', 'id'),         (SELECT COALESCE(MAX(id),1) FROM b_comment));
SELECT setval(pg_get_serial_sequence('b_im_conversation', 'id'), (SELECT COALESCE(MAX(id),1) FROM b_im_conversation));
SELECT setval(pg_get_serial_sequence('b_im_message', 'id'),      (SELECT COALESCE(MAX(id),1) FROM b_im_message));
SELECT setval(pg_get_serial_sequence('b_parse_log', 'id'),       (SELECT COALESCE(MAX(id),1) FROM b_parse_log));
SELECT setval(pg_get_serial_sequence('b_favorite', 'id'),        (SELECT COALESCE(MAX(id),1) FROM b_favorite));
SELECT setval(pg_get_serial_sequence('b_timetable', 'id'),       (SELECT COALESCE(MAX(id),1) FROM b_timetable));
SELECT setval(pg_get_serial_sequence('b_timetable_policy', 'id'),(SELECT COALESCE(MAX(id),1) FROM b_timetable_policy));
SELECT setval(pg_get_serial_sequence('b_deadline', 'id'),        (SELECT COALESCE(MAX(id),1) FROM b_deadline));
SELECT setval(pg_get_serial_sequence('b_room_report', 'id'),     (SELECT COALESCE(MAX(id),1) FROM b_room_report));
SELECT setval(pg_get_serial_sequence('b_report', 'id'),          (SELECT COALESCE(MAX(id),1) FROM b_report));
SELECT setval(pg_get_serial_sequence('b_ad_slot', 'id'),         (SELECT COALESCE(MAX(id),1) FROM b_ad_slot));
SELECT setval(pg_get_serial_sequence('b_post_join', 'id'),       (SELECT COALESCE(MAX(id),1) FROM b_post_join));
SELECT setval(pg_get_serial_sequence('b_notification', 'id'),    (SELECT COALESCE(MAX(id),1) FROM b_notification));
SELECT setval(pg_get_serial_sequence('b_follow', 'id'),          (SELECT COALESCE(MAX(id),1) FROM b_follow));
SELECT setval(pg_get_serial_sequence('b_contact', 'id'),         (SELECT COALESCE(MAX(id),1) FROM b_contact));
SELECT setval(pg_get_serial_sequence('b_org', 'id'),             (SELECT COALESCE(MAX(id),1) FROM b_org));
SELECT setval(pg_get_serial_sequence('b_org_member', 'id'),      (SELECT COALESCE(MAX(id),1) FROM b_org_member));

-- ============================================================
-- 验证：
--   SELECT COUNT(*) FROM b_post;                                   -- 6
--   SELECT id, title, status FROM b_post WHERE board_code='trade';  -- 两条同名，状态 1 与 2
--   SELECT post_id, post_key FROM b_im_conversation;                -- post_key 应为 1
--   SELECT user_name, password FROM sys_user;                       -- 哈希以 $2a$10$ 开头
--   SELECT COUNT(*) FROM b_timetable;                               -- 5
--   SELECT school_name, level FROM b_timetable_policy;              -- 本校 0
--   SELECT COUNT(*) FROM b_ad_slot WHERE enabled = 1;               -- 0，默认关闭
--   SELECT post_id, COUNT(*) FROM b_post_join GROUP BY post_id;     -- 4 号帖 2 人
--   SELECT COUNT(*) FROM b_notification WHERE is_read = 0;          -- 1
-- ============================================================

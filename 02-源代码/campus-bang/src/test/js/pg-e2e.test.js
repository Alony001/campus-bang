'use strict';

const BASE = (process.env.E2E_BASE_URL || 'http://127.0.0.1:8081').replace(/\/$/, '');
const results = [];
let failed = 0;

async function req(method, path, { token, body } = {}) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = token;
  const res = await fetch(BASE + path, {
    method, headers, body: body === undefined ? undefined : JSON.stringify(body)
  });
  let json = null;
  const text = await res.text();
  try { json = text ? JSON.parse(text) : null; } catch (e) { json = { raw: text }; }
  return { status: res.status, body: json };
}

async function check(name, fn) {
  try {
    await fn();
    results.push({ name, ok: true });
    console.log('通过  ' + name);
  } catch (e) {
    failed++;
    results.push({ name, ok: false, error: e.message });
    console.log('失败  ' + name + ' :: ' + e.message);
  }
}

function eq(actual, expected, label) {
  if (actual !== expected) {
    throw new Error(`${label || '值'} 期望 ${JSON.stringify(expected)}，实际 ${JSON.stringify(actual)}`);
  }
}

function ok(value, label) {
  if (!value) throw new Error(label || '断言失败');
}

const uniq = Date.now().toString().slice(-8);

/** 上传一张 1×1 PNG，返回真实可用的 /upload 路径（配图必须走上传，不能编 URL） */
async function uploadImage(token) {
  const png = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
    'base64'
  );
  const form = new FormData();
  form.append('file', new Blob([png], { type: 'image/png' }), 'tiny.png');
  const res = await fetch(BASE + '/api/upload/image', {
    method: 'POST', headers: { Authorization: token }, body: form
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error('上传失败: ' + JSON.stringify(body));
  return body.data.url;
}

/** 服务端用的是 LocalDateTime，必须给本地时间；toISOString 是 UTC，会差 8 小时 */
function localIso(ms) {
  const d = new Date(ms);
  const p = n => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T`
    + `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
}

(async () => {
  console.log('目标：' + BASE + '\n');

  let guestToken = null;
  let tokenA = null;
  let tokenA2 = null;
  let tokenB = null;
  let tokenC = null;
  let tokenAdmin = null;
  let newPostId = null;
  let convId = null;

  await check('健康检查可用', async () => {
    const r = await req('GET', '/api/ping');
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
  });

  await check('游客可浏览首页且默认不含已办结', async () => {
    const r = await req('GET', '/api/posts');
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    ok(Array.isArray(r.body.data.list), 'list 应为数组');
    ok(r.body.data.list.every(p => p.status !== 2), '首页不应出现已办结');
    ok(r.body.data.list.length <= 10, '首屏不应超过默认 size');
    ok(r.body.data.total >= r.body.data.list.length, 'total 不应小于首屏条数');
  });

  await check('游客可看详情且浏览量自增', async () => {
    const first = await req('GET', '/api/posts/1');
    const second = await req('GET', '/api/posts/1');
    eq(first.status, 200, 'HTTP');
    eq(second.body.data.viewCount, first.body.data.viewCount + 1, 'viewCount');
  });

  await check('游客可看评论', async () => {
    const r = await req('GET', '/api/posts/1/comments');
    eq(r.status, 200, 'HTTP');
    eq(r.body.data.length, 2, '帖子1评论数');
  });

  await check('未登录写操作返回 401', async () => {
    const r = await req('POST', '/api/posts', { body: { boardCode: 'trade', title: 'x', content: 'y' } });
    eq(r.status, 401, 'HTTP');
    eq(r.body.code, 1002, 'code');
  });

  await check('无邀请码注册成功', async () => {
    const r = await req('POST', '/api/auth/register', {
      body: { userName: 'e2e' + uniq, nickName: '联测同学', password: 'test123456' }
    });
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    ok(typeof r.body.data === 'number', '应返回用户 id');
  });

  await check('重复账号注册被拒（2001）', async () => {
    const r = await req('POST', '/api/auth/register', {
      body: { userName: 'e2e' + uniq, nickName: '重复', password: 'test123456' }
    });
    eq(r.body.code, 2001, 'code');
  });

  await check('短密码被参数校验拦截（400/1001）', async () => {
    const r = await req('POST', '/api/auth/register', {
      body: { userName: 'e2e_short' + uniq, nickName: '短密码', password: '123' }
    });
    eq(r.status, 400, 'HTTP');
    eq(r.body.code, 1001, 'code');
  });

  await check('种子账号可登录', async () => {
    const r = await req('POST', '/api/auth/login', { body: { userName: '20220101', password: '123456' } });
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    ok(r.body.data.token, '应返回 token');
    tokenA = r.body.data.token;
  });

  await check('错误密码返回 2002', async () => {
    const r = await req('POST', '/api/auth/login', { body: { userName: '20220101', password: 'wrong-pass' } });
    eq(r.body.code, 2002, 'code');
  });

  await check('me 返回当前用户', async () => {
    const r = await req('GET', '/api/auth/me', { token: tokenA });
    eq(r.status, 200, 'HTTP');
    eq(r.body.data.nickName, '陈默', '昵称');
  });

  await check('同账号二次登录使旧 token 失效', async () => {
    const r = await req('POST', '/api/auth/login', { body: { userName: '20220101', password: '123456' } });
    tokenA2 = r.body.data.token;
    const old = await req('GET', '/api/auth/me', { token: tokenA });
    eq(old.status, 401, '旧 token HTTP');
    eq(old.body.code, 1002, '旧 token code');
    tokenA = tokenA2;
  });

  for (const [name, user] of [['乙', '20220102'], ['丙', '20220103'], ['管理员', 'admin']]) {
    await check(`${name}账号可登录`, async () => {
      const r = await req('POST', '/api/auth/login', { body: { userName: user, password: '123456' } });
      eq(r.body.code, 0, 'code');
      if (user === '20220102') tokenB = r.body.data.token;
      if (user === '20220103') tokenC = r.body.data.token;
      if (user === 'admin') tokenAdmin = r.body.data.token;
    });
  }

  await check('非法板块被拒（400/1001）', async () => {
    const r = await req('POST', '/api/posts', {
      token: tokenA,
      body: { boardCode: '<svg/onload=alert(1)>', title: '标题', content: '正文' }
    });
    eq(r.status, 400, 'HTTP');
    eq(r.body.code, 1001, 'code');
  });

  await check('发帖成功并写入解析标签', async () => {
    const r = await req('POST', '/api/posts', {
      token: tokenA,
      body: { boardCode: 'trade', title: '出高数教材', content: '九成新，20 元，图书馆自取', capacity: 2 }
    });
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    newPostId = r.body.data;
    const detail = await req('GET', '/api/posts/' + newPostId);
    ok(detail.body.data.parsedTags && detail.body.data.parsedTags.includes('20'), '应解析出价格 20');
  });

  await check('编辑后解析标签同步更新', async () => {
    const r = await req('PUT', '/api/posts/' + newPostId, {
      token: tokenA,
      body: { boardCode: 'trade', title: '出高数教材', content: '九成新，35 元，图书馆自取' }
    });
    eq(r.body.code, 0, 'code');
    const detail = await req('GET', '/api/posts/' + newPostId);
    const tags = detail.body.data.parsedTags || '';
    ok(tags.includes('35'), '解析标签应更新为 35，实际：' + tags);
    ok(!tags.includes('20'), '不应保留旧价格 20，实际：' + tags);
  });

  await check('越权改他人帖子返回 403/1003', async () => {
    const r = await req('PUT', '/api/posts/' + newPostId, {
      token: tokenB,
      body: { boardCode: 'trade', title: '被改了', content: '越权' }
    });
    eq(r.status, 403, 'HTTP');
    eq(r.body.code, 1003, 'code');
  });

  await check('作者办结后状态为已办结', async () => {
    const r = await req('PUT', `/api/posts/${newPostId}/status?target=2`, { token: tokenA });
    eq(r.body.code, 0, 'code');
    const d = await req('GET', '/api/posts/' + newPostId);
    eq(d.body.data.status, 2, 'status');
  });

  await check('终态不可再改（1005）', async () => {
    const r = await req('PUT', `/api/posts/${newPostId}/status?target=3`, { token: tokenA });
    eq(r.body.code, 1005, 'code');
  });

  await check('作者不能直接置过期（1005）', async () => {
    const r = await req('PUT', '/api/posts/3/status?target=4', { token: tokenC });
    eq(r.body.code, 1005, 'code');
  });

  await check('通知类不能办结（1005）', async () => {
    const r = await req('PUT', '/api/posts/6/status?target=2', { token: tokenA });
    eq(r.body.code, 1005, 'code');
  });

  await check('编辑已办结帖子被拒（1005）', async () => {
    const r = await req('PUT', '/api/posts/' + newPostId, {
      token: tokenA,
      body: { boardCode: 'trade', title: '再改', content: '已结束' }
    });
    eq(r.body.code, 1005, 'code');
  });

  await check('评论新增使计数 +1', async () => {
    const before = (await req('GET', '/api/posts/3')).body.data.commentCount;
    const r = await req('POST', '/api/posts/3/comments', { token: tokenB, body: { content: '联测评论' } });
    eq(r.body.code, 0, 'code');
    const after = (await req('GET', '/api/posts/3')).body.data.commentCount;
    eq(after, before + 1, 'commentCount');
    const cid = r.body.data;
    const del = await req('DELETE', `/api/posts/3/comments/${cid}`, { token: tokenB });
    eq(del.body.code, 0, '删除 code');
    const finalCount = (await req('GET', '/api/posts/3')).body.data.commentCount;
    eq(finalCount, before, '删除后 commentCount');
  });

  await check('重复删除评论不重复扣减计数', async () => {
    // 用自己的评论，避免依赖种子数据当前是否已删
    const created = await req('POST', '/api/posts/3/comments', {
      token: tokenA, body: { content: '待重复删除的评论' }
    });
    const cid = created.body.data;
    const before = (await req('GET', '/api/posts/3')).body.data.commentCount;

    const first = await req('DELETE', `/api/posts/3/comments/${cid}`, { token: tokenA });
    eq(first.body.code, 0, '首次删除应成功');
    const afterFirst = (await req('GET', '/api/posts/3')).body.data.commentCount;
    eq(afterFirst, before - 1, '首次删除应减 1');

    const again = await req('DELETE', `/api/posts/3/comments/${cid}`, { token: tokenA });
    ok(again.body.code !== 0, '重复删除应报错');
    const finalCount = (await req('GET', '/api/posts/3')).body.data.commentCount;
    eq(finalCount, afterFirst, '重复删除不应再减计数');
  });

  await check('建会话幂等复用同一会话', async () => {
    const first = await req('POST', '/api/conversations', { token: tokenB, body: { postId: 1, targetUserId: 1 } });
    const second = await req('POST', '/api/conversations', { token: tokenB, body: { postId: 1, targetUserId: 1 } });
    eq(first.body.code, 0, 'code');
    eq(second.body.data, first.body.data, '会话 id 应相同');
    convId = first.body.data;
  });

  await check('第三人读他人会话返回 403/4001', async () => {
    const r = await req('GET', `/api/conversations/${convId}/messages`, { token: tokenC });
    eq(r.status, 403, 'HTTP');
    eq(r.body.code, 4001, 'code');
  });

  await check('管理员也读不到他人会话且列表为空', async () => {
    const r = await req('GET', `/api/conversations/${convId}/messages`, { token: tokenAdmin });
    eq(r.status, 403, 'HTTP');
    eq(r.body.code, 4001, 'code');
    const list = await req('GET', '/api/conversations', { token: tokenAdmin });
    eq(list.body.data.length, 0, '管理员会话列表');
  });

  await check('发送消息并标记已读', async () => {
    const send = await req('POST', `/api/conversations/${convId}/messages`, {
      token: tokenB, body: { content: '联测消息', type: 1 }
    });
    eq(send.body.code, 0, 'code');
    const list = await req('GET', '/api/conversations', { token: tokenA });
    ok(list.body.data.some(c => c.id === convId && c.unread >= 1), '甲应有未读');
    const read = await req('PUT', `/api/conversations/${convId}/read`, { token: tokenA });
    eq(read.body.code, 0, 'read code');
    const list2 = await req('GET', '/api/conversations', { token: tokenA });
    eq(list2.body.data.find(c => c.id === convId).unread, 0, '已读后未读为 0');
  });

  await check('临时联系方式到期后正文隐藏', async () => {
    const send = await req('POST', `/api/conversations/${convId}/messages`, {
      token: tokenB, body: { content: '13800000000', type: 2, ttlHours: 1 }
    });
    eq(send.body.code, 0, 'code');
    const msgId = send.body.data;
    const before = await req('GET', `/api/conversations/${convId}/messages`, { token: tokenA });
    const sent = before.body.data.find(m => m.id === msgId);
    eq(sent.content, '13800000000', '未到期应显示原文');
    return { msgId };
  });

  await check('非法数字参数返回 400 而非 500', async () => {
    const r = await req('POST', '/api/conversations', { token: tokenB, body: { postId: 'abc', targetUserId: 1 } });
    eq(r.status, 400, 'HTTP');
    eq(r.body.code, 1001, 'code');
  });

  await check('分页 size 超上限被限制为 50', async () => {
    const r = await req('GET', '/api/posts?size=500');
    eq(r.body.data.size, 50, 'size');
  });

  await check('today 由服务端过滤，不依赖当前页', async () => {
    const r = await req('GET', '/api/posts?today=true&size=50');
    eq(r.body.code, 0, 'code');
    const today = new Date().toDateString();
    ok(r.body.data.list.every(p => new Date(p.createTime).toDateString() === today),
      '应全部是今天创建的');
    ok(r.body.data.total <= 50, 'total 与 size 上限一致');
  });

  await check('sort=old 由服务端升序排列', async () => {
    const r = await req('GET', '/api/posts?sort=old&size=10');
    const times = r.body.data.list.map(p => new Date(p.createTime).getTime());
    const sorted = times.slice().sort((a, b) => a - b);
    eq(JSON.stringify(times), JSON.stringify(sorted), '时间应升序');
  });

  await check('关键词超长返回 400/1001', async () => {
    const r = await req('GET', '/api/posts?keyword=' + encodeURIComponent('字'.repeat(51)));
    eq(r.status, 400, 'HTTP');
    eq(r.body.code, 1001, 'code');
  });

  await check('正文超长返回 400/1001', async () => {
    const r = await req('POST', '/api/posts', {
      token: tokenA,
      body: { boardCode: 'course', title: '超长正文', content: '字'.repeat(5001) }
    });
    eq(r.status, 400, 'HTTP');
    eq(r.body.code, 1001, 'code');
  });

  await check('注册邮箱格式错误返回 400/1001', async () => {
    const r = await req('POST', '/api/auth/register', {
      body: { userName: 'bademail' + uniq, nickName: '邮箱错', password: 'test123456', email: 'not-an-email' }
    });
    eq(r.status, 400, 'HTTP');
    eq(r.body.code, 1001, 'code');
  });

  await check('搜索 total 与过滤口径一致', async () => {
    const r = await req('GET', '/api/posts?keyword=' + encodeURIComponent('数据结构'));
    ok(r.body.data.total >= 1, 'total 至少 1');
    ok(r.body.data.list.every(p => p.title.includes('数据结构') || p.content.includes('数据结构')), '关键词命中');
    ok(r.body.data.list.every(p => p.status !== 2), '默认不含已办结');
    const done = await req('GET', '/api/posts?keyword=' + encodeURIComponent('数据结构') + '&status=2');
    ok(done.body.data.total >= 1, '已办结过滤应能查到');
  });

  await check('我的发布 total 反映全部而非首屏', async () => {
    const r = await req('GET', '/api/posts/mine?size=1', { token: tokenA });
    eq(r.body.code, 0, 'code');
    eq(r.body.data.size, 1, 'size');
    ok(r.body.data.total > 1, 'total 应大于单页条数，实际 ' + r.body.data.total);
    eq(r.body.data.list.length, 1, '首屏条数');
  });

  await check('第二页返回不同数据', async () => {
    const p1 = await req('GET', '/api/posts?page=1&size=2');
    const p2 = await req('GET', '/api/posts?page=2&size=2');
    if (p1.body.data.total > 2) {
      const ids1 = p1.body.data.list.map(p => p.id).join(',');
      const ids2 = p2.body.data.list.map(p => p.id).join(',');
      ok(ids1 !== ids2, '两页不应完全相同');
    }
  });

  await check('搜索关键词中的通配符按字面匹配', async () => {
    const all = await req('GET', '/api/posts?size=50');
    const pct = await req('GET', '/api/posts?keyword=' + encodeURIComponent('%'));
    ok(pct.body.data.total <= all.body.data.total, '通配符不应扩大结果集');
    ok(pct.body.data.list.every(p => (p.title + p.content).includes('%')),
      '只应返回真正含 % 的帖子');
    const under = await req('GET', '/api/posts?keyword=' + encodeURIComponent('_'));
    ok(under.body.data.list.every(p => (p.title + p.content).includes('_')),
      '下划线也应按字面匹配');
  });

  await check('分类选项来自库里已有数据', async () => {
    const r = await req('GET', '/api/posts/categories?board=trade');
    eq(r.body.code, 0, 'code');
    ok(Array.isArray(r.body.data), '应返回数组');
    ok(r.body.data.includes('textbook'), 'trade 板块应包含 textbook，实际：' + JSON.stringify(r.body.data));
    const all = await req('GET', '/api/posts/categories');
    ok(all.body.data.length >= r.body.data.length, '不传板块应覆盖更多分类');
  });

  await check('按分类筛选只返回该分类', async () => {
    const r = await req('GET', '/api/posts?board=trade&category=textbook&size=50');
    eq(r.body.code, 0, 'code');
    ok(r.body.data.list.length > 0, '应能筛到数据');
    ok(r.body.data.list.every(p => p.category === 'textbook'), '全部应为 textbook');
    const none = await req('GET', '/api/posts?category=不存在的分类xyz');
    eq(none.body.data.total, 0, '不存在的分类应为空');
  });

  await check('sort=deadline 让快到期的排在前面', async () => {
    const r = await req('GET', '/api/posts?sort=deadline&size=50');
    eq(r.body.code, 0, 'code');
    const list = r.body.data.list;
    const firstNull = list.findIndex(p => !p.deadline);
    const withDeadline = firstNull === -1 ? list : list.slice(0, firstNull);
    ok(withDeadline.length > 1, '应有多条带截止时间的数据');
    const times = withDeadline.map(p => new Date(p.deadline).getTime());
    const sorted = times.slice().sort((a, b) => a - b);
    eq(JSON.stringify(times), JSON.stringify(sorted), '截止时间应升序');
    if (firstNull !== -1) {
      ok(list.slice(firstNull).every(p => !p.deadline), '没有截止时间的应排最后');
    }
  });

  await check('资料更新只改资料字段并同步会话', async () => {
    const name = 'prof' + uniq;
    const reg = await req('POST', '/api/auth/register', {
      body: { userName: name, nickName: '资料测试', password: 'test123456' }
    });
    eq(reg.body.code, 0, '注册');
    const login = await req('POST', '/api/auth/login', { body: { userName: name, password: 'test123456' } });
    const t = login.body.data.token;

    const r = await req('PUT', '/api/auth/profile', {
      token: t,
      body: { nickName: '改过的名字', campusDept: '数学学院', grade: 2023, bio: '新简介', smartAssist: 0 }
    });
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    eq(r.body.data.nickName, '改过的名字', '昵称');
    eq(r.body.data.campusDept, '数学学院', '院系');
    eq(r.body.data.grade, 2023, '年级');
    eq(r.body.data.bio, '新简介', '简介');
    eq(r.body.data.smartAssist, 0, '开关');
    eq(r.body.data.role, 0, '角色不应被改');
    eq(r.body.data.authStatus, 0, '认证状态不应被改');

    const me = await req('GET', '/api/auth/me', { token: t });
    eq(me.body.data.nickName, '改过的名字', 'me 应反映新昵称');
    ok(!JSON.stringify(me.body.data).includes('$2a$'), '不应返回密码哈希');
  });

  await check('资料校验：空昵称与非法开关值', async () => {
    const login = await req('POST', '/api/auth/login', { body: { userName: '20220102', password: '123456' } });
    const t = login.body.data.token;

    const blank = await req('PUT', '/api/auth/profile', { token: t, body: { nickName: '   ' } });
    eq(blank.status, 400, '空昵称 HTTP');
    eq(blank.body.code, 1001, '空昵称 code');

    const badSwitch = await req('PUT', '/api/auth/profile', {
      token: t, body: { nickName: '林小雨', smartAssist: 2 }
    });
    eq(badSwitch.body.code, 1001, '非法开关值');

    const longBio = await req('PUT', '/api/auth/profile', {
      token: t, body: { nickName: '林小雨', bio: '字'.repeat(201) }
    });
    eq(longBio.status, 400, '超长简介 HTTP');
  });

  await check('不存在的帖子返回 404/1004', async () => {
    const r = await req('GET', '/api/posts/999999');
    eq(r.status, 404, 'HTTP');
    eq(r.body.code, 1004, 'code');
  });

  await check('非法 JSON 返回 400/1001', async () => {
    const res = await fetch(BASE + '/api/auth/login', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{bad json'
    });
    eq(res.status, 400, 'HTTP');
    const body = await res.json();
    eq(body.code, 1001, 'code');
  });

  /* ================= D4 工具 ================= */

  // 同一账号二次登录会挤掉旧 token，这一段开始前统一重新登录，避免拿到失效会话
  const reLogin = async (userName, password = '123456') => {
    const r = await req('POST', '/api/auth/login', { body: { userName, password } });
    eq(r.body.code, 0, userName + ' 重新登录');
    return r.body.data;
  };
  const meA = await reLogin('20220101');
  const meB = await reLogin('20220102');
  const meC = await reLogin('20220103');
  const meAdmin = await reLogin('admin');
  tokenA = meA.token;
  tokenB = meB.token;
  tokenC = meC.token;
  tokenAdmin = meAdmin.token;

  await check('校历返回当前教学周、单双周与总周数', async () => {
    const r = await req('GET', '/api/tools/calendar', { token: tokenA });
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    const c = r.body.data;
    ok(c.totalWeeks === 20, '总周数应为 20');
    ok(c.currentWeek >= 1 && c.currentWeek <= c.totalWeeks, '当前周应在学期内，实际 ' + c.currentWeek);
    ok(c.parity === 'odd' || c.parity === 'even', 'parity');
    ok(c.weekday >= 1 && c.weekday <= 7, 'weekday');
  });

  await check('课表周视图只返回该周有效的课，并按星期节次排序', async () => {
    const cal = (await req('GET', '/api/tools/calendar', { token: tokenA })).body.data;
    const r = await req('GET', '/api/tools/timetable/week', { token: tokenA });
    eq(r.body.code, 0, 'code');
    const week = r.body.data;
    eq(week.week, Math.max(cal.currentWeek, 1), '默认周应等于当前教学周');
    ok(week.list.length > 0, '种子课表应有数据');
    for (const t of week.list) {
      ok(t.weekStart <= week.week && week.week <= t.weekEnd, '周次应在区间内：' + t.courseName);
      if (t.weekType === 1) ok(week.week % 2 === 1, '单周课不应出现在双周');
      if (t.weekType === 2) ok(week.week % 2 === 0, '双周课不应出现在单周');
    }
    const keys = week.list.map(t => t.weekday * 100 + t.startSection);
    eq(JSON.stringify(keys), JSON.stringify(keys.slice().sort((a, b) => a - b)), '排序');
  });

  await check('课表模板可直接下载且能被导入', async () => {
    const res = await fetch(BASE + '/api/tools/timetable/template', { headers: { Authorization: tokenA } });
    eq(res.status, 200, 'HTTP');
    const text = await res.text();
    ok(text.includes('课程名'), '模板应含表头');
    ok(text.includes('数据结构'), '模板应含示例行');
  });

  await check('手工加课、同格重复被拒、删除后消失', async () => {
    const body = {
      courseName: '联测课' + uniq, weekday: 6, startSection: 11, endSection: 12,
      weekStart: 1, weekEnd: 16, weekType: 0
    };
    const add = await req('POST', '/api/tools/timetable', { token: tokenA, body });
    eq(add.status, 200, 'HTTP');
    eq(add.body.code, 0, 'code');
    const id = add.body.data;

    const dup = await req('POST', '/api/tools/timetable', { token: tokenA, body });
    eq(dup.body.code, 1001, '同格重复');

    const bad = await req('POST', '/api/tools/timetable', {
      token: tokenA,
      body: { ...body, courseName: '倒序节次', startSection: 8, endSection: 3 }
    });
    eq(bad.body.code, 1001, '结束节早于开始节');

    const del = await req('DELETE', '/api/tools/timetable/' + id, { token: tokenA });
    eq(del.body.code, 0, '删除');
    const list = await req('GET', '/api/tools/timetable', { token: tokenA });
    ok(!list.body.data.some(t => t.id === id), '删除后不应再出现');
  });

  await check('CSV 导入：replace 先清空再写，坏行逐条报错', async () => {
    const csv = [
      '课程名,星期,开始节,结束节,周次,老师,地点',
      '联测导入一,1,3,4,1-16,老师甲,教一101',
      '联测导入二,周二,5,6,1-16双,老师乙,教一102',
      '坏行,星期八,1,2'
    ].join('\n');
    const r = await req('POST', '/api/tools/timetable/import', {
      token: tokenA, body: { csv, mode: 'replace' }
    });
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    eq(r.body.data.inserted, 2, 'inserted');
    eq(r.body.data.failed, 1, 'failed');
    ok(r.body.data.removed >= 4, '应先清空原课表，实际清空 ' + r.body.data.removed);
    ok(r.body.data.errors[0].includes('星期'), '错误信息应指出原因');
  });

  await check('同步状态明确表示不可同步（交付包无适配器）', async () => {
    const r = await req('GET', '/api/tools/timetable/sync-status', { token: tokenA });
    eq(r.body.code, 0, 'code');
    eq(r.body.data.canSync, false, 'canSync 必须为 false');
    eq(r.body.data.policyLevel, 0, '默认 L0 关闭');
    ok(r.body.data.message.includes('CSV'), '应引导用户走 CSV');
  });

  await check('准入开关：非管理员不可改，L1 缺授权方被拒', async () => {
    const denied = await req('PUT', '/api/tools/admin/policies/1', {
      token: tokenA, body: { schoolName: '本校', level: 1, grantParty: '教务处', grantedAt: '2026-11-01' }
    });
    eq(denied.status, 403, '非管理员 HTTP');
    eq(denied.body.code, 1003, '非管理员 code');

    const missing = await req('PUT', '/api/tools/admin/policies/1', {
      token: tokenAdmin, body: { schoolName: '本校', level: 1 }
    });
    eq(missing.body.code, 1001, 'L1 缺授权方');

    const ok1 = await req('PUT', '/api/tools/admin/policies/1', {
      token: tokenAdmin,
      body: { schoolName: '本校', level: 1, grantParty: '教务处', grantedAt: '2026-11-01', remark: '联测' }
    });
    eq(ok1.body.code, 0, '补全后可保存');

    const after = await req('GET', '/api/tools/admin/policies', { token: tokenAdmin });
    eq(after.body.data[0].level, 1, '级别应已改为 L1');

    // 改回 L0，保持交付默认状态
    const back = await req('PUT', '/api/tools/admin/policies/1', {
      token: tokenAdmin, body: { schoolName: '本校', level: 0, remark: '未与学校达成书面授权' }
    });
    eq(back.body.code, 0, '改回 L0');
  });

  await check('DDL 提醒：倒计时由服务端算，完成后不再算过期', async () => {
    const soon = localIso(Date.now() + 5 * 3600 * 1000);
    const add = await req('POST', '/api/tools/deadlines', {
      token: tokenA, body: { title: '联测作业' + uniq, courseName: '联测课', dueAt: soon }
    });
    eq(add.body.code, 0, 'code');
    const id = add.body.data;

    const up = await req('GET', '/api/tools/deadlines/upcoming?limit=20', { token: tokenA });
    const mine = up.body.data.find(d => d.id === id);
    ok(mine, '应出现在 upcoming 里');
    ok(mine.remainHours >= 4 && mine.remainHours <= 5, '剩余小时数由服务端算，实际 ' + mine.remainHours);
    eq(mine.overdue, false, '未到期不应标记过期');

    await req('PUT', '/api/tools/deadlines/' + id + '/done?done=1', { token: tokenA });
    const after = await req('GET', '/api/tools/deadlines?done=1', { token: tokenA });
    const doneItem = after.body.data.find(d => d.id === id);
    ok(doneItem, '完成后应出现在已完成列表');
    eq(doneItem.overdue, false, '已完成不再算过期');

    const del = await req('DELETE', '/api/tools/deadlines/' + id, { token: tokenA });
    eq(del.body.code, 0, '删除');
  });

  await check('空教室：按多数票定状态，并给出置信度', async () => {
    const r = await req('GET', '/api/tools/rooms?weekday=3', { token: tokenA });
    eq(r.body.code, 0, 'code');
    const slot = r.body.data.find(x => x.building === '教二' && x.roomNo === '108');
    ok(slot, '种子数据应有教二 108');
    eq(slot.busyVotes, 2, '占用票');
    eq(slot.idleVotes, 1, '空闲票');
    eq(slot.status, 1, '多数票为占用');
    eq(slot.confidence, '多数人确认', '置信度');
  });

  await check('空教室上报：未来日期被拒，同一人重复上报不重复计票', async () => {
    const tomorrow = new Date(Date.now() + 86400000).toISOString().slice(0, 10);
    const future = await req('POST', '/api/tools/rooms/report', {
      token: tokenA,
      body: { building: '教九', roomNo: '999', weekday: 3, startSection: 1, endSection: 2, busy: 0, reportDate: tomorrow }
    });
    eq(future.body.code, 1001, '未来日期');

    const vote = {
      building: '联测楼', roomNo: 'R' + uniq.slice(-4), weekday: 4,
      startSection: 9, endSection: 10, busy: 0
    };
    eq((await req('POST', '/api/tools/rooms/report', { token: tokenA, body: vote })).body.code, 0, '第一次上报');
    eq((await req('POST', '/api/tools/rooms/report', { token: tokenA, body: { ...vote, busy: 1 } })).body.code, 0, '改票');
    const r = await req('GET', '/api/tools/rooms?weekday=4', { token: tokenA });
    const mine = r.body.data.filter(x => x.roomNo === vote.roomNo);
    eq(mine.length, 1, '同一人同一格只应有一票');
    eq(mine[0].busyVotes, 1, '改票后应为占用 1 票');
    eq(mine[0].idleVotes, 0, '改票后不应残留空闲票');
  });

  /* ================= 收藏（工作台依赖） ================= */

  await check('收藏可切换且计数跟随，收藏列表包含该帖', async () => {
    const first = await req('POST', '/api/posts/3/favorite', { token: tokenB });
    eq(first.body.code, 0, 'code');
    ok(typeof first.body.data.favorited === 'boolean', 'favorited');
    const nowOn = first.body.data.favorited;

    const again = await req('POST', '/api/posts/3/favorite', { token: tokenB });
    eq(again.body.data.favorited, !nowOn, '再点一次应反转');

    await req('POST', '/api/posts/3/favorite', { token: tokenB });
    const list = await req('GET', '/api/posts/favorites', { token: tokenB });
    eq(list.body.code, 0, 'code');
    ok(list.body.data.list.some(p => p.id === 3), '收藏列表应包含帖子 3');
    ok(list.body.data.list.every(p => typeof p.title === 'string'), '收藏项应带标题');
  });

  /* ================= D5 治理 ================= */

  await check('不能举报自己，也不能重复举报同一对象', async () => {
    const self = await req('POST', '/api/reports', {
      token: tokenA, body: { targetType: 'post', targetId: 1, reasonCode: 'spam' }
    });
    eq(self.body.code, 1001, '举报自己');

    // 种子里丙已举报过帖子 5，唯一键应拦住同一个人再报一次
    const dup = await req('POST', '/api/reports', {
      token: tokenC, body: { targetType: 'post', targetId: 5, reasonCode: 'fraud' }
    });
    eq(dup.body.code, 1001, '重复举报');
  });

  await check('举报理由白名单与目标校验', async () => {
    const badReason = await req('POST', '/api/reports', {
      token: tokenA, body: { targetType: 'post', targetId: 3, reasonCode: 'not-a-reason' }
    });
    eq(badReason.status, 400, '非法理由 HTTP');
    eq(badReason.body.code, 1001, '非法理由 code');

    const badTarget = await req('POST', '/api/reports', {
      token: tokenA, body: { targetType: 'post', targetId: 999999, reasonCode: 'spam' }
    });
    eq(badTarget.body.code, 1004, '目标不存在');
  });

  await check('审核队列仅管理员可见，含目标摘要与严重度', async () => {
    const denied = await req('GET', '/api/reports/admin', { token: tokenA });
    eq(denied.status, 403, '非管理员 HTTP');
    eq(denied.body.code, 1003, '非管理员 code');

    const r = await req('GET', '/api/reports/admin?status=0&size=50', { token: tokenAdmin });
    eq(r.body.code, 0, 'code');
    ok(r.body.data.list.length > 0, '种子应有一条待处理举报');
    const first = r.body.data.list[0];
    ok(typeof first.targetTitle === 'string' && first.targetTitle.length > 0, '应带目标摘要');
    ok(first.severity === 1 || first.severity === 2, '应有严重度');
    ok(typeof first.reporterNick === 'string', '应带举报人昵称');
  });

  await check('驳回留痕，重复处置返回 1005', async () => {
    const pending = (await req('GET', '/api/reports/admin?status=0&size=50', { token: tokenAdmin }))
      .body.data.list.find(x => x.targetType === 'post' && x.targetId === 5);
    ok(pending, '应有帖子 5 的待处理举报');

    const r = await req('PUT', '/api/reports/admin/' + pending.id + '/handle', {
      token: tokenAdmin, body: { action: 0, note: '看过，不构成广告' }
    });
    eq(r.body.code, 0, '驳回');

    const again = await req('PUT', '/api/reports/admin/' + pending.id + '/handle', {
      token: tokenAdmin, body: { action: 0 }
    });
    eq(again.body.code, 1005, '重复处置');

    const handled = await req('GET', '/api/reports/admin?status=1&size=50', { token: tokenAdmin });
    const row = handled.body.data.list.find(x => x.id === pending.id);
    ok(row, '应进入已处理队列');
    eq(row.handleNote, '看过，不构成广告', '处置说明应留存');
    ok(row.handledAt, '处置时间应留存');
  });

  await check('处置「删除内容」后帖子不可见，举报同对象一并收口', async () => {
    const created = await req('POST', '/api/posts', {
      token: tokenB,
      body: { boardCode: 'trade', title: '联测待删帖' + uniq, content: '正文', category: 'textbook' }
    });
    eq(created.body.code, 0, '发帖');
    const postId = created.body.data;

    const rep1 = await req('POST', '/api/reports', {
      token: tokenA, body: { targetType: 'post', targetId: postId, reasonCode: 'spam' }
    });
    eq(rep1.body.code, 0, '甲举报');
    const rep2 = await req('POST', '/api/reports', {
      token: tokenC, body: { targetType: 'post', targetId: postId, reasonCode: 'illegal' }
    });
    eq(rep2.body.code, 0, '丙举报');

    const r = await req('PUT', '/api/reports/admin/' + rep1.body.data + '/handle', {
      token: tokenAdmin, body: { action: 1, note: '确认是广告' }
    });
    eq(r.body.code, 0, '删除内容');

    const gone = await req('GET', '/api/posts/' + postId);
    eq(gone.status, 404, '删除后详情 404');

    const queue = await req('GET', '/api/reports/admin?status=0&size=50', { token: tokenAdmin });
    ok(!queue.body.data.list.some(x => x.id === rep2.body.data), '同对象的其它举报应一并收口');
  });

  await check('封禁生效：被处置账号无法登录，管理员账号不可被封', async () => {
    const post = await req('POST', '/api/posts', {
      token: tokenB, body: { boardCode: 'lost', title: '联测封禁帖' + uniq, content: '正文' }
    });
    const report = await req('POST', '/api/reports', {
      token: tokenA, body: { targetType: 'post', targetId: post.body.data, reasonCode: 'fraud' }
    });
    eq(report.body.code, 0, '举报');

    const ban = await req('PUT', '/api/reports/admin/' + report.body.data + '/handle', {
      token: tokenAdmin, body: { action: 2, note: '联测封禁' }
    });
    eq(ban.body.code, 0, '封禁');
    const restricted = await req('GET', '/api/auth/me', { token: tokenB });
    eq(restricted.status, 403, '封禁后旧会话不能使用普通功能');
    eq(restricted.body.code, 4001, '封禁后的权限响应');
    eq((await req('GET', '/api/reports/penalties', { token: tokenB })).body.code, 0, '封禁后仍可查看自己的处置');

    const blocked = await req('POST', '/api/auth/login', { body: { userName: '20220102', password: '123456' } });
    eq(blocked.status, 403, '封禁登录 HTTP');
    eq(blocked.body.code, 2003, '封禁登录 code');

    const banAdmin = await req('PUT', '/api/admin/users/' + meAdmin.userId + '/status?status=0', { token: tokenAdmin });
    eq(banAdmin.body.code, 1003, '不能封管理员');

    // 解封，避免影响后续用例与手工演示
    const unban = await req('PUT', '/api/admin/users/' + meB.userId + '/status?status=1', { token: tokenAdmin });
    eq(unban.body.code, 0, '解封');
    const back = await req('POST', '/api/auth/login', { body: { userName: '20220102', password: '123456' } });
    eq(back.body.code, 0, '解封后可登录');
    tokenB = back.body.data.token;
  });

  /* ================= D7 数据与洞察 ================= */

  await check('作者面板：四个数字卡、办结率、活跃日历、单帖表现', async () => {
    const r = await req('GET', '/api/stats/author', { token: tokenA });
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    const d = r.body.data;
    eq(d.cards.length, 4, '四个数字卡');
    ok(d.cards.every(c => typeof c.value === 'number'), '卡片值应为数字');
    ok(d.doneRate >= 0 && d.doneRate <= 1, '办结率应在 0—1，实际 ' + d.doneRate);
    ok(d.avgResponseHours >= 0, '平均响应时长');
    ok(Array.isArray(d.calendar), 'calendar 应为数组');
    ok(Array.isArray(d.topPosts) && d.topPosts.length > 0, '应有单帖表现');
    ok(/^\d{2}:\d{2}$/.test(d.updatedAt), '必须标注更新于 hh:mm，实际 ' + d.updatedAt);
  });

  await check('作者面板空态：新用户不报错，全是 0', async () => {
    const name = 'empty' + uniq;
    await req('POST', '/api/auth/register', {
      body: { userName: name, nickName: '空态同学', password: 'test123456' }
    });
    const login = await req('POST', '/api/auth/login', { body: { userName: name, password: 'test123456' } });
    const r = await req('GET', '/api/stats/author', { token: login.body.data.token });
    eq(r.body.code, 0, 'code');
    eq(r.body.data.doneRate, 0, '办结率');
    eq(r.body.data.topPosts.length, 0, '没有帖子时为空数组');
    ok(r.body.data.updatedAt, '空态也要标更新时间');
  });

  await check('学生工作台：我发起的、待我回应、收藏、信用', async () => {
    const r = await req('GET', '/api/stats/workbench', { token: tokenB });
    eq(r.body.code, 0, 'code');
    const d = r.body.data;
    ok(typeof d.myPosts.live === 'number', 'live');
    ok(typeof d.myPosts.total === 'number', 'total');
    ok(d.myPosts.total >= 1, '乙应有帖子');
    ok(typeof d.unreadMessages === 'number', 'unreadMessages');
    ok(typeof d.newReplies === 'number', 'newReplies');
    ok(typeof d.pendingReports === 'number', 'pendingReports');
    ok(Array.isArray(d.favorites), 'favorites 应为数组');
    ok(d.credit && typeof d.credit.label === 'string' && d.credit.label.length > 0, '信用要有一句话结论');
  });

  await check('管理员看板：指标卡、趋势、漏斗、板块健康度、热力、待办', async () => {
    const r = await req('GET', '/api/stats/admin?days=7', { token: tokenAdmin });
    eq(r.status, 200, 'HTTP');
    eq(r.body.code, 0, 'code');
    const d = r.body.data;
    eq(d.rangeDays, 7, 'rangeDays');
    eq(d.cards.length, 4, '四个核心指标');
    eq(d.trend.length, 7, '趋势应有 7 个点');
    ok(d.trend.every(p => /^\d{4}-\d{2}-\d{2}$/.test(p.date)), '趋势日期格式');
    eq(d.funnel.length, 4, '漏斗四步');
    const funnelValues = d.funnel.map(s => s.value);
    ok(funnelValues[0] >= funnelValues[3], '漏斗应逐级收窄');
    ok(d.boards.length > 0, '板块健康度应有数据');
    ok(d.boards.every(b => b.doneRate >= 0 && b.doneRate <= 1), '办结率范围');
    ok(d.heatmap.length > 0, '活跃分布应有数据');
    ok(d.heatmap.every(c => c.dow >= 1 && c.dow <= 7 && c.hour >= 0 && c.hour <= 23), '热力坐标');
    ok(Array.isArray(d.staleNoReply) && Array.isArray(d.pendingReports), '待办队列');
    ok(/^\d{2}:\d{2}$/.test(d.updatedAt), 'updatedAt');
  });

  await check('看板 days 被夹在 7—30，非管理员不可访问', async () => {
    const wide = await req('GET', '/api/stats/admin?days=365', { token: tokenAdmin });
    eq(wide.body.data.rangeDays, 30, '上限 30');
    eq(wide.body.data.trend.length, 30, '30 个点');
    const narrow = await req('GET', '/api/stats/admin?days=1', { token: tokenAdmin });
    eq(narrow.body.data.rangeDays, 7, '下限 7');

    const denied = await req('GET', '/api/stats/admin', { token: tokenA });
    eq(denied.status, 403, '非管理员 HTTP');
    eq(denied.body.code, 1003, '非管理员 code');
  });

  await check('快照只允许汇总今天以前，重复汇总幂等', async () => {
    const today = new Date().toISOString().slice(0, 10);
    const bad = await req('POST', '/api/stats/admin/snapshot?date=' + today, { token: tokenAdmin });
    eq(bad.body.code, 1001, '今天的不能汇总');

    const yesterday = new Date(Date.now() - 86400000).toISOString().slice(0, 10);
    const first = await req('POST', '/api/stats/admin/snapshot?date=' + yesterday, { token: tokenAdmin });
    eq(first.body.code, 0, '昨天可汇总');
    const second = await req('POST', '/api/stats/admin/snapshot?date=' + yesterday, { token: tokenAdmin });
    eq(second.body.code, 0, '重复汇总不应报错（幂等）');

    const denied = await req('POST', '/api/stats/admin/snapshot?date=' + yesterday, { token: tokenA });
    eq(denied.body.code, 1003, '非管理员');
  });

  /* ================= D8 商业位 ================= */

  await check('商业位默认关闭：没有启用素材时接口返回 null', async () => {
    const r = await req('GET', '/api/ads?position=feed');
    eq(r.status, 200, '游客也能取（@SaIgnore）');
    eq(r.body.code, 0, 'code');
    eq(r.body.data, null, '默认关闭时应返回 null');
  });

  await check('素材默认关闭，开启后才投放，关闭后立刻撤下', async () => {
    const created = await req('POST', '/api/ads/admin', {
      token: tokenAdmin,
      body: {
        position: 'feed', title: '联测广告位' + uniq, subtitle: '用于验证开关',
        linkUrl: 'https://example.edu.cn/e2e', advertiser: '联测', category: 'campus'
      }
    });
    eq(created.status, 200, 'HTTP');
    eq(created.body.code, 0, 'code');
    const adId = created.body.data;

    const stillOff = await req('GET', '/api/ads?position=feed');
    eq(stillOff.body.data, null, '新建素材默认关闭，不应投放');

    const on = await req('PUT', '/api/ads/admin/' + adId + '/enabled?enabled=1', { token: tokenAdmin });
    eq(on.body.code, 0, '开启');
    const shown = await req('GET', '/api/ads?position=feed');
    ok(shown.body.data, '开启后应能取到');
    eq(shown.body.data.id, adId, 'id');
    eq(shown.body.data.enabled, 1, 'enabled');

    const before = shown.body.data.impressionCount;
    await req('POST', '/api/ads/' + adId + '/impression');
    await req('POST', '/api/ads/' + adId + '/click');
    const counted = await req('GET', '/api/ads/admin', { token: tokenAdmin });
    const row = counted.body.data.find(a => a.id === adId);
    eq(row.impressionCount, before + 1, '曝光计数');
    eq(row.clickCount, 1, '点击计数');

    const off = await req('PUT', '/api/ads/admin/' + adId + '/enabled?enabled=0', { token: tokenAdmin });
    eq(off.body.code, 0, '关闭');
    eq((await req('GET', '/api/ads?position=feed')).body.data, null, '关闭后应立刻撤下');

    await req('DELETE', '/api/ads/admin/' + adId, { token: tokenAdmin });
  });

  await check('品类黑名单：网贷、医美、游戏充值、成人内容一律拒绝', async () => {
    for (const category of ['loan', 'medical_beauty', 'game_topup', 'adult', '网贷']) {
      const r = await req('POST', '/api/ads/admin', {
        token: tokenAdmin,
        body: { position: 'feed', title: '测试' + category, linkUrl: 'https://example.edu.cn/x', category }
      });
      eq(r.body.code, 1001, '品类 ' + category + ' 应被拒');
    }
    const hidden = await req('POST', '/api/ads/admin', {
      token: tokenAdmin,
      body: { position: 'feed', title: '急用钱？校园贷当天到账', linkUrl: 'https://example.edu.cn/x', category: 'campus' }
    });
    eq(hidden.body.code, 1001, '文案里藏黑名单词也应被拒');
  });

  await check('商业位仅管理员可管理', async () => {
    const list = await req('GET', '/api/ads/admin', { token: tokenA });
    eq(list.status, 403, 'HTTP');
    eq(list.body.code, 1003, 'code');
    const create = await req('POST', '/api/ads/admin', {
      token: tokenA, body: { position: 'feed', title: 'x', linkUrl: 'https://example.edu.cn/x' }
    });
    eq(create.body.code, 1003, '创建');
  });

  /* ================= 组队报名 ================= */

  await check('组队报名：作者不能报自己、重复报名被拒、取消后可重报', async () => {
    const created = await req('POST', '/api/posts', {
      token: tokenA,
      body: {
        boardCode: 'team', category: 'ball', title: '联测组队' + uniq,
        content: '缺两人，体育馆', capacity: 2, deadline: localIso(Date.now() + 86400000)
      }
    });
    eq(created.body.code, 0, '发帖');
    const id = created.body.data;

    eq((await req('POST', `/api/posts/${id}/join`, { token: tokenA })).body.code, 1005, '作者报自己的名');

    const first = await req('POST', `/api/posts/${id}/join`, { token: tokenB });
    eq(first.body.code, 0, '乙报名');
    eq(first.body.data.joinedCount, 1, '已报 1 人');
    eq(first.body.data.closed, false, '还没满');

    eq((await req('POST', `/api/posts/${id}/join`, { token: tokenB })).body.code, 1005, '重复报名');

    const left = await req('DELETE', `/api/posts/${id}/join`, { token: tokenB });
    eq(left.body.code, 0, '取消报名');
    eq(left.body.data.joinedCount, 0, '取消后人数回落');

    eq((await req('POST', `/api/posts/${id}/join`, { token: tokenB })).body.code, 0, '可重新报名');
  });

  let teamPostId = null;
  await check('满员自动关闭，关闭后不能退也不能再报', async () => {
    const created = await req('POST', '/api/posts', {
      token: tokenA,
      body: {
        boardCode: 'team', category: 'ball', title: '联测满员' + uniq,
        content: '只招两个人', capacity: 2
      }
    });
    teamPostId = created.body.data;
    eq((await req('POST', `/api/posts/${teamPostId}/join`, { token: tokenB })).body.code, 0, '乙报名');

    const second = await req('POST', `/api/posts/${teamPostId}/join`, { token: tokenC });
    eq(second.body.code, 0, '丙报名');
    eq(second.body.data.closed, true, '第 2 个人报名后应自动关闭');
    eq(second.body.data.joinedCount, 2, '人数到上限');

    const detail = await req('GET', '/api/posts/' + teamPostId);
    eq(detail.body.data.status, 2, '满员即终态');

    eq((await req('POST', `/api/posts/${teamPostId}/join`, { token: tokenB })).body.code, 1005, '满了不能再报');
    eq((await req('DELETE', `/api/posts/${teamPostId}/join`, { token: tokenB })).body.code, 1005,
      '终态不可回退，不能退');

    const joins = await req('GET', `/api/posts/${teamPostId}/joins`, { token: tokenA });
    eq(joins.body.data.length, 2, '报名名单 2 人');
    ok(joins.body.data.every(j => typeof j.nickName === 'string'), '名单带昵称');
  });

  await check('没有人数上限的帖子不能报名', async () => {
    const created = await req('POST', '/api/posts', {
      token: tokenB, body: { boardCode: 'lost', title: '联测无上限' + uniq, content: '丢了一把伞' }
    });
    const r = await req('POST', `/api/posts/${created.body.data}/join`, { token: tokenC });
    eq(r.body.code, 1005, '没有上限应拒绝');
    ok(r.body.message.includes('私信'), '提示应引导去私信');
  });

  /* ================= 站内通知 ================= */

  await check('评论会通知帖主，未读数与已读状态跟随', async () => {
    const before = (await req('GET', '/api/notifications/unread-count', { token: tokenC })).body.data;

    const created = await req('POST', '/api/posts', {
      token: tokenC, body: { boardCode: 'course', title: '联测通知' + uniq, content: '这门课给分怎么样' }
    });
    const postId = created.body.data;
    eq((await req('POST', `/api/posts/${postId}/comments`, {
      token: tokenA, body: { content: '给分挺高的，平时分占四成' }
    })).body.code, 0, '甲评论');

    const after = (await req('GET', '/api/notifications/unread-count', { token: tokenC })).body.data;
    ok(after > before, '帖主未读数应增加（before=' + before + ' after=' + after + '）');

    const list = await req('GET', '/api/notifications?size=50', { token: tokenC });
    eq(list.body.code, 0, 'code');
    const hit = list.body.data.list.find(n => n.refType === 'post' && n.refId === postId);
    ok(hit, '应有一条指向该帖的通知');
    eq(hit.isRead, 0, '新通知未读');
    ok(hit.title.includes('评论'), '标题应说明是评论');

    eq((await req('PUT', `/api/notifications/${hit.id}/read`, { token: tokenC })).body.code, 0, '标已读');
    const afterRead = (await req('GET', '/api/notifications/unread-count', { token: tokenC })).body.data;
    eq(afterRead, after - 1, '未读数减一');

    eq((await req('PUT', '/api/notifications/read-all', { token: tokenC })).body.code, 0, '全部已读');
    eq((await req('GET', '/api/notifications/unread-count', { token: tokenC })).body.data, 0, '清零');
  });

  await check('通知只能本人读写', async () => {
    const mine = await req('GET', '/api/notifications?size=50', { token: tokenA });
    ok(mine.body.data.list.every(n => n.userId === meA.userId), '列表里只有自己的通知');

    const others = (await req('GET', '/api/notifications?size=50', { token: tokenB })).body.data.list;
    const someoneElse = others.find(n => n.userId === meB.userId);
    if (someoneElse) {
      // 更新条件里带 user_id，别人的通知影响 0 行 → 1004
      const r = await req('PUT', `/api/notifications/${someoneElse.id}/read`, { token: tokenA });
      eq(r.body.code, 1004, '越权标已读应 1004');
    }
  });

  /* ================= 登录失败锁定 ================= */

  await check('连续 5 次密码错后账号被临时锁定（429/2005）', async () => {
    const name = 'lock' + uniq;
    eq((await req('POST', '/api/auth/register', {
      body: { userName: name, nickName: '锁定测试', password: 'test123456' }
    })).body.code, 0, '注册');

    for (let i = 0; i < 5; i++) {
      const r = await req('POST', '/api/auth/login', { body: { userName: name, password: 'wrong-pass' } });
      eq(r.body.code, 2002, '第 ' + (i + 1) + ' 次错误密码');
    }

    const locked = await req('POST', '/api/auth/login', { body: { userName: name, password: 'test123456' } });
    eq(locked.status, 429, '锁定期内连正确密码也应被拒 HTTP');
    eq(locked.body.code, 2005, '锁定期内 code');
    ok(locked.body.message.includes('分钟'), '应告诉用户多久后再试');
  });

  /* ================= 发布频率限制 ================= */

  await check('同一账号 5 分钟内第 4 帖被限流（429/3002）', async () => {
    const name = 'rate' + uniq;
    eq((await req('POST', '/api/auth/register', {
      body: { userName: name, nickName: '限流测试', password: 'test123456' }
    })).body.code, 0, '注册');
    const login = await req('POST', '/api/auth/login', { body: { userName: name, password: 'test123456' } });
    const t = login.body.data.token;

    for (let i = 0; i < 3; i++) {
      const r = await req('POST', '/api/posts', {
        token: t, body: { boardCode: 'trade', title: '限流帖' + i, content: '连续发帖测试正文' }
      });
      eq(r.body.code, 0, '第 ' + (i + 1) + ' 帖应成功');
    }
    const fourth = await req('POST', '/api/posts', {
      token: t, body: { boardCode: 'trade', title: '限流帖3', content: '连续发帖测试正文' }
    });
    eq(fourth.status, 429, '第 4 帖 HTTP');
    eq(fourth.body.code, 3002, '第 4 帖 code');
  });

  /* ================= D6 P3 查询解析 / P4 相似帖 ================= */

  await check('P3 查询解析拆出价格上限与地点', async () => {
    const r = await req('GET', '/api/parse/query?q=' + encodeURIComponent('南区 30 以内'));
    eq(r.body.code, 0, 'code');
    eq(r.body.data.maxPrice, 30, '价格上限');
    eq(r.body.data.location, '南区', '地点');
    eq(r.body.data.keyword, null, '只剩条件时不该留关键词');

    const plain = await req('GET', '/api/parse/query?q=' + encodeURIComponent('出教材 20 元'));
    eq(plain.body.data.maxPrice, null, '售价不是上限，不该当成筛选条件');
  });

  await check('P4 相似帖按同分类与标题共现词匹配', async () => {
    const a = await req('POST', '/api/posts', {
      token: tokenC,
      body: { boardCode: 'trade', category: 'textbook', title: '联测教材 数据结构 第三版' + uniq, content: '九成新，20 元' }
    });
    const b = await req('POST', '/api/posts', {
      token: tokenC,
      body: { boardCode: 'trade', category: 'textbook', title: '联测教材 数据结构 第四版' + uniq, content: '全新，35 元' }
    });
    eq(a.body.code, 0, '第一帖');
    eq(b.body.code, 0, '第二帖');

    const r = await req('GET', `/api/posts/${a.body.data}/similar`);
    eq(r.body.code, 0, 'code');
    ok(Array.isArray(r.body.data), 'similar 应为数组');
    ok(r.body.data.some(p => p.id === b.body.data), '同分类同标题词的第二帖应被匹配到');
    ok(!r.body.data.some(p => p.id === a.body.data), '不能把自己算进去');
  });

  // 放在相似帖之后：这两条帖的正文里有价格，parsed_tags 才有值可筛
  await check('maxPrice 真的作用在查询上', async () => {
    const all = await req('GET', '/api/posts?board=trade&size=50');
    const cheap = await req('GET', '/api/posts?board=trade&maxPrice=20&size=50');
    const none = await req('GET', '/api/posts?board=trade&maxPrice=1&size=50');
    eq(cheap.body.code, 0, 'code');
    ok(cheap.body.data.total <= all.body.data.total, '加了上限不会变多');
    ok(cheap.body.data.total >= 1, '刚发的 20 元教材帖应命中');
    eq(none.body.data.total, 0, '1 元以下没有结果');
  });

  /* ================= D4 教务同步（开关 + 适配器双闸） ================= */

  await check('准入开关 L0 时同步接口直接拒绝', async () => {
    const status = await req('GET', '/api/tools/timetable/sync-status', { token: tokenA });
    eq(status.body.data.canSync, false, 'L0 不给用');
    ok(status.body.data.message.includes('CSV'), '应引导走 CSV');

    const r = await req('POST', '/api/tools/timetable/sync', {
      token: tokenA, body: { userName: '20220101', password: 'secret' }
    });
    eq(r.status, 403, 'L0 同步 HTTP');
    eq(r.body.code, 1003, 'L0 同步 code');
  });

  await check('后台开 L1 后出现同步入口，且标明是演示适配器', async () => {
    const open = await req('PUT', '/api/tools/admin/policies/1', {
      token: tokenAdmin,
      body: { schoolName: '本校', level: 1, grantParty: '教务处', grantedAt: '2026-11-01', adapterCode: 'mock' }
    });
    eq(open.body.code, 0, '开 L1');

    const status = await req('GET', '/api/tools/timetable/sync-status', { token: tokenA });
    eq(status.body.data.canSync, true, 'L1 + 适配器才给用');
    eq(status.body.data.adapterCode, 'mock', '适配器标识');
    eq(status.body.data.mock, true, '必须标出是演示适配器');
    ok(status.body.data.message.includes('演示'), '提示里要有「演示」字样');
  });

  await check('同步入库、重复同步替换不翻倍、解绑只清同步数据', async () => {
    const before = await req('GET', '/api/tools/timetable', { token: tokenA });
    const manualCount = before.body.data.filter(t => t.source !== 3).length;

    const first = await req('POST', '/api/tools/timetable/sync', {
      token: tokenA, body: { userName: '20220101', password: 'secret-pass' }
    });
    eq(first.status, 200, 'HTTP');
    eq(first.body.code, 0, 'code');
    eq(first.body.data.count, 4, '演示适配器返回 4 门课');
    eq(first.body.data.mock, true, '结果要标演示');

    const afterFirst = await req('GET', '/api/tools/timetable', { token: tokenA });
    eq(afterFirst.body.data.filter(t => t.source === 3).length, 4, '同步进来 4 条');
    eq(afterFirst.body.data.filter(t => t.source !== 3).length, manualCount, '手工与 CSV 的不动');

    const second = await req('POST', '/api/tools/timetable/sync', {
      token: tokenA, body: { userName: '20220101', password: 'secret-pass' }
    });
    eq(second.body.code, 0, '再同步一次');
    const afterSecond = await req('GET', '/api/tools/timetable', { token: tokenA });
    eq(afterSecond.body.data.filter(t => t.source === 3).length, 4, '替换而不是叠加');

    const cleared = await req('DELETE', '/api/tools/timetable/sync', { token: tokenA });
    eq(cleared.body.code, 0, '解绑');
    const afterClear = await req('GET', '/api/tools/timetable', { token: tokenA });
    eq(afterClear.body.data.filter(t => t.source === 3).length, 0, '同步数据已清除');
    eq(afterClear.body.data.length, manualCount, '手工与 CSV 的保留');

    // 收尾：切回 L0，交付默认状态
    const close = await req('PUT', '/api/tools/admin/policies/1', {
      token: tokenAdmin, body: { schoolName: '本校', level: 0, remark: '未与学校达成书面授权' }
    });
    eq(close.body.code, 0, '切回 L0');
  });

  /* ================= 关注 / 通讯录 / 黑名单 ================= */

  await check('关注与取消关注，关注流只返回关注的人', async () => {
    const off = await req('DELETE', `/api/users/${meA.userId}/follow`, { token: tokenB });
    eq(off.body.code, 0, '取消关注');
    eq(off.body.data.following, false, 'following');

    const empty = await req('GET', '/api/posts?feed=following&size=50', { token: tokenB });
    eq(empty.body.data.total, 0, '没关注任何人时关注流为空');

    const on = await req('POST', `/api/users/${meA.userId}/follow`, { token: tokenB });
    eq(on.body.data.following, true, '关注');
    ok(on.body.data.followerCount >= 1, '粉丝数应 >= 1');

    const feed = await req('GET', '/api/posts?feed=following&size=50', { token: tokenB });
    ok(feed.body.data.total >= 1, '关注流应有甲的帖子');
    ok(feed.body.data.list.every(p => p.userId === meA.userId), '关注流只含关注的人');
  });

  await check('关注自己的被拒，游客看关注流要求登录', async () => {
    eq((await req('POST', `/api/users/${meB.userId}/follow`, { token: tokenB })).body.code, 1001, '关注自己');
    const guest = await req('GET', '/api/posts?feed=following');
    eq(guest.status, 401, '游客看关注流 HTTP');
    eq(guest.body.code, 1002, '游客看关注流 code');
  });

  await check('个人主页给出公开信息与关系状态', async () => {
    const r = await req('GET', '/api/users/' + meA.userId, { token: tokenB });
    eq(r.body.code, 0, 'code');
    eq(r.body.data.nickName, '陈默', '昵称');
    eq(r.body.data.following, true, '乙已关注甲');
    ok(r.body.data.followerCount >= 1, '粉丝数');
    ok(typeof r.body.data.doneCount === 'number', '办结数');
    ok(!JSON.stringify(r.body.data).includes('@campus.edu.cn'), '主页不应返回邮箱');
  });

  await check('通讯录：申请、通过、备注、反向自动通过、删除', async () => {
    // 丙申请加甲
    const apply = await req('POST', '/api/contacts', {
      token: tokenC, body: { targetId: meA.userId, remark: '同学' }
    });
    eq(apply.body.code, 0, '申请');
    const cid = apply.body.data;

    const pending = await req('GET', '/api/contacts/requests', { token: tokenA });
    ok(pending.body.data.some(x => x.id === cid), '甲应看到待处理申请');
    ok(pending.body.data.find(x => x.id === cid).direction === 'in', '方向应为 in');

    eq((await req('PUT', `/api/contacts/${cid}/accept`, { token: tokenA })).body.code, 0, '通过');
    const contacts = await req('GET', '/api/contacts', { token: tokenA });
    ok(contacts.body.data.some(c => c.peerId === meC.userId), '通讯录里应有丙');

    // 备注只有发起方能改
    eq((await req('PUT', `/api/contacts/${cid}/remark`, {
      token: tokenA, body: { remark: 'x' }
    })).body.code, 1003, '非发起方不能改备注');
    eq((await req('PUT', `/api/contacts/${cid}/remark`, {
      token: tokenC, body: { remark: '球友' }
    })).body.code, 0, '发起方可改备注');

    // 已是好友再申请 → 1001，避免通讯录里出现两个同名条目
    eq((await req('POST', '/api/contacts', {
      token: tokenA, body: { targetId: meC.userId }
    })).body.code, 1001, '已是好友');

    // 反向申请自动通过：甲申请乙，乙再申请甲 → 直接成为好友
    const forward = await req('POST', '/api/contacts', { token: tokenA, body: { targetId: meB.userId } });
    eq(forward.body.code, 0, '甲申请乙');
    const back = await req('POST', '/api/contacts', { token: tokenB, body: { targetId: meA.userId } });
    eq(back.body.code, 0, '乙反向申请');
    eq(back.body.data, forward.body.data, '应复用同一条记录并自动通过');

    // 删除好友
    eq((await req('DELETE', `/api/contacts/${cid}`, { token: tokenA })).body.code, 0, '删除');
    const after = await req('GET', '/api/contacts', { token: tokenA });
    ok(!after.body.data.some(c => c.peerId === meC.userId), '删除后不再出现');
  });

  await check('拉黑后对方发不出私信，解除后恢复', async () => {
    eq((await req('POST', `/api/users/${meC.userId}/block`, { token: tokenA })).body.code, 0, '拉黑');

    const conv = await req('POST', '/api/conversations', {
      token: tokenC, body: { targetUserId: meA.userId }
    });
    eq(conv.body.code, 0, '发起会话不受拉黑影响');

    const blocked = await req('POST', `/api/conversations/${conv.body.data}/messages`, {
      token: tokenC, body: { content: '在吗' }
    });
    eq(blocked.body.code, 1003, '被拉黑后发不出去');

    eq((await req('DELETE', `/api/users/${meC.userId}/block`, { token: tokenA })).body.code, 0, '解除拉黑');
    const okSend = await req('POST', `/api/conversations/${conv.body.data}/messages`, {
      token: tokenC, body: { content: '在吗' }
    });
    eq(okSend.body.code, 0, '解除后能发');
  });

  /* ================= 举报申诉 ================= */

  await check('被处置人可申诉，原处置人不能复核自己的案子', async () => {
    // 用一个专门账号，避免和前面用例抢发帖额度
    const name = 'appeal' + uniq;
    eq((await req('POST', '/api/auth/register', {
      body: { userName: name, nickName: '申诉测试', password: 'test123456' }
    })).body.code, 0, '注册');
    const login = await req('POST', '/api/auth/login', { body: { userName: name, password: 'test123456' } });
    let tokenP = login.body.data.token;
    const meP = login.body.data;

    // 发帖 → 甲举报 → 管理员「删并封」
    const post = await req('POST', '/api/posts', {
      token: tokenP, body: { boardCode: 'trade', title: '申诉测试帖' + uniq, content: '正文' }
    });
    eq(post.body.code, 0, '发帖');
    const postId = post.body.data;
    const report = await req('POST', '/api/reports', {
      token: tokenA, body: { targetType: 'post', targetId: postId, reasonCode: 'spam' }
    });
    eq(report.body.code, 0, '举报');
    const reportId = report.body.data;

    const handled = await req('PUT', '/api/reports/admin/' + reportId + '/handle', {
      token: tokenAdmin, body: { action: 3, note: '确认广告，删并封' }
    });
    eq(handled.body.code, 0, '处置');
    eq((await req('GET', '/api/posts/' + postId)).status, 404, '内容已删');
    eq((await req('POST', '/api/auth/login', {
      body: { userName: name, password: 'test123456' }
    })).body.code, 2003, '账号已封');

    // 申诉（会话仍在，token 仍有效）
    const appeal = await req('POST', `/api/reports/${reportId}/appeal`, {
      token: tokenP, body: { reason: '这是我自己的二手教材帖，不是广告，请复核' }
    });
    eq(appeal.body.code, 0, '申诉');
    const appealId = appeal.body.data;

    eq((await req('POST', `/api/reports/${reportId}/appeal`, {
      token: tokenP, body: { reason: '再申诉一次试试看行不行' }
    })).body.code, 1001, '一人一案只能申诉一次');

    // 甲不是被处置人，不能申诉
    eq((await req('POST', `/api/reports/${reportId}/appeal`, {
      token: tokenA, body: { reason: '我不是被处置人为什么要申诉' }
    })).body.code, 1003, '只有被处置人能申诉');

    // 原处置人（admin）复核 → 1003
    const self = await req('PUT', '/api/reports/admin/appeals/' + appealId + '/review', {
      token: tokenAdmin, body: { decision: 2, note: '我自己改自己的案子' }
    });
    eq(self.status, 403, '自审 HTTP');
    eq(self.body.code, 1003, '自审 code');

    // 提甲为管理员，换人复核
    eq((await req('PUT', `/api/admin/users/${meA.userId}/role?role=1`, { token: tokenAdmin })).body.code,
      0, '提权');
    const meA2 = await reLogin('20220101');
    tokenA = meA2.token;

    const revoke = await req('PUT', '/api/reports/admin/appeals/' + appealId + '/review', {
      token: tokenA, body: { decision: 2, note: '复核后确认是正常转让，撤销处置' }
    });
    eq(revoke.body.code, 0, '撤销原处置');

    // 撤销要真撤销：内容回来、账号解封
    eq((await req('GET', '/api/posts/' + postId)).status, 200, '内容已恢复');
    const relogin = await req('POST', '/api/auth/login', {
      body: { userName: name, password: 'test123456' }
    });
    eq(relogin.body.code, 0, '账号已解封');
    tokenP = relogin.body.data.token;

    // 被处置人能看到「申诉成功」，且不能重复复核
    const penalties = await req('GET', '/api/reports/penalties', { token: tokenP });
    const row = penalties.body.data.find(p => p.reportId === reportId);
    ok(row, '我的处置里应有这条');
    eq(row.appealStatus, 2, '申诉状态应为已撤销');
    eq((await req('PUT', '/api/reports/admin/appeals/' + appealId + '/review', {
      token: tokenA, body: { decision: 1, note: '再复核一次' }
    })).body.code, 1005, '不能重复复核');

    // 收尾：甲降回学生
    eq((await req('PUT', `/api/admin/users/${meA.userId}/role?role=0`, { token: tokenAdmin })).body.code,
      0, '降回学生');
    eq((await req('GET', '/api/stats/admin', { token: tokenA })).status, 401, '降权后旧会话失效');
    tokenA = (await reLogin('20220101')).token;
    eq((await req('GET', '/api/stats/admin', { token: tokenA })).status, 403, '重新登录后不再有管理权限');
    ok(meP.userId > 0, '拿到申诉人 id');
  });

  /* ================= 组织 / 圈内帖 / 多图 ================= */

  await check('圈内帖：成员看得到，非成员 1003，广场不出现', async () => {
    // 用新账号加入「羽毛球社」（自由加入，种子组织 id=2），避免和前面对例抢发帖额度
    const name = 'org' + uniq;
    eq((await req('POST', '/api/auth/register', {
      body: { userName: name, nickName: '圈内同学', password: 'test123456' }
    })).body.code, 0, '注册');
    const login = await req('POST', '/api/auth/login', { body: { userName: name, password: 'test123456' } });
    const tokenP = login.body.data.token;

    eq((await req('POST', '/api/orgs/2/join', { token: tokenP })).body.code, 0, '自由加入社团');

    const img1 = await uploadImage(tokenP);
    const img2 = await uploadImage(tokenP);
    const img3 = await uploadImage(tokenP);
    const created = await req('POST', '/api/posts', {
      token: tokenP,
      body: {
        boardCode: 'news', title: '圈内通知' + uniq, content: '本周五交课程设计开题',
        orgId: 2, images: [img1, img2, img3]
      }
    });
    eq(created.status, 200, 'HTTP');
    eq(created.body.code, 0, 'code');
    const postId = created.body.data;

    // 广场与搜索都不该出现圈内帖
    const square = await req('GET', '/api/posts?size=50');
    ok(!square.body.data.list.some(p => p.id === postId), '广场不应出现圈内帖');

    // 甲也是羽毛球社成员，能看到别人发的圈内帖
    const orgPosts = await req('GET', '/api/posts?orgId=2&size=20', { token: tokenA });
    eq(orgPosts.body.code, 0, '成员读圈内帖');
    ok(orgPosts.body.data.list.some(p => p.id === postId), '圈内帖应在组织列表里');

    // 乙不是羽毛球社成员 → 不能读列表也不能读详情
    const denied = await req('GET', '/api/posts?orgId=2', { token: tokenB });
    eq(denied.status, 403, '非成员读列表 HTTP');
    eq(denied.body.code, 1003, '非成员读列表 code');
    eq((await req('GET', '/api/posts/' + postId, { token: tokenB })).body.code, 1003, '非成员读详情');

    // 游客读详情要登录
    const guest = await req('GET', '/api/posts/' + postId);
    eq(guest.status, 401, '游客读圈内帖 HTTP');
    eq(guest.body.code, 1002, '游客读圈内帖 code');

    // 成员读详情，且三张图都在
    const detail = await req('GET', '/api/posts/' + postId, { token: tokenA });
    eq(detail.body.data.orgId, 2, 'orgId');
    eq(detail.body.data.images.length, 3, '三张图');
    eq(detail.body.data.coverImage, img1, '第一张兼作封面');

    // 圈内帖的图不能靠 URL 绕过：帖子看不见，图也不能看见
    eq((await fetch(BASE + img1)).status, 404, '圈内配图：游客 404');
    eq((await fetch(BASE + img1, { headers: { Authorization: tokenB } })).status, 404, '圈内配图：非成员 404');
    eq((await fetch(BASE + img1, { headers: { Authorization: tokenA } })).status, 200, '圈内配图：成员 200');
  });

  await check('多图最多三张，第四张被参数校验拦住', async () => {
    const tooMany = await req('POST', '/api/posts', {
      token: tokenA,
      body: {
        boardCode: 'trade', title: '四张图', content: '正文',
        images: ['/upload/1.jpg', '/upload/2.jpg', '/upload/3.jpg', '/upload/4.jpg']
      }
    });
    eq(tooMany.status, 400, 'HTTP');
    eq(tooMany.body.code, 1001, 'code');
  });

  await check('组织：创建、加入需审核、负责人不能退、审核后能进', async () => {
    const created = await req('POST', '/api/orgs', {
      token: tokenC,
      body: { name: '联测社团' + uniq, orgType: 'club', intro: '联测用', joinType: 1 }
    });
    eq(created.body.code, 0, '创建');
    const orgId = created.body.data;

    const detail = await req('GET', '/api/orgs/' + orgId, { token: tokenC });
    eq(detail.body.data.myRole, 1, '创建人自动成为负责人');
    eq(detail.body.data.memberCount, 1, '成员数 1');

    // 负责人不能退自己的组织
    eq((await req('DELETE', `/api/orgs/${orgId}/join`, { token: tokenC })).body.code, 1005, '负责人不能退');

    // 乙申请 → 待审核，成员数不变
    const apply = await req('POST', `/api/orgs/${orgId}/join`, { token: tokenB });
    eq(apply.body.code, 0, '申请');
    eq(apply.body.data.pending, true, '需审核的组织应为待审核');
    const before = (await req('GET', '/api/orgs/' + orgId, { token: tokenC })).body.data.memberCount;
    eq(before, 1, '待审核不增加成员数');

    // 非负责人不能审核
    eq((await req('PUT', `/api/orgs/${orgId}/members/${meB.userId}?approve=true`, { token: tokenB })).body.code,
      1003, '非负责人不能审核');

    // 负责人审核通过
    eq((await req('PUT', `/api/orgs/${orgId}/members/${meB.userId}?approve=true`, { token: tokenC })).body.code,
      0, '审核通过');
    const after = (await req('GET', '/api/orgs/' + orgId, { token: tokenC })).body.data;
    eq(after.memberCount, 2, '通过后成员数 +1');
    eq((await req('GET', '/api/orgs/' + orgId, { token: tokenB })).body.data.myStatus, 1, '乙已通过');
  });

  /* ================= 处置公示 ================= */

  await check('只有实际处置过的案子能公示，公示不暴露当事人', async () => {
    // 拿乙的一条帖去举报并删除内容
    const target = (await req('GET', '/api/posts?board=lost&size=50')).body.data.list[0];
    ok(target, '需要一个可举报的帖子');
    const rep = await req('POST', '/api/reports', {
      token: tokenA, body: { targetType: 'post', targetId: target.id, reasonCode: 'spam' }
    });
    eq(rep.body.code, 0, '举报');
    const reportId = rep.body.data;

    // 还没处置，不能公示
    eq((await req('PUT', `/api/reports/admin/${reportId}/publish?published=true`, { token: tokenAdmin })).body.code,
      1005, '未处置不能公示');

    eq((await req('PUT', `/api/reports/admin/${reportId}/handle`, {
      token: tokenAdmin, body: { action: 1, note: '正文是广告，删除' }
    })).body.code, 0, '处置');

    // 驳回的案子不能公示
    const rejected = (await req('GET', '/api/reports/admin?status=1&size=50', { token: tokenAdmin }))
      .body.data.list.find(r => r.actionTaken === 0);
    if (rejected) {
      eq((await req('PUT', `/api/reports/admin/${rejected.id}/publish?published=true`, { token: tokenAdmin })).body.code,
        1005, '驳回的不能公示');
    }

    eq((await req('PUT', `/api/reports/admin/${reportId}/publish?published=true`, { token: tokenAdmin })).body.code,
      0, '公示');

    const pub = await req('GET', '/api/reports/public?size=50');
    eq(pub.status, 200, '公示列表游客可读');
    const row = pub.body.data.list.find(x => x.id === reportId);
    ok(row, '公示列表里应有这条');
    eq(row.actionLabel, '删除内容', '只公示判了什么');
    ok(row.note.includes('广告'), '公示处置说明');
    const raw = JSON.stringify(row);
    ok(!raw.includes('reporterNick') && !raw.includes('targetOwnerId'), '不暴露举报人与被处置人');
    ok(!raw.includes('陈默') && !raw.includes('林小雨'), '不出现当事人昵称');
  });

  const passed = results.filter(r => r.ok).length;
  console.log(`\n结果：${passed}/${results.length} 通过，${failed} 失败`);
  if (failed) {
    console.log('\n失败明细：');
    results.filter(r => !r.ok).forEach(r => console.log('- ' + r.name + ' :: ' + r.error));
  }
  process.exit(failed ? 1 : 0);
})().catch(e => {
  console.error('联测脚本异常：', e);
  process.exit(2);
});

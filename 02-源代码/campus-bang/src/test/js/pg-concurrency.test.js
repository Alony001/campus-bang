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
  const text = await res.text();
  let json = null;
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

function eq(a, b, label) {
  if (a !== b) throw new Error(`${label || '值'} 期望 ${JSON.stringify(b)}，实际 ${JSON.stringify(a)}`);
}

function ok(v, label) { if (!v) throw new Error(label || '断言失败'); }

(async () => {
  console.log('目标：' + BASE + '\n');

  const login = async (u, p = '123456') => {
    const r = await req('POST', '/api/auth/login', { body: { userName: u, password: p } });
    if (r.body.code !== 0) throw new Error('登录失败 ' + u + '：' + JSON.stringify(r.body));
    return r.body.data.token;
  };

  const tokenA = await login('20220101');
  const tokenB = await login('20220102');

  await check('临时联系方式到期后接口隐藏正文（数据库时间已过期）', async () => {
    const list = await req('GET', '/api/conversations/1/messages', { token: tokenA });
    eq(list.status, 200, 'HTTP');
    const expired = list.body.data.filter(m => m.type === 2);
    ok(expired.length > 0, '应存在临时联系方式消息');
    for (const m of expired) {
      eq(m.expired, true, '消息 ' + m.id + ' 应标记过期');
      eq(m.content, '（联系方式已过期）', '消息 ' + m.id + ' 正文');
      ok(!m.content.includes('138'), '不应泄露号码');
    }
    const convs = await req('GET', '/api/conversations', { token: tokenA });
    const c = convs.body.data.find(x => x.id === 1);
    ok(c && !String(c.lastContent || '').includes('138'), '会话摘要不应泄露号码');
  });

  await check('同一帖子并发办结只有一个成功', async () => {
    const create = await req('POST', '/api/posts', {
      token: tokenA,
      body: { boardCode: 'lost', title: '并发测试帖', content: '图书馆丢伞' }
    });
    eq(create.body.code, 0, '发帖');
    const id = create.body.data;
    const race = await Promise.all([
      req('PUT', `/api/posts/${id}/status?target=2`, { token: tokenA }),
      req('PUT', `/api/posts/${id}/status?target=3`, { token: tokenA }),
      req('PUT', `/api/posts/${id}/status?target=2`, { token: tokenA })
    ]);
    const success = race.filter(r => r.body.code === 0).length;
    const conflict = race.filter(r => r.body.code === 1005).length;
    eq(success, 1, '应只有 1 个成功，实际 ' + success + '，返回：' + JSON.stringify(race.map(r => r.body.code)));
    eq(conflict, 2, '其余应返回 1005');
    const detail = await req('GET', '/api/posts/' + id);
    ok([2, 3].includes(detail.body.data.status), '最终应落在终态');
  });

  await check('同一评论并发删除计数只减一次', async () => {
    const create = await req('POST', '/api/posts', {
      token: tokenA,
      body: { boardCode: 'course', title: '并发评论测试', content: '计算机网络' }
    });
    const postId = create.body.data;
    const c = await req('POST', `/api/posts/${postId}/comments`, { token: tokenA, body: { content: '待并发删除' } });
    const cid = c.body.data;
    const before = (await req('GET', '/api/posts/' + postId)).body.data.commentCount;
    const race = await Promise.all([
      req('DELETE', `/api/posts/${postId}/comments/${cid}`, { token: tokenA }),
      req('DELETE', `/api/posts/${postId}/comments/${cid}`, { token: tokenA }),
      req('DELETE', `/api/posts/${postId}/comments/${cid}`, { token: tokenA })
    ]);
    const codes = race.map(r => r.body.code);
    const success = codes.filter(c => c === 0).length;
    console.log('      并发删除返回码：' + JSON.stringify(codes) + '，成功 ' + success);
    ok(success >= 1, '至少 1 个删除成功，实际：' + JSON.stringify(codes));
    // 软删除是幂等的：并发下允许都返回成功，但计数绝不能重复扣减
    const after = (await req('GET', '/api/posts/' + postId)).body.data.commentCount;
    eq(after, before - 1, '计数只应减 1（实际 ' + before + ' -> ' + after + '）');
  });

  await check('并发重复注册只成功一个且失败返回 2001', async () => {
    const name = 'race' + Date.now().toString().slice(-8);
    const body = { userName: name, nickName: '并发注册', password: 'test123456' };
    const race = await Promise.all([
      req('POST', '/api/auth/register', { body }),
      req('POST', '/api/auth/register', { body }),
      req('POST', '/api/auth/register', { body })
    ]);
    const codes = race.map(r => r.body.code);
    const success = codes.filter(c => c === 0).length;
    console.log('      并发注册返回码：' + JSON.stringify(codes) + '，成功 ' + success);
    eq(success, 1, '应只有 1 个成功');
    ok(codes.filter(c => c !== 0).every(c => c === 2001),
      '失败应统一返回 2001（不能是 5000），实际：' + JSON.stringify(codes));
  });

  await check('并发编辑与办结不会把终态改回进行中', async () => {
    const create = await req('POST', '/api/posts', {
      token: tokenB,
      body: { boardCode: 'team', title: '并发编辑测试', content: '组队打球' }
    });
    const id = create.body.data;
    const race = await Promise.all([
      req('PUT', `/api/posts/${id}/status?target=2`, { token: tokenB }),
      req('PUT', `/api/posts/${id}`, {
        token: tokenB, body: { boardCode: 'team', title: '改标题', content: '改正文' }
      })
    ]);
    const detail = await req('GET', '/api/posts/' + id);
    eq(detail.body.data.status, 2, '终态必须保持');
    console.log('      编辑返回：' + JSON.stringify(race[1].body.code) + '，状态：' + detail.body.data.status);
  });

  await check('同一人并发上报同一格只留一票', async () => {
    const vote = {
      building: '并发楼', roomNo: 'C' + Date.now().toString().slice(-4),
      weekday: 5, startSection: 3, endSection: 4, busy: 0
    };
    const race = await Promise.all([
      req('POST', '/api/tools/rooms/report', { token: tokenA, body: vote }),
      req('POST', '/api/tools/rooms/report', { token: tokenA, body: { ...vote, busy: 1 } }),
      req('POST', '/api/tools/rooms/report', { token: tokenA, body: vote })
    ]);
    const codes = race.map(r => r.body.code);
    console.log('      并发上报返回码：' + JSON.stringify(codes));
    ok(codes.every(c => c === 0), '并发上报不应报错，实际：' + JSON.stringify(codes));

    const slots = await req('GET', '/api/tools/rooms?weekday=5', { token: tokenA });
    const mine = slots.body.data.filter(x => x.roomNo === vote.roomNo);
    eq(mine.length, 1, '同一人同一格只应有一条聚合记录');
    eq(mine[0].totalVotes, 1, '票数不应翻倍（实际 ' + mine[0].totalVotes + '）');
  });

  await check('并发切换收藏后计数与实际行数一致', async () => {
    const create = await req('POST', '/api/posts', {
      token: tokenB, body: { boardCode: 'trade', title: '并发收藏测试', content: '二手教材' }
    });
    const id = create.body.data;
    await Promise.all([
      req('POST', `/api/posts/${id}/favorite`, { token: tokenA }),
      req('POST', `/api/posts/${id}/favorite`, { token: tokenA }),
      req('POST', `/api/posts/${id}/favorite`, { token: tokenA })
    ]);
    const favs = await req('GET', '/api/posts/favorites?size=50', { token: tokenA });
    const rows = favs.body.data.list.filter(p => p.id === id).length;
    const detail = await req('GET', '/api/posts/' + id);
    eq(detail.body.data.favoriteCount, rows,
      '计数应与实际收藏行数一致（count=' + detail.body.data.favoriteCount + '，rows=' + rows + '）');
    ok(rows <= 1, '同一个人最多占一行，实际 ' + rows);
  });

  const passed = results.filter(r => r.ok).length;
  console.log(`\n结果：${passed}/${results.length} 通过，${failed} 失败`);
  if (failed) results.filter(r => !r.ok).forEach(r => console.log('- ' + r.name + ' :: ' + r.error));
  process.exit(failed ? 1 : 0);
})().catch(e => { console.error('异常：', e); process.exit(2); });

'use strict';

/**
 * 运维接口冒烟：健康检查、安全响应头、追踪号、接口清单、账号自助。
 * 需要服务已启动，且库里有种子数据（admin / 20220101）。
 *
 * 用法：OPS_BASE_URL=http://127.0.0.1:8184 node ops-smoke.test.js
 */

const assert = require('node:assert/strict');
const BASE = (process.env.OPS_BASE_URL || 'http://127.0.0.1:8184').replace(/\/$/, '');
const results = [];
const check = (name, ok, detail) => {
  results.push({ name, ok });
  console.log(`${ok ? '通过' : '失败'}  ${name}${ok ? '' : ' :: ' + detail}`);
};

async function login(userName, password = '123456') {
  const res = await fetch(BASE + '/api/auth/login', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ userName, password })
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error(`登录失败 ${userName}: ${JSON.stringify(body)}`);
  return body.data.token;
}

(async () => {
  // 1. 健康检查 + 安全响应头 + 追踪号
  const health = await fetch(BASE + '/api/health');
  const hb = await health.json();
  check('健康检查 200', health.status === 200, health.status);
  check('健康检查报告数据库可用', hb.data && hb.data.database === 'up', JSON.stringify(hb));
  check('安全响应头 nosniff', health.headers.get('x-content-type-options') === 'nosniff');
  check('安全响应头 X-Frame-Options', health.headers.get('x-frame-options') === 'DENY');
  check('追踪号已回写', !!health.headers.get('x-request-id'));

  const echoed = await fetch(BASE + '/api/health', { headers: { 'X-Request-Id': 'trace-test-001' } });
  check('上游追踪号被沿用', echoed.headers.get('x-request-id') === 'trace-test-001',
    echoed.headers.get('x-request-id'));

  // 2. 前端错误上报（匿名可用）
  const err = await fetch(BASE + '/api/ops/client-errors', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ message: 'smoke test', page: '/index.html' })
  });
  check('匿名错误上报可用', (await err.json()).code === 0);

  // 3. 运行时接口清单（管理员）
  const admin = await login('admin');
  const doc = await fetch(BASE + '/api/openapi.json', { headers: { Authorization: admin } });
  const d = await doc.json();
  check('接口清单可读', d.code === 0, JSON.stringify(d).slice(0, 120));
  check('接口数量合理（>50）', d.data && d.data.count > 50, d.data && d.data.count);
  check('包含帖子接口', !!(d.data && d.data.paths['/api/posts']));

  const studentToken = await login('20220101');
  const denied = await fetch(BASE + '/api/openapi.json', { headers: { Authorization: studentToken } });
  check('学生读接口清单被拒', denied.status === 403, denied.status);

  // 4. 数据导出
  const exp = await fetch(BASE + '/api/account/export', { headers: { Authorization: studentToken } });
  const eb = await exp.json();
  check('数据导出成功', eb.code === 0 && eb.data && eb.data.account && eb.data.account.userName === '20220101',
    JSON.stringify(eb).slice(0, 160));
  check('导出不含密码字段', !JSON.stringify(eb).includes('$2a$'), '出现 bcrypt 哈希');

  // 5. 下线所有设备：旧 token 立即失效
  const off = await fetch(BASE + '/api/account/logout-all', {
    method: 'POST', headers: { Authorization: studentToken }
  });
  check('下线所有设备 200', off.status === 200, off.status);
  const me = await fetch(BASE + '/api/auth/me', { headers: { Authorization: studentToken } });
  check('下线后旧 token 失效', me.status === 401, me.status);

  // 6. 注销：新注册账号，验密码后匿名化
  const name = 'del' + Date.now().toString().slice(-8);
  await fetch(BASE + '/api/auth/register', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ userName: name, nickName: '待注销', password: 'test123456' })
  });
  const delToken = await login(name, 'test123456');
  const wrong = await fetch(BASE + '/api/account?password=wrongpass1', {
    method: 'DELETE', headers: { Authorization: delToken }
  });
  check('注销时密码错误被拒', wrong.status === 401 || wrong.status === 400, wrong.status);
  const okDel = await fetch(BASE + '/api/account?password=test123456', {
    method: 'DELETE', headers: { Authorization: delToken }
  });
  check('注销成功', okDel.status === 200, okDel.status);
  const after = await fetch(BASE + '/api/auth/me', { headers: { Authorization: delToken } });
  check('注销后旧 token 失效', after.status === 401, after.status);
  const relogin = await fetch(BASE + '/api/auth/login', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ userName: name, password: 'test123456' })
  });
  check('注销后不能登录', (await relogin.json()).code !== 0);

  const failed = results.filter(r => !r.ok);
  console.log(`\n结果：${results.length - failed.length}/${results.length} 通过，${failed.length} 失败`);
  process.exit(failed.length ? 1 : 0);
})().catch(e => {
  console.error('执行失败：', e.message);
  process.exit(1);
});

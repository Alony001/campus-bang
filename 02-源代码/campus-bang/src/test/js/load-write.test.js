'use strict';

/**
 * 写路径压测：登录、发帖、图片读取，各测各的，结果不能相加。
 *
 * 用法：
 *   BASE=http://127.0.0.1:8080 SCENARIO=login DURATION=10 CONCURRENCY=10 node load-write.test.js
 *   SCENARIO=post | image
 *
 * 注意：
 * - 只能打独立库；发帖场景会灌数据，且受「3 帖/5 分钟/人」限流影响，
 *   账号池要够大（USERS 里放多个账号），否则大部分请求会是 3002。
 * - 登录场景用正确密码，不会触发锁定；失败锁定是另一条路径，见 e2e。
 */

const BASE = (process.env.BASE || 'http://127.0.0.1:8080').replace(/\/$/, '');
const SCENARIO = process.env.SCENARIO || 'login';
const CONCURRENCY = Number(process.env.CONCURRENCY || 10);
const DURATION = Number(process.env.DURATION || 10);
const PASSWORD = process.env.PASSWORD || '123456';
const USERS = (process.env.USERS || '20220101,20220102,20220103').split(',').map(s => s.trim());

const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64');

let stopAt = 0;
const latencies = [];
let ok = 0, failed = 0, rejected = 0;

const pct = (s, p) => s.length ? s[Math.min(s.length - 1, Math.ceil(p / 100 * s.length) - 1)] : 0;

async function login(userName) {
  const res = await fetch(BASE + '/api/auth/login', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ userName, password: PASSWORD })
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error('登录失败：' + JSON.stringify(body));
  return body.data.token;
}

async function upload(token) {
  const form = new FormData();
  form.append('file', new Blob([PNG], { type: 'image/png' }), 'load.png');
  const res = await fetch(BASE + '/api/upload/image', {
    method: 'POST', headers: { Authorization: token }, body: form
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error('上传失败：' + JSON.stringify(body));
  return body.data.url;
}

async function prepare(id) {
  const userName = USERS[id % USERS.length];
  if (SCENARIO === 'login') return { userName };
  const token = await login(userName);
  if (SCENARIO === 'post') return { token, seq: 0, userName };
  return { token, url: await upload(token) };
}

async function once(ctx, id) {
  if (SCENARIO === 'login') {
    const res = await fetch(BASE + '/api/auth/login', {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ userName: ctx.userName, password: PASSWORD })
    });
    const body = await res.json();
    if (body.code === 0) { ok++; return; }
    // 同账号并发登录会互相挤掉，不算错误，单列
    if (body.code === 1002 || body.code === 3002) { rejected++; return; }
    failed++; return;
  }
  if (SCENARIO === 'post') {
    const res = await fetch(BASE + '/api/posts', {
      method: 'POST',
      headers: { Authorization: ctx.token, 'content-type': 'application/json' },
      body: JSON.stringify({
        boardCode: 'trade',
        title: '压测帖 ' + id + '-' + (++ctx.seq),
        content: '压测内容，用于测量写路径延迟'
      })
    });
    const body = await res.json();
    if (body.code === 0) ok++;
    else if (body.code === 3002) rejected++;   // 限流，不算服务错误
    else failed++;
    return;
  }
  const res = await fetch(BASE + ctx.url, { headers: { Authorization: ctx.token } });
  await res.arrayBuffer();
  if (res.ok) ok++; else failed++;
}

async function worker(id) {
  const ctx = await prepare(id);
  while (Date.now() < stopAt) {
    const start = process.hrtime.bigint();
    try {
      await once(ctx, id);
      latencies.push(Number(process.hrtime.bigint() - start) / 1e6);
    } catch (e) {
      failed++;
    }
  }
}

(async () => {
  await prepare(0);
  stopAt = Date.now() + DURATION * 1000;
  const started = Date.now();
  await Promise.all(Array.from({ length: CONCURRENCY }, (_, i) => worker(i)));
  const elapsed = (Date.now() - started) / 1000;
  const sorted = latencies.slice().sort((a, b) => a - b);
  const total = ok + failed + rejected;

  console.log(`场景        ${SCENARIO}`);
  console.log(`并发/时长   ${CONCURRENCY} / ${DURATION}s`);
  console.log(`请求数      ${total}（成功 ${ok}，被限流 ${rejected}，失败 ${failed}）`);
  console.log(`RPS         ${(total / elapsed).toFixed(1)}`);
  console.log(`p50/p95/p99 ${pct(sorted, 50).toFixed(1)} / ${pct(sorted, 95).toFixed(1)} / ${pct(sorted, 99).toFixed(1)} ms`);
  process.exit(failed > total * 0.01 ? 1 : 0);
})().catch(e => {
  console.error('执行失败：', e.message);
  process.exit(1);
});

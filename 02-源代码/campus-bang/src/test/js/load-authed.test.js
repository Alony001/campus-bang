'use strict';

/**
 * 已登录压测：先顺序登录拿令牌，再只压业务接口。
 *
 * 为什么不压登录本身：登录有 IP 级保护（同一 IP 连续失败/高频会被临时封），
 * 从单机单 IP 压登录，测到的是保护策略而不是服务能力。
 * 要测登录吞吐，得从多 IP 或多实例打。
 *
 * 用法：
 *   BASE=http://127.0.0.1:8080 USERS=u1,u2,... SCENARIO=post node load-authed.test.js
 *   SCENARIO=post|image|read
 */

const BASE = (process.env.BASE || 'http://127.0.0.1:8080').replace(/\/$/, '');
const USERS = (process.env.USERS || '').split(',').map(s => s.trim()).filter(Boolean);
const PASSWORD = process.env.PASSWORD || 'test123456';
const SCENARIO = process.env.SCENARIO || 'post';
const CONCURRENCY = Number(process.env.CONCURRENCY || 10);
const DURATION = Number(process.env.DURATION || 10);

const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64');

const latencies = [];
let ok = 0, failed = 0, rejected = 0;
let stopAt = 0;

const pct = (s, p) => s.length ? s[Math.min(s.length - 1, Math.ceil(p / 100 * s.length) - 1)] : 0;

async function login(userName) {
  const res = await fetch(BASE + '/api/auth/login', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ userName, password: PASSWORD })
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error(`登录 ${userName} 失败: ${JSON.stringify(body)}`);
  return body.data.token;
}

async function upload(token) {
  const form = new FormData();
  form.append('file', new Blob([PNG], { type: 'image/png' }), 'load.png');
  const res = await fetch(BASE + '/api/upload/image', {
    method: 'POST', headers: { Authorization: token }, body: form
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error('上传失败: ' + JSON.stringify(body));
  return body.data.url;
}

async function worker(ctx, id) {
  while (Date.now() < stopAt) {
    const start = process.hrtime.bigint();
    try {
      if (SCENARIO === 'post') {
        const res = await fetch(BASE + '/api/posts', {
          method: 'POST',
          headers: { Authorization: ctx.token, 'content-type': 'application/json' },
          body: JSON.stringify({
            boardCode: 'trade', title: `压测帖 ${id}-${++ctx.seq}`, content: '压测内容'
          })
        });
        const body = await res.json();
        if (body.code === 0) ok++;
        else if (body.code === 3002) rejected++;
        else failed++;
      } else if (SCENARIO === 'image') {
        const res = await fetch(BASE + ctx.url, { headers: { Authorization: ctx.token } });
        await res.arrayBuffer();
        if (res.ok) ok++; else failed++;
      } else {
        const res = await fetch(BASE + '/api/posts?page=1&size=10');
        await res.arrayBuffer();
        if (res.ok) ok++; else failed++;
      }
      latencies.push(Number(process.hrtime.bigint() - start) / 1e6);
    } catch (e) {
      failed++;
    }
  }
}

(async () => {
  if (!USERS.length) throw new Error('需要 USERS 列表');

  // 顺序登录，避免自己把自己打到 IP 保护上
  const tokens = [];
  for (const u of USERS) {
    tokens.push(await login(u));
    await new Promise(r => setTimeout(r, 120));
  }

  const contexts = [];
  for (let i = 0; i < tokens.length; i++) {
    const token = tokens[i];
    contexts.push({ token, seq: 0, url: SCENARIO === 'image' ? await upload(token) : '' });
  }

  stopAt = Date.now() + DURATION * 1000;
  const started = Date.now();
  await Promise.all(Array.from({ length: CONCURRENCY }, (_, i) => worker(contexts[i % contexts.length], i)));
  const elapsed = (Date.now() - started) / 1000;

  const sorted = latencies.slice().sort((a, b) => a - b);
  const total = ok + failed + rejected;
  console.log(`场景        ${SCENARIO}（已登录，${contexts.length} 个账号轮换）`);
  console.log(`并发/时长   ${CONCURRENCY} / ${DURATION}s`);
  console.log(`请求数      ${total}（成功 ${ok}，被限流 ${rejected}，失败 ${failed}）`);
  console.log(`RPS         ${(total / elapsed).toFixed(1)}`);
  console.log(`p50/p95/p99 ${pct(sorted, 50).toFixed(1)} / ${pct(sorted, 95).toFixed(1)} / ${pct(sorted, 99).toFixed(1)} ms`);
  process.exit(failed > total * 0.01 ? 1 : 0);
})().catch(e => {
  console.error('执行失败：', e.message);
  process.exit(1);
});

'use strict';

/**
 * 轻量压测：测的是「服务能扛多少」，不是「逻辑对不对」。
 *
 * 用法：
 *   BASE=http://127.0.0.1:8080 CONCURRENCY=50 DURATION=20 node load.test.js
 *
 * 输出：总请求数、RPS、p50/p95/p99、错误率。
 * 注意：压测数据要打独立库；对业务库跑会灌大量浏览计数。
 */

const BASE = (process.env.BASE || 'http://127.0.0.1:8080').replace(/\/$/, '');
const CONCURRENCY = Number(process.env.CONCURRENCY || 20);
const DURATION = Number(process.env.DURATION || 10);
const PATH = process.env.PATH_TO_HIT || '/api/posts?page=1&size=10';

const latencies = [];
let ok = 0;
let failed = 0;
let stopAt = 0;

async function worker() {
  while (Date.now() < stopAt) {
    const start = process.hrtime.bigint();
    try {
      const res = await fetch(BASE + PATH);
      await res.arrayBuffer();
      const ms = Number(process.hrtime.bigint() - start) / 1e6;
      latencies.push(ms);
      if (res.ok) ok++; else failed++;
    } catch (e) {
      failed++;
    }
  }
}

function percentile(sorted, p) {
  if (!sorted.length) return 0;
  const idx = Math.min(sorted.length - 1, Math.ceil(p / 100 * sorted.length) - 1);
  return sorted[idx];
}

(async () => {
  // 预热：避免把 JIT 与连接池冷启动算进结果
  await fetch(BASE + PATH).then(r => r.arrayBuffer()).catch(() => {});
  stopAt = Date.now() + DURATION * 1000;
  const started = Date.now();
  await Promise.all(Array.from({ length: CONCURRENCY }, worker));
  const elapsed = (Date.now() - started) / 1000;

  const sorted = latencies.slice().sort((a, b) => a - b);
  const total = ok + failed;
  console.log(`目标        ${BASE}${PATH}`);
  console.log(`并发/时长   ${CONCURRENCY} / ${DURATION}s`);
  console.log(`请求数      ${total}（成功 ${ok}，失败 ${failed}）`);
  console.log(`RPS         ${(total / elapsed).toFixed(1)}`);
  console.log(`p50/p95/p99 ${percentile(sorted, 50).toFixed(1)} / ${percentile(sorted, 95).toFixed(1)} / ${percentile(sorted, 99).toFixed(1)} ms`);
  console.log(`错误率      ${total ? (failed / total * 100).toFixed(2) : 0}%`);
  process.exit(failed > total * 0.01 ? 1 : 0);
})();

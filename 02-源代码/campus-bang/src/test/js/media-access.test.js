'use strict';

/**
 * 上传文件的访问控制回归（真实 HTTP + 真实数据库）。
 *
 * 覆盖：
 *   1. 公开帖配图：游客可读
 *   2. 圈内帖配图：游客、非成员一律 404，成员可读
 *   3. 上传后未发布的图：只有上传者能读（发布页预览要用）
 *   4. Cookie 鉴权：页面里的 <img> 发不出请求头，必须靠登录下发的 Cookie
 *   5. 越权拼接路径：404，不能穿透到别的目录
 *
 * 用法：MEDIA_BASE_URL=http://127.0.0.1:8183 node media-access.test.js
 * 前提：空库导入 database.sql + migration-v6-media-access.sql（种子用户 1/2/3 与组织 2 的成员关系来自 seed）
 */

const assert = require('node:assert/strict');

const BASE = (process.env.MEDIA_BASE_URL || 'http://127.0.0.1:8183').replace(/\/$/, '');
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64'
);

const results = [];
function check(name, ok, detail) {
  results.push({ name, ok, detail });
  console.log(`${ok ? '通过' : '失败'}  ${name}${ok ? '' : ' :: ' + detail}`);
}

async function login(userName) {
  const res = await fetch(BASE + '/api/auth/login', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ userName, password: '123456' })
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error(`登录失败 ${userName}: ${JSON.stringify(body)}`);
  return body.data.token;
}

async function upload(token) {
  const form = new FormData();
  form.append('file', new Blob([PNG], { type: 'image/png' }), 'tiny.png');
  const res = await fetch(BASE + '/api/upload/image', {
    method: 'POST',
    headers: { Authorization: token },
    body: form
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error('上传失败: ' + JSON.stringify(body));
  return body.data.url;
}

async function createPost(token, payload) {
  const res = await fetch(BASE + '/api/posts', {
    method: 'POST',
    headers: { Authorization: token, 'content-type': 'application/json' },
    body: JSON.stringify(payload)
  });
  const body = await res.json();
  if (body.code !== 0) throw new Error('发帖失败: ' + JSON.stringify(body));
  return body.data;
}

/** 模拟浏览器 <img>：不带 Authorization，只带 Cookie */
function imageRequest(path, { token, cookie } = {}) {
  const headers = {};
  if (token) headers.Authorization = token;
  if (cookie) headers.Cookie = 'campus_media=' + cookie;
  return fetch(BASE + path, { headers });
}

(async () => {
  const a = await login('20220101'); // 羽毛球社成员
  const b = await login('20220102'); // 不是羽毛球社成员
  const c = await login('20220103'); // 羽毛球社成员

  // 1. 圈内帖配图
  const orgImage = await upload(a);
  const stamp = Date.now();
  await createPost(a, {
    boardCode: 'trade', title: '圈内配图验收 ' + stamp, content: '仅社团可见的图',
    images: [orgImage], coverImage: orgImage, orgId: 2
  });

  check('圈内帖配图：游客 404', (await imageRequest(orgImage)).status === 404);
  check('圈内帖配图：非成员 404', (await imageRequest(orgImage, { token: b })).status === 404);
  check('圈内帖配图：成员 200', (await imageRequest(orgImage, { token: c })).status === 200);
  check('圈内帖配图：Cookie 鉴权 200', (await imageRequest(orgImage, { cookie: c })).status === 200);
  const ok = await imageRequest(orgImage, { token: c });
  check('圈内帖配图：Content-Type 正确', ok.headers.get('content-type') === 'image/png', ok.headers.get('content-type'));
  check('圈内帖配图：禁止嗅探', ok.headers.get('x-content-type-options') === 'nosniff');

  // 2. 公开帖配图
  const publicImage = await upload(a);
  await createPost(a, {
    boardCode: 'trade', title: '公开配图验收 ' + stamp, content: '所有人可见的图',
    images: [publicImage], coverImage: publicImage
  });
  check('公开帖配图：游客 200', (await imageRequest(publicImage)).status === 200);

  // 3. 已上传未发布：只有上传者能看
  const pending = await upload(a);
  check('未发布配图：本人 200（发布页预览）', (await imageRequest(pending, { token: a })).status === 200);
  check('未发布配图：他人 404', (await imageRequest(pending, { token: b })).status === 404);
  check('未发布配图：游客 404', (await imageRequest(pending)).status === 404);

  // 4. 路径穿越与伪造路径
  check('路径穿越被拒', (await imageRequest('/upload/../../application.yml')).status === 404);
  check('未登记文件 404', (await imageRequest('/upload/202601/notexist.png')).status === 404);

  const failed = results.filter(r => !r.ok);
  console.log(`\n结果：${results.length - failed.length}/${results.length} 通过，${failed.length} 失败`);
  process.exit(failed.length ? 1 : 0);
})().catch(e => {
  console.error('执行失败：', e.message);
  process.exit(1);
});

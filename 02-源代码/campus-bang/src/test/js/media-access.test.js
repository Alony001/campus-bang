'use strict';

/**
 * 上传文件的访问控制回归（真实 HTTP + 真实数据库）。
 *
 * 自带账号：每次运行自己注册「作者 / 成员 / 外人」三个账号并自行加入组织，
 * 不依赖种子账号，也不受其它脚本留下的限流影响 —— 三个脚本可任意顺序连续跑。
 *
 * 覆盖：
 *   1. 公开帖配图：游客可读
 *   2. 圈内帖配图：游客、非成员一律 404，成员可读
 *   3. 上传后未发布的图：只有上传者能读（发布页预览要用）
 *   4. Cookie 鉴权：页面里的 <img> 发不出请求头，必须靠登录下发的 Cookie
 *   5. 越权拼接路径：404，不能穿透到别的目录
 *
 * 用法：MEDIA_BASE_URL=http://127.0.0.1:8080 node media-access.test.js
 */

const BASE = (process.env.MEDIA_BASE_URL || 'http://127.0.0.1:8080').replace(/\/$/, '');
const ORG_ID = Number(process.env.MEDIA_ORG_ID || 2);   // 种子里的「羽毛球社」，自由加入
const PASSWORD = 'test123456';
const STAMP = Date.now().toString().slice(-8);

const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64'
);

const results = [];
function check(name, ok, detail) {
  results.push({ name, ok, detail });
  console.log(`${ok ? '通过' : '失败'}  ${name}${ok ? '' : ' :: ' + detail}`);
}

async function registerAndLogin(prefix, joinOrg) {
  const userName = prefix + STAMP;
  const reg = await fetch(BASE + '/api/auth/register', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ userName, nickName: prefix, password: PASSWORD })
  });
  const regBody = await reg.json();
  if (regBody.code !== 0) throw new Error(`注册 ${userName} 失败: ${JSON.stringify(regBody)}`);

  const login = await fetch(BASE + '/api/auth/login', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ userName, password: PASSWORD })
  });
  const token = (await login.json()).data.token;
  if (!token) throw new Error('登录失败 ' + userName);

  if (joinOrg) {
    const join = await fetch(`${BASE}/api/orgs/${ORG_ID}/join`, {
      method: 'POST', headers: { Authorization: token }
    });
    const jb = await join.json();
    if (jb.code !== 0) throw new Error(`加入组织失败: ${JSON.stringify(jb)}`);
  }
  return token;
}

async function upload(token) {
  const form = new FormData();
  form.append('file', new Blob([PNG], { type: 'image/png' }), 'tiny.png');
  const res = await fetch(BASE + '/api/upload/image', {
    method: 'POST', headers: { Authorization: token }, body: form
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
  // 作者与成员都加入组织；外人只注册不加入
  const author = await registerAndLogin('mdauth', true);
  const member = await registerAndLogin('mdmemb', true);
  const outsider = await registerAndLogin('mdout', false);

  // 1. 圈内帖配图
  const orgImage = await upload(author);
  await createPost(author, {
    boardCode: 'trade', title: '圈内配图验收 ' + STAMP, content: '仅社团可见的图',
    images: [orgImage], coverImage: orgImage, orgId: ORG_ID
  });

  check('圈内帖配图：游客 404', (await imageRequest(orgImage)).status === 404);
  check('圈内帖配图：非成员 404', (await imageRequest(orgImage, { token: outsider })).status === 404);
  check('圈内帖配图：成员 200', (await imageRequest(orgImage, { token: member })).status === 200);
  check('圈内帖配图：Cookie 鉴权 200', (await imageRequest(orgImage, { cookie: member })).status === 200);
  const ok = await imageRequest(orgImage, { token: member });
  check('圈内帖配图：Content-Type 正确', ok.headers.get('content-type') === 'image/png',
    ok.headers.get('content-type'));
  check('圈内帖配图：禁止嗅探', ok.headers.get('x-content-type-options') === 'nosniff',
    ok.headers.get('x-content-type-options'));

  // 2. 公开帖配图
  const publicImage = await upload(author);
  await createPost(author, {
    boardCode: 'trade', title: '公开配图验收 ' + STAMP, content: '所有人可见的图',
    images: [publicImage], coverImage: publicImage
  });
  check('公开帖配图：游客 200', (await imageRequest(publicImage)).status === 200);

  // 3. 已上传未发布：只有上传者能看
  const pending = await upload(author);
  check('未发布配图：本人 200（发布页预览）', (await imageRequest(pending, { token: author })).status === 200);
  check('未发布配图：他人 404', (await imageRequest(pending, { token: outsider })).status === 404);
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

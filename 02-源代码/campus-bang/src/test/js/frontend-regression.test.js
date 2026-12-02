'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const staticDir = path.resolve(__dirname, '../../main/resources/static');
const appSource = fs.readFileSync(path.join(staticDir, 'assets/app.js'), 'utf8');
const tests = [];
function test(name, run) { tests.push({ name, run }); }

function inlineScripts(html) {
  return [...html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script>/gi)]
    .filter(match => !/\bsrc\s*=/i.test(match[1])).map(match => match[2]);
}

function decodeEntities(value) {
  return value.replace(/&(amp|lt|gt|quot|#39);/g,
    (_, entity) => ({ amp: '&', lt: '<', gt: '>', quot: '"', '#39': "'" }[entity]));
}

function checkHandlers(html, filename) {
  for (const match of html.matchAll(/\bon\w+\s*=\s*("([^"]*)"|'([^']*)')/gi)) {
    new vm.Script(`(function(event) { ${decodeEntities(match[2] ?? match[3])}\n})`, { filename });
  }
}

function createContext({ search = '', pathname = '/post.html', user = null } = {}) {
  const storage = new Map();
  if (user) {
    storage.set('campus_token', 'test-token');
    storage.set('campus_user', JSON.stringify(user));
  }
  const elements = new Map();
  function element(id) {
    if (!elements.has(id)) {
      const el = {
        innerHTML: '', textContent: '', value: '', style: {}, listeners: {},
        classList: { add() {}, remove() {}, toggle() {} },
        addEventListener(type, callback) {
          (this.listeners[type] ||= []).push(callback);
        },
        contains(target) { return target.owner === this; },
        focus() { this.focused = true; },
        remove() { this.removed = true; }
      };
      elements.set(id, el);
    }
    return elements.get(id);
  }
  const context = vm.createContext({
    URLSearchParams, console, matchMedia: () => ({ matches: false }),
    location: { search, pathname, href: '' },
    history: { replaceState() {} },
    window: {
      innerHeight: 800, scrollY: 0, _loading: false,
      listeners: {},
      addEventListener(type, callback) { (this.listeners[type] ||= []).push(callback); }
    },
    localStorage: {
      getItem: key => storage.get(key) ?? null,
      setItem: (key, value) => storage.set(key, value),
      removeItem: key => storage.delete(key)
    },
    document: {
      getElementById: element,
      querySelector: () => null,
      querySelectorAll: () => [],
      createElement: () => element('created'),
      body: { appendChild() {}, offsetHeight: 1000 }
    },
    prompt: () => null,
    confirm: () => false
  });
  new vm.Script(appSource, { filename: 'assets/app.js' }).runInContext(context);
  context.api = () => new Promise(() => {});
  context.toast = () => {};
  return { context, element };
}

function loadPage(filename, options) {
  const page = createContext(options);
  const html = fs.readFileSync(path.join(staticDir, filename), 'utf8');
  for (const script of inlineScripts(html)) {
    new vm.Script(script, { filename }).runInContext(page.context);
  }
  return page;
}

function fixturePost(boardCode = 'lost') {
  return {
    id: 7, userId: 1, boardCode, status: 1, title: '测试标题', content: '测试正文',
    nickName: '测试同学', parsedTags: '{}'
  };
}

function fixtureComment(id, parentId = null, nickName = '测试同学') {
  return { id, parentId, nickName, userId: 1, content: `评论-${id}` };
}

function renderPost(page, post, comments = []) {
  page.context.fixture = { post, comments };
  vm.runInContext('post = fixture.post; comments = fixture.comments; render();', page.context);
  return page.element('detail').innerHTML;
}

function renderMine(page, posts) {
  page.context.fixture = posts;
  vm.runInContext('state.items = fixture; state.total = fixture.length; render();', page.context);
  return page.element('list').innerHTML;
}

const owner = { userId: 1, nickName: '测试同学' };
const attack = '<img src=x onerror="alert(1)">&\'测试';

test('板块名称仅查自有属性，未知名称及原型键安全回退', () => {
  const { context } = createContext();
  assert.equal(context.boardLabel('lost'), '失物');
  assert.equal(context.boardLabel('news'), '通知');
  for (const key of ['__proto__', 'constructor', 'toString', 'hasOwnProperty', attack]) {
    assert.equal(context.boardLabel(key), key);
    assert.equal(typeof context.boardLabel(key), 'string');
  }
  assert.equal(context.esc(context.boardLabel(null)), '');
});

test('广场卡片转义板块标签', () => {
  const { context } = createContext();
  const html = context.postCard(fixturePost(attack));
  assert.ok(html.includes(`<span class="tag">${context.esc(attack)}</span>`));
  assert.ok(!html.includes('<img src=x'));
  for (const key of ['__proto__', 'constructor', 'toString']) {
    assert.ok(context.postCard(fixturePost(key)).includes(`<span class="tag">${key}</span>`));
  }
  checkHandlers(html, '广场生成事件');
});

test('我的列表转义板块标签并保留原型键文本', () => {
  const page = loadPage('mine.html', { user: owner });
  const html = renderMine(page, [fixturePost(attack), fixturePost('toString')]);
  assert.ok(html.includes(`<span class="tag">${page.context.esc(attack)}</span>`));
  assert.ok(html.includes('<span class="tag">toString</span>'));
  assert.ok(!html.includes('<img src=x'));
  checkHandlers(html, '我的生成事件');
});

test('详情转义板块名称、评论内容和昵称', () => {
  const page = loadPage('post.html', { user: owner });
  const comment = fixtureComment(1, null, attack);
  comment.content = attack;
  const html = renderPost(page, fixturePost(attack), [comment]);
  assert.ok(html.includes(`<span class="tag">${page.context.esc(attack)}</span>`));
  assert.ok(html.includes(`<div class="ctext">${page.context.esc(attack)}</div>`));
  assert.ok(!html.includes('<img src=x'));
  assert.ok(renderPost(page, fixturePost('__proto__')).includes('<span class="tag">__proto__</span>'));
});

test('带引号昵称不进入内联事件，委托事件按 ID 查原始昵称', () => {
  const nick = `O'Reilly \\ "双引号" </span><img src=x onerror='alert(1)'>`;
  const page = loadPage('post.html', { user: owner });
  const html = renderPost(page, fixturePost(), [fixtureComment(11, null, nick)]);
  assert.ok(html.includes('data-comment-action="reply" data-comment-id="11"'));
  assert.ok(!html.includes('onclick="startReply('));
  const handlerAttributes = [...html.matchAll(/\bon\w+\s*=\s*"([^"]*)"/gi)].map(m => decodeEntities(m[1]));
  assert.ok(handlerAttributes.every(value => !value.includes(nick) && !value.includes('O\'Reilly')));
  checkHandlers(html, '带引号昵称的生成事件');
  const detail = page.element('detail');
  assert.equal(detail.listeners.click.length, 1);
  const action = { owner: detail, dataset: { commentAction: 'reply', commentId: '11' } };
  detail.listeners.click[0]({ target: { closest: () => action } });
  assert.equal(page.element('cmt-input').placeholder, `回复 ${nick}…`);
  assert.equal(page.element('cmt-input').focused, true);
  assert.equal(vm.runInContext('replyTo.id', page.context), 11);
  assert.equal(vm.runInContext('replyTo.nick', page.context), nick);
  renderPost(page, fixturePost(), [fixtureComment(11, null, nick)]);
  assert.equal(detail.listeners.click.length, 1);
});

test('评论委托的编辑和删除继续使用评论 ID，未知 ID 不执行', () => {
  const page = loadPage('post.html', { user: owner });
  renderPost(page, fixturePost(), [fixtureComment(11), fixtureComment(12, 11)]);
  const calls = [];
  page.context.editComment = id => calls.push(['edit', id]);
  page.context.delComment = id => calls.push(['delete', id]);
  const detail = page.element('detail');
  for (const [commentAction, commentId] of [['edit', '12'], ['delete', '11'], ['reply', '999']]) {
    const action = { owner: detail, dataset: { commentAction, commentId } };
    detail.listeners.click[0]({ target: { closest: () => action } });
  }
  assert.deepEqual(calls, [['edit', 12], ['delete', 11]]);
  assert.equal(vm.runInContext('replyTo', page.context), null);
  detail.listeners.click[0]({ target: { closest: () => null } });
});

test('空昵称回退为同学，未登录回复仅跳转站内登录页', () => {
  const page = loadPage('post.html', { user: owner });
  renderPost(page, fixturePost(), [fixtureComment(1, null, '')]);
  page.context.startReply(1);
  assert.equal(page.element('cmt-input').placeholder, '回复 同学…');
  const guest = loadPage('post.html', { search: '?id=7' });
  guest.context.startReply(1);
  assert.equal(guest.context.location.href, 'login.html?next=post.html%3Fid%3D7');
});

test('父评论删除后孤儿成为根，保留其全部后代', () => {
  const page = loadPage('post.html', { user: owner });
  const list = [fixtureComment(2, 1), fixtureComment(3, 2), fixtureComment(4, 3), fixtureComment(5)];
  const threads = page.context.commentThreads(list);
  assert.deepEqual(Array.from(threads, t => t.root.id), [2, 5]);
  assert.deepEqual(Array.from(threads[0].replies, c => c.id), [3, 4]);
  const html = renderPost(page, fixturePost(), list);
  for (const c of list) assert.equal(html.split(`<div class="ctext">评论-${c.id}</div>`).length - 1, 1);
  assert.equal((html.match(/class="cmt"/g) || []).length, 2);
  assert.equal((html.match(/class="cmt child"/g) || []).length, 2);
  assert.equal(page.context.commentThreads([]).length, 0);
});

test('多级回复完整、稳定且仅出现一次，不改变输入数据', () => {
  const page = loadPage('post.html', { user: owner });
  const list = [fixtureComment(4, 2), fixtureComment(1), fixtureComment(2, 1), fixtureComment(3, 1), fixtureComment(5, 4)];
  const before = JSON.stringify(list);
  const threads = page.context.commentThreads(list);
  assert.equal(threads.length, 1);
  assert.equal(threads[0].root.id, 1);
  assert.deepEqual(Array.from(threads[0].replies, c => c.id), [2, 4, 5, 3]);
  const html = renderPost(page, fixturePost(), list);
  for (const c of list) assert.equal(html.split(`<div class="ctext">评论-${c.id}</div>`).length - 1, 1);
  assert.equal((html.match(/class="cmt child"/g) || []).length, 4);
  assert.equal(JSON.stringify(list), before);
});

test('自环和多节点循环不导致无限递归或评论失踪', () => {
  const page = loadPage('post.html', { user: owner });
  const list = [fixtureComment(1, 1), fixtureComment(2, 3), fixtureComment(3, 2), fixtureComment(4, 3)];
  const threads = page.context.commentThreads(list);
  const ids = Array.from(threads).flatMap(t => [t.root.id, ...Array.from(t.replies, c => c.id)]);
  assert.deepEqual(ids.slice().sort((a, b) => a - b), [1, 2, 3, 4]);
  assert.equal(new Set(ids).size, list.length);
  const html = renderPost(page, fixturePost(), list);
  for (const c of list) assert.equal(html.split(`<div class="ctext">评论-${c.id}</div>`).length - 1, 1);
});

test('两万层评论链使用迭代遍历，不溢出调用栈', () => {
  const { context } = loadPage('post.html');
  const list = Array.from({ length: 20000 }, (_, i) => fixtureComment(i + 1, i || null));
  const threads = context.commentThreads(list);
  assert.equal(threads.length, 1);
  assert.equal(threads[0].replies.length, 19999);
  assert.equal(threads[0].replies[19998].id, 20000);
});

test('资讯在详情及我的列表无已解决按钮，其他板块保持按钮', () => {
  const postPage = loadPage('post.html', { user: owner });
  const newsHtml = renderPost(postPage, fixturePost('news'));
  assert.ok(!newsHtml.includes('标记已解决'));
  assert.ok(newsHtml.includes('取消这件事') && newsHtml.includes('删掉'));
  assert.ok(renderPost(postPage, fixturePost('lost')).includes('标记已解决'));
  const minePage = loadPage('mine.html', { user: owner });
  assert.ok(!renderMine(minePage, [fixturePost('news')]).includes('标记已解决'));
  assert.ok(renderMine(minePage, [fixturePost('news')]).includes('取消'));
  assert.ok(renderMine(minePage, [fixturePost('trade')]).includes('标记已解决'));
});

test('登录回跳只接受相对 HTML 路径及查询/片段，拒绝外站与绕过', () => {
  const { context } = loadPage('login.html');
  const accepted = ['mine.html', 'post.html?id=7', 'chat.html?id=1&peer=%E5%90%8C%E5%AD%A6', 'pages/post.html?id=2#reply', 'post.html?next=https://example.invalid'];
  for (const value of accepted) assert.equal(context.safeNext(value), value);
  const rejected = [
    null, undefined, '', 'https://example.invalid/evil.html', 'http://example.invalid/a.html',
    '//example.invalid/a.html', '///example.invalid/a.html', '/mine.html',
    'javascript:alert(1)', 'data:text/html,test', '\\example.invalid\\a.html',
    '/\\example.invalid/a.html', ' https://example.invalid/a.html', 'mine.html\n',
    'mine.html?x=\rtest', 'mine.html?x=\u0000', 'mine.html?x=\\test', '../mine.html',
    './mine.html', '%2f%2fexample.invalid/a.html', '%6aavascript:alert(1)',
    'mine.html/../a', 'mine.html.evil', 'mine.htm', 'pages//mine.html'
  ];
  for (const value of rejected) assert.equal(context.safeNext(value), 'index.html', String(value));
  assert.equal(vm.runInContext('next', context), 'index.html');
});

test('已有登录、登录成功及注册成功都使用校验后的回跳地址', async () => {
  for (const nextValue of ['post.html?id=7', '//example.invalid/a.html', 'javascript:alert(1)']) {
    const expected = nextValue === 'post.html?id=7' ? nextValue : 'index.html';
    const search = '?next=' + encodeURIComponent(nextValue);
    const signedIn = loadPage('login.html', { search, user: owner });
    assert.equal(signedIn.context.location.href, expected);
    for (const operation of ['doLogin', 'doRegister']) {
      const page = loadPage('login.html', { search });
      for (const id of ['l-user', 'l-pwd', 'r-user', 'r-nick', 'r-pwd']) page.element(id).value = 'test-value';
      page.context.api = async () => ({ token: 'test-token', userId: 1, userName: 'test-user', nickName: '测试同学', role: 0 });
      await page.context[operation]();
      assert.equal(page.context.location.href, expected);
    }
  }
});

test('内部登录入口生成可接受的相对回跳，保留查询参数', () => {
  const page = loadPage('login.html');
  for (const pathname of ['/mine.html', '/campus/mine.html']) {
    page.context.location.pathname = pathname;
    page.context.location.search = '?status=1';
    assert.equal(page.context.requireLogin(), false);
    const query = page.context.location.href.split('?')[1];
    const next = new URLSearchParams(query).get('next');
    assert.equal(next, 'mine.html?status=1');
    assert.equal(page.context.safeNext(next), next);
  }
});

test('搜索页板块、分类、排序都进服务端参数', () => {
  const page = loadPage('search.html');
  vm.runInContext(
    'state.kw="教材"; state.board="trade"; state.category="textbook"; state.sort="deadline";',
    page.context);
  const q = new URLSearchParams(vm.runInContext('buildQuery()', page.context));
  assert.equal(q.get('keyword'), '教材');
  assert.equal(q.get('board'), 'trade');
  assert.equal(q.get('category'), 'textbook');
  assert.equal(q.get('sort'), 'deadline');

  vm.runInContext('state.sort="new";', page.context);
  assert.equal(new URLSearchParams(vm.runInContext('buildQuery()', page.context)).get('sort'), null);
});

test('只选板块不填关键词也能搜', () => {
  const page = loadPage('search.html');
  vm.runInContext('state.kw=""; state.board="lost";', page.context);
  assert.equal(vm.runInContext('hasFilter()', page.context), true);
  vm.runInContext('state.board="";', page.context);
  assert.equal(vm.runInContext('hasFilter()', page.context), false);
});

test('设置页渲染资料字段并转义昵称', async () => {
  const page = loadPage('settings.html', { user: owner });
  const evil = '<img src=x onerror="alert(1)">';
  page.context.api = async () => ({
    nickName: evil, campusDept: '计算机学院', grade: 2022,
    bio: '简介', smartAssist: 1, avatar: null
  });
  await page.context.load();
  const html = page.element('form').innerHTML;
  assert.ok(html.includes('&lt;img src=x'));
  assert.ok(!html.includes('<img src=x'));
  assert.ok(html.includes('value="计算机学院"'));
  assert.ok(html.includes('value="2022"'));
  assert.ok(html.includes('checked'), '智能辅助默认开应勾选');
});

test('全部 HTML 内联脚本及静态事件处理器通过 JS 语法检查', () => {
  const files = fs.readdirSync(staticDir).filter(file => file.endsWith('.html')).sort();
  let scriptCount = 0;
  for (const file of files) {
    const html = fs.readFileSync(path.join(staticDir, file), 'utf8');
    const scripts = inlineScripts(html);
    assert.ok(scripts.length > 0, file);
    for (const script of scripts) {
      new vm.Script(script, { filename: file });
      scriptCount++;
    }
    checkHandlers(html.replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, ''), file);
  }
  new vm.Script(appSource, { filename: 'assets/app.js' });
  console.log(`语法检查：${files.length} 个 HTML，${scriptCount} 段内联脚本，assets/app.js 及静态事件处理器通过`);
});

/* ---------------- D4 / D7 / D8 新增：图表与商业位 ---------------- */

const chartSource = fs.readFileSync(path.join(staticDir, 'assets/chart.js'), 'utf8');

function createChartContext() {
  const context = vm.createContext({ console, Date, Math, JSON, String, Number, Array, Object });
  new vm.Script(appSource, { filename: 'assets/app.js' }).runInContext(context);
  new vm.Script(chartSource, { filename: 'assets/chart.js' }).runInContext(context);
  return context;
}

test('图表不引第三方库，坐标轴上限取整不出现 137 这种刻度', () => {
  const c = createChartContext();
  assert.equal(c.niceMax(0), 1);
  assert.equal(c.niceMax(1), 1);
  assert.equal(c.niceMax(137), 200);
  assert.equal(c.niceMax(6), 10);
  assert.equal(c.niceMax(42), 50);
});

test('折线图空数据走空态，不渲染空白坐标轴', () => {
  const c = createChartContext();
  assert.ok(c.svgLine({ labels: [], series: [] }).includes('chart-empty'));
  assert.ok(c.svgLine({ labels: ['1'], series: [] }).includes('chart-empty'));
});

test('折线图按数据生成折线与图例，x 轴标签自动抽稀', () => {
  const c = createChartContext();
  const labels = Array.from({ length: 30 }, (_, i) => 'd' + i);
  const svg = c.svgLine({
    labels,
    series: [{ name: '发帖', values: labels.map((_, i) => i) }, { name: '办结', values: labels.map(() => 0) }]
  });
  assert.ok(svg.includes('<polyline'));
  assert.ok(svg.includes('发帖') && svg.includes('办结'));
  // 30 个标签最多显示 6 个 + 末位
  const drawn = (svg.match(/<text/g) || []).length;
  assert.ok(drawn < 30, '标签必须抽稀，否则会挤成一团');
});

test('折线图标签经过 HTML 转义', () => {
  const c = createChartContext();
  const svg = c.svgLine({ labels: ['<img src=x onerror="alert(1)">'], series: [{ name: 'a', values: [1] }] });
  assert.ok(!svg.includes('<img src=x'));
  assert.ok(svg.includes('&lt;img'));
});

test('环形图按比例绘制，0/0 不出现 NaN', () => {
  const c = createChartContext();
  assert.ok(c.svgDonut({ value: 50, total: 100, label: '办结率' }).includes('50%'));
  const empty = c.svgDonut({ value: 0, total: 0, label: '办结率' });
  assert.ok(empty.includes('0%'));
  assert.ok(!empty.includes('NaN'));
});

test('漏斗与条形图输出数值与占比，空数据给空态', () => {
  const c = createChartContext();
  const funnel = c.svgFunnel({
    steps: [
      { label: '发帖', value: 10, rate: 1 },
      { label: '有人回复', value: 4, rate: 0.4 }
    ]
  });
  assert.ok(funnel.includes('有人回复') && funnel.includes('40%'));
  assert.ok(c.svgFunnel({ steps: [] }).includes('chart-empty'));
  assert.ok(c.svgBars({ items: [{ label: '二手', value: 3, sub: '看 3' }] }).includes('二手'));
  assert.ok(c.svgBars({ items: [] }).includes('chart-empty'));
});

test('热力图铺满 7×24 个格子且带可读提示', () => {
  const c = createChartContext();
  const svg = c.svgHeatmap({ cells: [{ dow: 3, hour: 10, count: 5 }] });
  assert.equal((svg.match(/<rect/g) || []).length, 168);
  assert.ok(svg.includes('周三 10时：5'));
});

test('活跃日历按周对齐，日期补零', () => {
  const c = createChartContext();
  assert.equal(c.fmtDate(new Date(2026, 0, 5)), '2026-01-05');
  const svg = c.svgCalendar({ days: [{ date: c.fmtDate(new Date()), count: 3 }], weeks: 4 });
  assert.equal((svg.match(/<rect/g) || []).length, 28);
});

test('商业位卡片必须标「推广」且转义素材文案', () => {
  const { context } = createContext();
  const evil = '<img src=x onerror="alert(1)">';
  const html = context.adCard({ id: 1, title: evil, subtitle: evil, advertiser: evil, linkUrl: 'https://x' });
  assert.ok(html.includes('推广'), '不允许伪装成帖子');
  assert.ok(!html.includes('<img src=x'));
  assert.ok(html.includes('&lt;img'));
});

test('移动端商业位关闭后 24 小时内不再出现', () => {
  const { context } = createContext();
  const ad = { id: 2, title: '校园市集', linkUrl: 'https://x' };
  assert.ok(context.adMobileBar(ad).includes('校园市集'));
  context.hideAdBar();
  assert.equal(context.adMobileBar(ad), '');
  assert.equal(context.adMobileBar(null), '');
});

test('举报理由与后端白名单一致，不多不少', () => {
  const { context } = createContext();
  // const 声明的顶层绑定不在 context 对象上，只能进沙箱里取
  const codes = JSON.parse(
    vm.runInContext('JSON.stringify(REPORT_REASONS.map(r => r[0]).sort())', context));
  assert.deepEqual(codes, ['abuse', 'fraud', 'illegal', 'other', 'porn', 'spam']);
});

test('底部导航含工具入口，且只高亮当前页', () => {
  const { context } = createContext();
  const html = context.renderTab('tools');
  assert.ok(html.includes('tools.html') && html.includes('工具'));
  assert.equal((html.match(/class="item on"/g) || []).length, 1);
  assert.ok(html.includes('class="item on" onclick="location.href=\'tools.html\'"'));
});

/* ---------------- 组队报名 / 通知 / 查询解析（2026-12-01 晚） ---------------- */

function renderPostWith(page, extra) {
  page.context.fixture = extra;
  vm.runInContext(
    'post = fixture.post; comments = fixture.comments || []; '
    + 'joins = fixture.joins || []; similar = fixture.similar || []; render();',
    page.context);
  return page.element('detail').innerHTML;
}

test('组队报名按钮按身份、名额与报名状态变化', () => {
  const page = loadPage('post.html', { user: owner });
  const base = { ...fixturePost('team'), capacity: 4, joinedCount: 2, userId: 9 };

  let html = renderPostWith(page, { post: base });
  assert.ok(html.includes('我要报名'), '别人发的、还有名额时应显示报名按钮');
  assert.ok(html.includes('报名 · 2/4'));
  assert.ok(html.includes('还没人报名'));

  html = renderPostWith(page, { post: { ...base, joinedCount: 4 } });
  assert.ok(html.includes('名额满了'));
  assert.ok(!html.includes('我要报名'));

  html = renderPostWith(page, {
    post: base, joins: [{ userId: 1, nickName: '测试同学' }]
  });
  assert.ok(html.includes('取消报名'), '已报名的人应看到取消');
  assert.ok(!html.includes('我要报名'));

  html = renderPostWith(page, { post: { ...base, userId: 1 } });
  assert.ok(html.includes('你发起的组队'), '作者看不到报名按钮');

  html = renderPostWith(page, { post: { ...fixturePost('trade'), capacity: null } });
  assert.ok(!html.includes('报名 ·'), '非组队帖不应出现报名区');
  checkHandlers(html, '报名区生成事件');
});

test('相似帖只渲染标题与昵称且转义', () => {
  const page = loadPage('post.html', { user: owner });
  const html = renderPostWith(page, {
    post: fixturePost('lost'),
    similar: [{ id: 2, title: attack, nickName: attack }]
  });
  assert.ok(html.includes('可能相关'));
  assert.ok(!html.includes('<img src=x'));
  assert.ok(html.includes(page.context.esc(attack)));
  assert.ok(!renderPostWith(page, { post: fixturePost('lost'), similar: [] }).includes('可能相关'));
});

test('搜索页把价格上限带进服务端参数，并能清除', () => {
  const page = loadPage('search.html');
  vm.runInContext('state.kw="教材"; state.maxPrice=30;', page.context);
  const q = new URLSearchParams(vm.runInContext('buildQuery()', page.context));
  assert.equal(q.get('maxPrice'), '30');
  assert.equal(q.get('keyword'), '教材');

  vm.runInContext('state.maxPrice=null;', page.context);
  assert.equal(new URLSearchParams(vm.runInContext('buildQuery()', page.context)).get('maxPrice'), null);
});

test('查询解析的建议要点一下才生效，不自动套用', () => {
  const page = loadPage('search.html');
  page.context.fixture = { keyword: '教材', maxPrice: 30, location: '南区' };
  vm.runInContext('suggestion = fixture; renderSug();', page.context);
  const html = page.element('sug').innerHTML;
  assert.ok(html.includes('价格 ≤ 30 元'));
  assert.ok(html.includes('南区'));
  assert.ok(html.includes('用这个条件'));
  // 只是建议，state 没变
  assert.equal(vm.runInContext('state.maxPrice', page.context), null);

  vm.runInContext('applySug();', page.context);
  assert.equal(vm.runInContext('state.maxPrice', page.context), 30);
  assert.ok(page.element('sug').innerHTML.includes('✕'), '生效后应能清除');
});

test('消息页把通知未读数显示在页内 Tab 上', () => {
  const page = loadPage('inbox.html', { user: owner });
  vm.runInContext("state.unreadNotices = 3; state.tab = 'notice'; renderTabs();", page.context);
  const html = page.element('tabs').innerHTML;
  assert.ok(html.includes('聊天'));
  assert.ok(html.includes('通知 · 3'));
  // 「全部已读」只在通知页出现，聊天页不显示
  assert.ok(page.element('acts').innerHTML.includes('全部已读'));

  vm.runInContext("state.unreadNotices = 0; state.tab = 'chat'; renderTabs();", page.context);
  assert.ok(page.element('tabs').innerHTML.includes('通知'));
  assert.ok(!page.element('tabs').innerHTML.includes('通知 · 0'));
  assert.equal(page.element('acts').innerHTML, '');
});

/* ---------------- 主页 / 关系页（2026-12-01 深夜） ---------------- */

function renderProfile(page, profile) {
  page.context.fixture = profile;
  vm.runInContext('profile = fixture; posts = []; document.getElementById("body").innerHTML = render();',
    page.context);
  return page.element('body').innerHTML;
}

test('主页按关注与好友状态给出不同按钮', () => {
  const page = loadPage('user.html', { search: '?id=9', user: owner });
  const base = { nickName: '同学', doneCount: 2, followingCount: 1, followerCount: 3, self: false };

  let html = renderProfile(page, { ...base, following: false, contactStatus: null });
  assert.ok(html.includes('关注') && html.includes('加好友'));
  assert.ok(!html.includes('已关注'));

  html = renderProfile(page, { ...base, following: true, contactStatus: 0 });
  assert.ok(html.includes('已关注') && html.includes('等对方通过'));

  html = renderProfile(page, { ...base, following: true, contactStatus: 1 });
  assert.ok(html.includes('已是好友'));

  html = renderProfile(page, { ...base, following: false, contactStatus: 2 });
  assert.ok(html.includes('处理好友申请'));

  html = renderProfile(page, { ...base, self: true, following: false, contactStatus: null });
  assert.ok(html.includes('编辑资料') && !html.includes('加好友'), '自己的主页不显示加好友');
});

test('主页转义昵称与简介，不渲染原始标签', () => {
  const page = loadPage('user.html', { search: '?id=9', user: owner });
  const html = renderProfile(page, {
    nickName: attack, bio: attack, doneCount: 0, followingCount: 0, followerCount: 0,
    self: false, following: false, contactStatus: null
  });
  assert.ok(!html.includes('<img src=x'));
  assert.ok(html.includes(page.context.esc(attack)));
  checkHandlers(html, '主页生成事件');
});

test('关系页把待处理的好友申请数带在通讯录 Tab 上', () => {
  const page = loadPage('relations.html', { user: owner });
  vm.runInContext('state.requests = 2; state.tab = "contacts"; renderTabs();', page.context);
  const html = page.element('tabs').innerHTML;
  assert.ok(html.includes('关注') && html.includes('粉丝'));
  assert.ok(html.includes('通讯录 · 2'));

  vm.runInContext('state.requests = 0; renderTabs();', page.context);
  assert.ok(page.element('tabs').innerHTML.includes('通讯录'));
  assert.ok(!page.element('tabs').innerHTML.includes('通讯录 · 0'));
});


(async () => {
  for (const { name, run } of tests) {
    await run();
    console.log(`通过：${name}`);
  }
  console.log(`前端回归全部通过：${tests.length} 项，无网络、浏览器或数据库访问`);
})().catch(error => {
  console.error(error);
  process.exitCode = 1;
});

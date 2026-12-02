/* 校园帮 · 前端公共脚本
 *
 * 约定：所有页面共用这一份。结构相关的 HTML 由 renderTop / renderTab / postCard 生成，
 * 样式全部走 app.css 的 token，不在 JS 里写死颜色。
 */

const TOKEN_KEY = 'campus_token';
const USER_KEY = 'campus_user';
const THEME_KEY = 'campus_theme';

const BOARD_NAME = { lost: '失物', trade: '二手', team: '组队', course: '问答', news: '通知' };
function boardLabel(code) {
  return Object.prototype.hasOwnProperty.call(BOARD_NAME, code) ? BOARD_NAME[code] : code;
}
const STATUS_TEXT = { 1: '还在', 2: '已解决', 3: '已取消', 4: '过期了' };
const STATUS_CLASS = { 1: 'b-live', 2: 'b-done', 3: 'b-off', 4: 'b-exp' };

/* ---------------- 前端错误上报 ----------------
 * 只报摘要（消息、文件、栈的前 300 字），不报页面内容与用户输入。
 * 未登录也上报：脚本错误往往发生在登录之前。
 */
function reportClientError(message, source, stack) {
  try {
    const body = JSON.stringify({
      message: String(message || '').slice(0, 300),
      source: String(source || location.pathname).slice(0, 300),
      page: location.pathname,
      stack: String(stack || '').slice(0, 300)
    });
    fetch('/api/ops/client-errors', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body, keepalive: true
    }).catch(() => {});
  } catch (e) { /* 上报失败不能再抛错 */ }
}
if (typeof window !== 'undefined' && window.addEventListener) {
  window.addEventListener('error', e => reportClientError(e.message, e.filename, e.error && e.error.stack));
  window.addEventListener('unhandledrejection', e => {
    const r = e.reason;
    reportClientError('unhandledrejection: ' + ((r && r.message) || r), '', r && r.stack);
  });
}
/* ---------------- 主题 ----------------
 * 只切 data-theme，不动结构；亮暗两套 token 在 app.css 里。
 * 默认跟随系统，用户手动切过就以用户为准（存 localStorage）。
 */
function currentTheme() {
  // 分享链接可以带 ?theme=dark 直接指定，方便截图与演示
  try {
    const q = new URLSearchParams(location.search).get('theme');
    if (q === 'dark' || q === 'light') return q;
  } catch (e) { /* ignore */ }
  try {
    const saved = localStorage.getItem(THEME_KEY);
    if (saved === 'dark' || saved === 'light') return saved;
  } catch (e) { /* 隐私模式下 localStorage 可能不可用 */ }
  try {
    if (typeof window !== 'undefined' && window.matchMedia
        && window.matchMedia('(prefers-color-scheme: dark)').matches) {
      return 'dark';
    }
  } catch (e) { /* ignore */ }
  return 'light';
}

function applyTheme(theme) {
  try {
    if (typeof document !== 'undefined' && document.documentElement
        && document.documentElement.setAttribute) {
      document.documentElement.setAttribute('data-theme', theme);
    }
  } catch (e) { /* 测试环境没有 documentElement */ }
}

function toggleTheme() {
  const next = currentTheme() === 'dark' ? 'light' : 'dark';
  try { localStorage.setItem(THEME_KEY, next); } catch (e) { /* ignore */ }
  applyTheme(next);
  const btn = document.getElementById('themeBtn');
  if (btn) btn.textContent = next === 'dark' ? '☀' : '☾';
  toast(next === 'dark' ? '已切到夜间' : '已切到日间');
}

applyTheme(currentTheme());

/* ---------------- 会话 ---------------- */
function token() { return localStorage.getItem(TOKEN_KEY) || ''; }
function currentUser() {
  try { return JSON.parse(localStorage.getItem(USER_KEY) || 'null'); } catch (e) { return null; }
}
function setSession(t, u) {
  localStorage.setItem(TOKEN_KEY, t);
  localStorage.setItem(USER_KEY, JSON.stringify(u));
}
function clearSession() {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
}

/** 统一请求：自动带 token，401 清会话并跳登录 */
async function api(path, options = {}) {
  const headers = Object.assign({ 'Content-Type': 'application/json' }, options.headers || {});
  if (token()) headers['Authorization'] = token();

  let res;
  try {
    res = await fetch(path, Object.assign({}, options, { headers }));
  } catch (e) {
    throw new Error('网络不通，检查一下服务是否还开着');
  }

  let body = null;
  try { body = await res.json(); } catch (e) { /* 非 JSON */ }

  if (res.status === 401) {
    clearSession();
    throw new Error('登录过期了，重新登一下');
  }
  if (!body) throw new Error('服务返回异常（HTTP ' + res.status + '）');
  if (body.code !== 0) throw new Error(body.message || ('出错了（' + body.code + '）'));
  return body.data;
}

/** 未登录就带去登录页，登录后跳回来 */
function requireLogin() {
  if (!token()) {
    location.href = 'login.html?next=' + encodeURIComponent(location.pathname.split('/').pop() + location.search);
    return false;
  }
  return true;
}

/* ---------------- 提示 ---------------- */
function toast(msg) {
  let el = document.querySelector('.toast');
  if (!el) {
    el = document.createElement('div');
    el.className = 'toast';
    document.body.appendChild(el);
  }
  el.textContent = msg;
  el.classList.add('on');
  clearTimeout(el._t);
  el._t = setTimeout(() => el.classList.remove('on'), 2200);
}

function esc(s) {
  return String(s == null ? '' : s).replace(/[&<>"']/g,
    c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function fmtTime(iso) {
  if (!iso) return '';
  const t = new Date(iso);
  if (isNaN(t)) return '';
  const diff = (Date.now() - t.getTime()) / 1000;
  if (diff < 60) return '刚刚';
  if (diff < 3600) return Math.floor(diff / 60) + ' 分钟前';
  if (diff < 86400) return Math.floor(diff / 3600) + ' 小时前';
  if (diff < 86400 * 2) return '昨天';
  const p = n => String(n).padStart(2, '0');
  return `${t.getMonth() + 1}-${p(t.getDate())} ${p(t.getHours())}:${p(t.getMinutes())}`;
}

/** 截止时间是未来时间，不能用「几小时前」那套算法 */
function fmtDeadline(iso) {
  if (!iso) return '';
  const t = new Date(iso);
  if (isNaN(t)) return '';
  const p = n => String(n).padStart(2, '0');
  const sameYear = t.getFullYear() === new Date().getFullYear();
  return `${sameYear ? '' : t.getFullYear() + '-'}${p(t.getMonth() + 1)}-${p(t.getDate())} ${p(t.getHours())}:${p(t.getMinutes())}`;
}

function initial(nick) {
  return (nick || '?').trim().slice(0, 1);
}

/* ---------------- 外壳 ---------------- */
/** 顶栏：品牌 + 主题切换 + 右侧动作 */
function renderTop(active) {
  const u = currentUser();
  const right = u
    ? `<a href="mine.html">我的发布</a><a onclick="logout()">退出</a>`
    : `<a href="login.html">登录</a>`;
  const icon = currentTheme() === 'dark' ? '☀' : '☾';
  return `
    <div class="brand">
      <h1 onclick="location.href='index.html'" style="cursor:pointer">校园帮</h1>
      <div class="acts">
        <button class="theme-btn" id="themeBtn" onclick="toggleTheme()"
          aria-label="切换夜间模式" title="切换夜间模式">${icon}</button>
        ${right}
      </div>
    </div>`;
}

function logout() {
  api('/api/auth/logout', { method: 'POST' }).catch(() => {});
  clearSession();
  location.href = 'index.html';
}

/** 底部 TabBar。active: index / tools / inbox / mine */
function renderTab(active) {
  const items = [
    ['index', '广场', '▦'],
    ['tools', '工具', '◷'],
    ['inbox', '消息', '✉'],
    ['mine', '我的', '◍']
  ];
  return `<div class="tabbar"><div class="inner">${items.map(([key, name, ico]) => `
    <div class="item ${active === key ? 'on' : ''}" onclick="location.href='${key}.html'">
      <span class="ico">${ico}</span><span>${name}</span>
    </div>`).join('')}</div></div>`;
}

/** 分类宫格数据：5 个分类 + 全部 */
const GRID_ITEMS = [
  ['lost', '失物', '⌖'],
  ['trade', '二手', '⇄'],
  ['team', '组队', '⚑'],
  ['course', '问答', '?'],
  ['news', '通知', '!'],
  ['', '全部', '≡']
];

/** 卡片模板 */
function postCard(p) {
  const badge = `<span class="badge ${STATUS_CLASS[p.status] || ''}">${STATUS_TEXT[p.status] || ''}</span>`;
  const cat = p.category ? `<span class="tag">${esc(p.category)}</span>` : '';
  const dl = p.deadline ? `<div class="card-deadline">${fmtDeadline(p.deadline)} 截止</div>` : '';
  const org = p.orgId ? '<span class="tag">圈内</span>' : '';
  return `
    <div class="card" onclick="location.href='post.html?id=${p.id}'">
      <div class="head">
        <span class="tag">${esc(boardLabel(p.boardCode))}</span>
        ${badge}${cat}${org}
      </div>
      <h3>${esc(p.title)}</h3>
      <p>${esc(p.content)}</p>
      ${dl}
      <div class="meta">
        <span class="left">${p.viewCount || 0} 次看 · ${p.commentCount || 0} 条回复</span>
        <span class="right">${fmtTime(p.createTime)}</span>
      </div>
    </div>`;
}

function emptyBox(title, sub) {
  return `<div class="empty"><div class="big">${esc(title)}</div><div>${esc(sub || '')}</div></div>`;
}

/** 骨架屏：需要时手动调，数量按屏高估 */
function skeleton(n) {
  return `<div class="list">${Array.from({ length: n || 3 }).map(() =>
    `<div class="card" style="cursor:default">
      <div class="sk" style="width:34%;height:12px;margin-bottom:12px"></div>
      <div class="sk" style="width:78%;height:18px;margin-bottom:10px"></div>
      <div class="sk" style="width:100%;height:12px;margin-bottom:7px"></div>
      <div class="sk" style="width:62%;height:12px"></div>
    </div>`).join('')}</div>`;
}

/* ---------------- 微交互 ----------------
 * 按钮按下的水波：委托到 document，任何 .btn 都自动有。
 * 测试环境没有 addEventListener，所以整体包在判断里。
 */
function bindRipple() {
  document.addEventListener('pointerdown', event => {
    const el = event.target && event.target.closest ? event.target.closest('.btn') : null;
    if (!el || el.disabled) return;
    const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
    if (!rect) return;
    const dot = document.createElement('span');
    const size = Math.max(rect.width, rect.height) * 1.6;
    dot.style.cssText = `position:absolute;border-radius:50%;pointer-events:none;
      width:${size}px;height:${size}px;left:${event.clientX - rect.left - size / 2}px;
      top:${event.clientY - rect.top - size / 2}px;
      background:currentColor;opacity:.16;transform:scale(0);
      transition:transform .5s cubic-bezier(.16,1,.3,1),opacity .5s`;
    el.appendChild(dot);
    requestAnimationFrame(() => { dot.style.transform = 'scale(1)'; dot.style.opacity = '0'; });
    setTimeout(() => dot.remove(), 520);
  });
}
if (typeof document !== 'undefined' && document.addEventListener) {
  bindRipple();
}

/* ---------------- 商业位（D8） ----------------
 *
 * 默认关闭：接口没有启用素材时返回 null，这里直接返回 null，
 * 页面据此完全不渲染 —— 不留空盒子占位。
 * 三条底线写在这里：必须标「推广」、不与帖子同色、不遮挡正文。
 */
const AD_HIDE_KEY = 'campus_ad_hide_until';

async function loadAd(position) {
  try {
    const ad = await api('/api/ads?position=' + encodeURIComponent(position));
    return ad || null;
  } catch (e) {
    // 广告拿不到不该影响页面，静默失败
    return null;
  }
}

function adImpression(ad) {
  if (!ad) return;
  api('/api/ads/' + ad.id + '/impression', { method: 'POST' }).catch(() => {});
}

/**
 * 点击跳转走委托，不把 JSON 塞进内联 onclick。
 * 内联属性里拼 JSON 看起来能跑，但标题里的引号和尖括号会让属性解析变得不可预测 ——
 * 评论昵称那次踩过同样的坑，这里直接用 data 属性。
 */
function adAttrs(ad) {
  return `data-ad-id="${esc(ad.id)}" data-ad-link="${esc(ad.linkUrl)}"`;
}

function handleAdClick(event) {
  const el = event.target && event.target.closest ? event.target.closest('[data-ad-id]') : null;
  if (!el) return;
  adClickById(el.dataset.adId, el.dataset.adLink);
}

function adClickById(id, link) {
  api('/api/ads/' + id + '/click', { method: 'POST' }).catch(() => {});
  if (link) window.open(link, '_blank', 'noopener');
}

if (typeof document !== 'undefined' && document.addEventListener) {
  document.addEventListener('click', handleAdClick);
}

/** 信息流原生卡片：与帖子同宽，但底色和「推广」角标必须能区分 */
function adCard(ad) {
  return `<div class="card ad-card" ${adAttrs(ad)}>
    <div class="head"><span class="tag">推广</span>
      <span class="tag">${esc(ad.advertiser || '校园商家')}</span></div>
    <h3>${esc(ad.title)}</h3>
    ${ad.subtitle ? `<p>${esc(ad.subtitle)}</p>` : ''}
    <div class="meta"><span class="left">广告</span><span class="right">点这里看详情 ›</span></div>
  </div>`;
}

/** 横幅（详情页底部、搜索页顶部） */
function adBanner(ad, extra) {
  return `<div class="ad-banner ${extra || ''}" ${adAttrs(ad)}>
    <span class="tag">推广</span>
    <span class="ad-t">${esc(ad.title)}</span>
    <span class="ad-s">${esc(ad.subtitle || '')}</span>
  </div>`;
}

/** 移动端底条：可关闭，关闭后 24 小时不再出现 */
function adMobileBar(ad) {
  if (!ad) return '';
  const until = Number(localStorage.getItem(AD_HIDE_KEY) || 0);
  if (Date.now() < until) return '';
  return `<div class="ad-mobile" id="adMobile">
    <span class="tag">推广</span>
    <span class="ad-t" ${adAttrs(ad)}>${esc(ad.title)}</span>
    <span class="ad-x" onclick="hideAdBar(event)">×</span>
  </div>`;
}

function hideAdBar(e) {
  if (e) e.stopPropagation();
  localStorage.setItem(AD_HIDE_KEY, String(Date.now() + 24 * 3600 * 1000));
  const el = document.getElementById('adMobile');
  if (el) el.remove();
}

/** PC 右侧栏，仅 ≥1200px 显示（CSS 控制），300×250 固定位 */
function adSidebar(ad) {
  return `<div class="ad-side" ${adAttrs(ad)}>
    <span class="tag">推广</span>
    <div class="ad-side-t">${esc(ad.title)}</div>
    <div class="ad-side-s">${esc(ad.subtitle || '')}</div>
  </div>`;
}

/* ---------------- 举报（D5） ----------------
 *
 * 举报入口只在登录后出现；未登录时按钮跳登录页，
 * 避免「点了没反应」比「没有按钮」更让人困惑。
 */
const REPORT_REASONS = [
  ['spam', '广告刷屏'],
  ['fraud', '诈骗'],
  ['abuse', '辱骂攻击'],
  ['porn', '色情内容'],
  ['illegal', '涉嫌违法'],
  ['other', '其它']
];

function openReport(targetType, targetId) {
  if (!token()) {
    location.href = 'login.html?next=' + encodeURIComponent(location.pathname.split('/').pop() + location.search);
    return;
  }
  const old = document.getElementById('reportDlg');
  if (old) old.remove();

  const el = document.createElement('div');
  el.id = 'reportDlg';
  el.className = 'modal-mask';
  el.innerHTML = `<div class="modal">
    <h3>举报这条内容</h3>
    <div class="modal-sub">选一个理由，管理员会看。恶意举报会被记录。</div>
    <div class="reason-list">${REPORT_REASONS.map(([code, name]) =>
      `<button class="reason" data-code="${code}">${name}</button>`).join('')}</div>
    <textarea id="reportDetail" maxlength="500" placeholder="补充说明（可不填，最多 500 字）"></textarea>
    <div class="modal-acts">
      <button class="btn ghost" onclick="closeReport()">取消</button>
      <button class="btn" id="reportSubmit">提交举报</button>
    </div>
  </div>`;
  document.body.appendChild(el);

  let picked = '';
  el.querySelectorAll('.reason').forEach(b => {
    b.addEventListener('click', () => {
      picked = b.dataset.code;
      el.querySelectorAll('.reason').forEach(x => x.classList.remove('on'));
      b.classList.add('on');
    });
  });
  el.querySelector('#reportSubmit').addEventListener('click', async () => {
    if (!picked) { toast('先选一个理由'); return; }
    try {
      await api('/api/reports', {
        method: 'POST',
        body: JSON.stringify({
          targetType: targetType,
          targetId: targetId,
          reasonCode: picked,
          detail: el.querySelector('#reportDetail').value.trim() || null
        })
      });
      closeReport();
      toast('已提交，管理员会处理');
    } catch (e) {
      toast(e.message);
    }
  });
}

function closeReport() {
  const el = document.getElementById('reportDlg');
  if (el) el.remove();
}

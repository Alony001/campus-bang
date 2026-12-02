/* 校园帮 · 图表
 *
 * 纯手写 SVG，不引 ECharts / Chart.js：
 * 课程要求「离线可跑」，一个 CDN 依赖就能让演示在断网时白屏。
 *
 * 五种图各自只回答一个问题，不为了图种齐全而加图：
 *   折线 → 趋势   环形 → 占比   条形 → 排名   热力 → 时段分布   漏斗 → 转化
 */

const CHART_COLORS = ['#0f766e', '#b45309', '#6b7280', '#b91c1c', '#0e7490', '#7c3aed'];

/** 取一个好看的坐标轴上限，避免刻度出现 137 这种数 */
function niceMax(v) {
  if (!v || v <= 0) return 1;
  const p = Math.pow(10, Math.floor(Math.log10(v)));
  const n = v / p;
  const m = n <= 1 ? 1 : n <= 2 ? 2 : n <= 5 ? 5 : 10;
  return m * p;
}

function svgText(x, y, text, opts = {}) {
  const size = opts.size || 11;
  const fill = opts.fill || '#61727c';
  const anchor = opts.anchor || 'middle';
  return `<text x="${x.toFixed(1)}" y="${y.toFixed(1)}" font-size="${size}" fill="${fill}"
    text-anchor="${anchor}" font-family="inherit">${esc(text)}</text>`;
}

/** 折线：series = [{name, values:[...]}]，labels 与 values 等长 */
function svgLine(opts) {
  const w = opts.width || 640;
  const h = opts.height || 180;
  const pad = { l: 30, r: 12, t: 14, b: 24 };
  const labels = opts.labels || [];
  const series = (opts.series || []).filter(s => s && s.values);
  if (!labels.length || !series.length) return emptyChart(w, h, opts.empty || '还没有数据');

  const all = series.flatMap(s => s.values);
  const max = niceMax(Math.max.apply(null, all.concat([1])));
  const innerW = w - pad.l - pad.r;
  const innerH = h - pad.t - pad.b;
  const stepX = labels.length > 1 ? innerW / (labels.length - 1) : 0;
  const px = i => pad.l + (labels.length > 1 ? i * stepX : innerW / 2);
  const py = v => pad.t + innerH - (v / max) * innerH;

  let out = `<svg viewBox="0 0 ${w} ${h}" width="100%" height="${h}" role="img">`;
  // 横向网格 3 条
  for (let g = 0; g <= 3; g++) {
    const v = (max / 3) * g;
    const y = py(v);
    out += `<line x1="${pad.l}" y1="${y.toFixed(1)}" x2="${w - pad.r}" y2="${y.toFixed(1)}"
      stroke="#e4e9ea" stroke-width="1"/>`;
    out += svgText(pad.l - 6, y + 3.5, Math.round(v), { anchor: 'end', size: 10 });
  }
  series.forEach((s, si) => {
    const color = s.color || CHART_COLORS[si % CHART_COLORS.length];
    const pts = s.values.map((v, i) => `${px(i).toFixed(1)},${py(v).toFixed(1)}`).join(' ');
    out += `<polyline points="${pts}" fill="none" stroke="${color}" stroke-width="2"
      stroke-linejoin="round" stroke-linecap="round"/>`;
    s.values.forEach((v, i) => {
      out += `<circle cx="${px(i).toFixed(1)}" cy="${py(v).toFixed(1)}" r="2.5" fill="${color}"/>`;
    });
  });
  // x 轴标签最多 6 个，多了会挤成一团
  const skip = Math.ceil(labels.length / 6);
  labels.forEach((lb, i) => {
    if (i % skip !== 0 && i !== labels.length - 1) return;
    out += svgText(px(i), h - 6, lb, { size: 10 });
  });
  out += '</svg>';
  return out + legend(series);
}

function legend(series) {
  if (series.length < 2) return '';
  return `<div class="legend">${series.map((s, i) =>
    `<span><i style="background:${s.color || CHART_COLORS[i % CHART_COLORS.length]}"></i>${esc(s.name || '')}</span>`
  ).join('')}</div>`;
}

/** 环形：value / total */
function svgDonut(opts) {
  const size = opts.size || 132;
  const stroke = opts.stroke || 14;
  const value = Math.max(0, opts.value || 0);
  const total = Math.max(0, opts.total || 0);
  const rate = total === 0 ? 0 : Math.min(value / total, 1);
  const r = (size - stroke) / 2;
  const c = 2 * Math.PI * r;
  const color = opts.color || CHART_COLORS[0];
  return `<div class="donut">
    <svg viewBox="0 0 ${size} ${size}" width="${size}" height="${size}">
      <circle cx="${size / 2}" cy="${size / 2}" r="${r}" fill="none" stroke="#eef0f1" stroke-width="${stroke}"/>
      <circle cx="${size / 2}" cy="${size / 2}" r="${r}" fill="none" stroke="${color}" stroke-width="${stroke}"
        stroke-linecap="round" stroke-dasharray="${(c * rate).toFixed(1)} ${c.toFixed(1)}"
        transform="rotate(-90 ${size / 2} ${size / 2})"/>
      ${svgText(size / 2, size / 2 + 5, (rate * 100).toFixed(0) + '%', { size: 20, fill: '#1b2b33' })}
    </svg>
    <div class="donut-label">${esc(opts.label || '')}</div>
  </div>`;
}

/** 漏斗：steps = [{label, value, rate}] */
function svgFunnel(opts) {
  const steps = opts.steps || [];
  if (!steps.length) return emptyChart(640, 120, opts.empty || '还没有数据');
  const max = Math.max.apply(null, steps.map(s => s.value).concat([1]));
  // 容器类名不能叫 funnel：那个名字已经被搜索框旁的漏斗按钮占了
  return `<div class="funnel-chart">${steps.map((s, i) => {
    const w = Math.max(6, (s.value / max) * 100);
    return `<div class="funnel-row">
      <div class="funnel-name">${esc(s.label)}</div>
      <div class="funnel-track">
        <div class="funnel-bar" style="width:${w.toFixed(1)}%;background:${CHART_COLORS[i % CHART_COLORS.length]}"></div>
      </div>
      <div class="funnel-val">${s.value}<span>${((s.rate || 0) * 100).toFixed(0)}%</span></div>
    </div>`;
  }).join('')}</div>`;
}

/** 条形：items = [{label, value, sub}] */
function svgBars(opts) {
  const items = opts.items || [];
  if (!items.length) return emptyChart(640, 120, opts.empty || '还没有数据');
  const max = opts.max > 0 ? opts.max : Math.max.apply(null, items.map(i => i.value).concat([1]));
  return `<div class="bars">${items.map(it => `
    <div class="bar-row">
      <div class="bar-name">${esc(it.label)}</div>
      <div class="bar-track"><div class="bar-fill" style="width:${((it.value / max) * 100).toFixed(1)}%"></div></div>
      <div class="bar-val">${it.value}${esc(opts.suffix || '')}${it.sub ? `<span>${esc(it.sub)}</span>` : ''}</div>
    </div>`).join('')}</div>`;
}

/** 热力：cells = [{dow, hour, count}]，7 行 × 24 列 */
function svgHeatmap(opts) {
  const cells = opts.cells || [];
  const w = 640;
  const left = 26, top = 14, cw = (w - left - 4) / 24, ch = 16;
  const max = Math.max.apply(null, cells.map(c => c.count).concat([1]));
  const map = {};
  cells.forEach(c => { map[c.dow + '-' + c.hour] = c.count; });
  const names = ['', '一', '二', '三', '四', '五', '六', '日'];
  let out = `<svg viewBox="0 0 ${w} ${top + 7 * ch + 18}" width="100%" role="img">`;
  for (let h = 0; h < 24; h += 3) {
    out += svgText(left + h * cw + cw / 2, 10, h + '时', { size: 9 });
  }
  for (let d = 1; d <= 7; d++) {
    out += svgText(left - 6, top + (d - 1) * ch + ch / 2 + 3.5, names[d], { size: 10, anchor: 'end' });
    for (let h = 0; h < 24; h++) {
      const v = map[d + '-' + h] || 0;
      const alpha = v === 0 ? 0.06 : 0.18 + 0.82 * (v / max);
      out += `<rect x="${(left + h * cw).toFixed(1)}" y="${top + (d - 1) * ch}"
        width="${(cw - 1.5).toFixed(1)}" height="${ch - 1.5}" rx="2"
        fill="#0f766e" fill-opacity="${alpha.toFixed(2)}"><title>周${names[d]} ${h}时：${v}</title></rect>`;
    }
  }
  out += '</svg>';
  return out + `<div class="heat-note">颜色越深，这个时段发帖和评论越多</div>`;
}

/** 日历热力：days = [{date:'YYYY-MM-DD', count}]，按周排列 */
function svgCalendar(opts) {
  const days = opts.days || [];
  const weeks = opts.weeks || 13;
  const cell = 13, gap = 3;
  const w = weeks * (cell + gap) + 20;
  const h = 7 * (cell + gap) + 16;
  const map = {};
  days.forEach(d => { map[d.date] = d.count; });
  const max = Math.max.apply(null, days.map(d => d.count).concat([1]));

  const today = new Date();
  const start = new Date(today.getTime() - (weeks * 7 - 1) * 86400000);
  // 对齐到周一，否则列会错位
  const shift = (start.getDay() + 6) % 7;
  start.setDate(start.getDate() - shift);

  let out = `<svg viewBox="0 0 ${w} ${h}" width="100%" role="img">`;
  for (let i = 0; i < weeks * 7; i++) {
    const d = new Date(start.getTime() + i * 86400000);
    const key = fmtDate(d);
    const v = map[key] || 0;
    const alpha = v === 0 ? 0.06 : 0.2 + 0.8 * (v / max);
    const col = Math.floor(i / 7), row = i % 7;
    out += `<rect x="${10 + col * (cell + gap)}" y="${8 + row * (cell + gap)}"
      width="${cell}" height="${cell}" rx="2" fill="#0f766e" fill-opacity="${alpha.toFixed(2)}">
      <title>${key}：${v} 次</title></rect>`;
  }
  out += '</svg>';
  return out;
}

function fmtDate(d) {
  const p = n => String(n).padStart(2, '0');
  return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
}

function emptyChart(w, h, text) {
  return `<div class="chart-empty" style="height:${h}px">${esc(text)}</div>`;
}

/**
 * 录制《青瓷记账 · 语音记账完整链路》演示视频（1920×1080, VP9 WebM）。
 * 用法：node docs/voice-flow/record.cjs [输出.webm]
 * 依赖：Playwright 1.66（可用环境变量 PW_PATH 指向其包目录）
 */
const fs = require('fs');
const path = require('path');
const PW_PATH = process.env.PW_PATH ||
  'C:/Users/Administrator/AppData/Local/npm-cache/_npx/e41f203b7505f1fb/node_modules/playwright';
const { chromium } = require(PW_PATH);

const ROOT = path.resolve(__dirname, '..', '..');
const htmlPath = path.join(__dirname, 'voice-flow.html');
const outFile = process.argv[2] || path.join(__dirname, '青瓷记账-语音记账完整链路-v2.25.webm');
const tmpDir = path.join(ROOT, '.workbuddy', 'tmp', 'pw');
const shotDir = path.join(ROOT, '.workbuddy', 'tmp', 'shots');

// 以脚本开始为 0 秒的对照截图时间点（毫秒）
const SHOTS = (process.env.SHOTS || '')
  .split(',').map(s => Number(s.trim())).filter(n => n > 0);

(async () => {
  fs.mkdirSync(tmpDir, { recursive: true });
  fs.mkdirSync(shotDir, { recursive: true });
  for (const f of fs.readdirSync(tmpDir)) fs.unlinkSync(path.join(tmpDir, f));

  const browser = await chromium.launch({
    headless: true,
    executablePath: process.env.CHROME_PATH ||
      'C:/Users/Administrator/AppData/Local/ms-playwright/chromium-1255/chrome-win64/chrome.exe',
    args: ['--force-color-profile=srgb', '--disable-lcd-text', '--hide-scrollbars'],
  });
  const context = await browser.newContext({
    viewport: { width: 1920, height: 1080 },
    deviceScaleFactor: 1,
    recordVideo: { dir: tmpDir, size: { width: 1920, height: 1080 } },
  });
  const page = await context.newPage();
  page.on('console', msg => { if (msg.text().startsWith('[chapter]')) console.log(msg.text()); });
  page.on('pageerror', err => console.error('PAGEERROR', err.message));
  await page.goto('file:///' + htmlPath.replace(/\\/g, '/') + '?record=1');
  await page.waitForFunction(() => window.__runStart > 0, null, { timeout: 8000 });
  const runStart = await page.evaluate(() => window.__runStart);
  const total = await page.evaluate(() => window.__total);
  console.log('total plan ms =', total);

  // 截图巡检
  const jobs = SHOTS.map(async (ms, i) => {
    const wait = runStart + ms - Date.now();
    if (wait > 0) await page.waitForTimeout(wait);
    const name = String(ms).padStart(5, '0') + '.png';
    await page.screenshot({ path: path.join(shotDir, name) });
    console.log('shot', name);
  });

  await page.waitForFunction(() => window.__done === true, null, { timeout: total + 30000 });
  const end = await page.evaluate(() => window.__runStart + 0);
  await page.waitForTimeout(600); // 末尾留一点静帧
  await Promise.all(jobs);
  const video = page.video();
  await page.close();
  const raw = await video.path();
  await video.saveAs(outFile).catch(async () => {
    fs.copyFileSync(raw, outFile);
  });
  await context.close();
  await browser.close();
  const st = fs.statSync(outFile);
  console.log('saved', outFile, st.size, 'bytes');
})().catch(err => { console.error(err); process.exit(1); });

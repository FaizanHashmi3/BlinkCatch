// End-to-end browser tests for the LANV AI website.
// Usage: npm install && node e2e.js [siteRoot]    (or BASE_URL=https://your-site node e2e.js to test a live deploy)   (set CHROME_PATH if Chrome isn't in the default location)
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ROOT = path.resolve(process.argv[2] || path.join(__dirname, '..', '..', 'docs'));
const CHROME = process.env.CHROME_PATH || (process.platform === 'win32' ? 'C:/Program Files/Google/Chrome/Application/chrome.exe' : process.platform === 'darwin' ? '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome' : '/usr/bin/google-chrome');
const OUT = process.env.SHOTS_DIR || path.join(require('os').tmpdir(), 'lanv-web-shots');
fs.mkdirSync(OUT, { recursive: true });
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.png': 'image/png', '.webmanifest': 'application/manifest+json', '.txt': 'text/plain', '.xml': 'application/xml' };

const server = http.createServer((req, res) => {
  let p = decodeURIComponent(req.url.split('?')[0].split('#')[0]);
  if (p.endsWith('/')) p += 'index.html';
  const f = path.join(ROOT, p);
  if (!f.startsWith(ROOT) || !fs.existsSync(f) || fs.statSync(f).isDirectory()) {
    res.writeHead(404, { 'Content-Type': 'text/html' });
    return fs.createReadStream(path.join(ROOT, '404.html')).pipe(res);
  }
  res.writeHead(200, { 'Content-Type': TYPES[path.extname(f)] || 'application/octet-stream' });
  fs.createReadStream(f).pipe(res);
}).listen(0);

const results = [];
function check(name, ok, detail) {
  results.push({ name, ok: !!ok, detail });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? '  — ' + detail : ''}`);
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const DEVICES = {
  android: { ua: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36', viewport: { width: 393, height: 852, isMobile: true, hasTouch: true, deviceScaleFactor: 2 } },
  iphone: { ua: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1', viewport: { width: 390, height: 844, isMobile: true, hasTouch: true, deviceScaleFactor: 2 } },
  small: { ua: 'Mozilla/5.0 (Linux; Android 10; SM-A105) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36', viewport: { width: 320, height: 640, isMobile: true, hasTouch: true, deviceScaleFactor: 2 } },
  desktop: { ua: null, viewport: { width: 1440, height: 900 } }
};

async function openPage(browser, device, query = '') {
  const page = await browser.newPage();
  const errors = [];
  page.on('pageerror', (e) => errors.push('pageerror: ' + e.message));
  page.on('console', (m) => { if (m.type() === 'error') errors.push('console: ' + m.text()); });
  page.on('response', (r) => { if (r.status() >= 400 && r.url().startsWith('http://localhost')) errors.push(`HTTP ${r.status()} ${r.url()}`); });
  if (DEVICES[device].ua) await page.setUserAgent(DEVICES[device].ua);
  await page.setViewport(DEVICES[device].viewport);
  const port = server.address().port;
  await page.goto((process.env.BASE_URL ? process.env.BASE_URL.replace(/\/$/, '') : `http://localhost:${port}`) + '/' + query, { waitUntil: 'networkidle0', timeout: 30000 });
  return { page, errors };
}

async function send(page, text) {
  await page.$eval('#promptInput', (el) => { el.value = ''; });
  await page.type('#promptInput', text);
  await page.keyboard.press('Enter');
  await sleep(800);
}

const lastRow = (page) => page.evaluate(() => {
  const rows = document.querySelectorAll('#messages .msg-row');
  const row = rows[rows.length - 1];
  return row ? row.innerText.replace(/\s+/g, ' ') : '';
});

const actions = (page) => page.evaluate(() => {
  const stacks = document.querySelectorAll('[data-actions]');
  const stack = stacks[stacks.length - 1];
  if (!stack) return [];
  return Array.from(stack.querySelectorAll('a,button')).map((el) => ({ text: el.innerText.trim(), href: el.getAttribute('href'), target: el.getAttribute('target'), action: el.getAttribute('data-action') }));
});

(async () => {
  const browser = await puppeteer.launch({ executablePath: CHROME, headless: 'new', args: ['--no-sandbox'] });

  // ---------- Android user ----------
  {
    const { page, errors } = await openPage(browser, 'android');
    const weight = await page.evaluate(() => performance.getEntriesByType('resource').filter((r) => r.name.startsWith(location.origin)).reduce((s, r) => s + r.transferSize, 0));
    check('page weight (own assets) < 300 KB', weight < 300 * 1024, `${Math.round(weight / 1024)} KB`);
    await page.screenshot({ path: path.join(OUT, 'android-hero.png') });
    check('send disabled when empty', await page.$eval('#sendBtn', (b) => b.disabled));
    check('Get App button points to latest APK', (await page.$eval('.get-app-btn', (a) => a.href)).endsWith('/releases/latest/download/LANVAI.apk'));
    const appBtn = await page.$eval('.get-app-btn', (a) => ({ text: a.innerText.trim(), visible: getComputedStyle(a.querySelector('span')).display !== 'none' }));
    check('top button clearly says "Download App"', appBtn.text === 'Download App' && appBtn.visible, appBtn.text);
    check('brand uses caps "LANV AI"', (await page.$eval('.brand-name', (e) => e.textContent.trim())) === 'LANV AI');
    check('no blue tap highlight on controls', await page.$eval('#brandBtn', (b) => {
      const c = getComputedStyle(b).webkitTapHighlightColor;
      return c === 'rgba(0, 0, 0, 0)' || c === 'transparent';
    }));

    await send(page, 'Check this out! https://www.instagram.com/reel/C9xyz123/?igsh=abc');
    const text = await lastRow(page);
    check('share-message text is parsed to the link', text.includes('Instagram link ready'), text.slice(0, 80));
    check('one tap: no quality picker shown', await page.evaluate(() => !document.querySelector('.option, .quality-label')));
    let acts = await actions(page);
    check('Android primary action opens the app via intent', acts[0] && acts[0].href.startsWith('intent://download?url=') && acts[0].href.includes('package=com.blinkcatch.app') && acts[0].href.includes('S.browser_fallback_url='), acts[0] && acts[0].href.slice(0, 90));
    check('Android intent asks for no quality (app uses best)', !acts[0].href.includes('quality='));
    check('single primary button reads "Download"', acts[0].text === 'Download', acts[0].text);
    check('Android secondary action = browser download (cobalt, new tab)', acts[1] && acts[1].href.startsWith('https://cobalt.tools/#') && acts[1].target === '_blank');
    check('no fake "download started" text anywhere', !(await page.content()).includes('check your notifications'));
    await page.screenshot({ path: path.join(OUT, 'android-options.png') });

    await send(page, 'https://www.threads.net/@user/post/abc');
    acts = await actions(page);
    check('Threads on Android: app only (no web fallback)', acts.length === 1 && acts[0].href.startsWith('intent://'));

    await send(page, 'https://pin.it/1AbCdEf');
    acts = await actions(page);
    check('Pinterest: one Download button too', acts[0] && acts[0].text === 'Download');

    check('no console/page errors (android)', errors.length === 0, errors.join(' | '));
    await page.close();
  }

  // ---------- iPhone user ----------
  {
    const { page, errors } = await openPage(browser, 'iphone');
    await send(page, 'youtu.be/dQw4w9WgXcQ');
    const acts = await actions(page);
    check('iPhone: scheme-less link accepted', (await lastRow(page)).includes('YouTube link ready'));
    check('iPhone primary = web download (no intent:// links)', acts[0] && acts[0].href.startsWith('https://cobalt.tools/#https%3A%2F%2Fyoutu.be%2FdQw4w9WgXcQ'), acts[0] && acts[0].href);
    check('iPhone never shown intent:// links', !(await page.content()).includes('intent://'));
    await page.screenshot({ path: path.join(OUT, 'iphone-options.png') });
    check('no console/page errors (iphone)', errors.length === 0, errors.join(' | '));
    await page.close();
  }

  // ---------- Desktop user + edge cases ----------
  {
    const { page, errors } = await openPage(browser, 'desktop');
    check('desktop: input autofocused', await page.evaluate(() => document.activeElement && document.activeElement.id === 'promptInput'));

    const cases = [
      ['hello there', 'doesn\'t look like a link'],
      ['javascript:alert(1)', 'Unsupported link'],
      ['https://www.netflix.com/watch/80100172', 'Unauthorized platform'],
      ['https://open.spotify.com/track/abc', 'Unauthorized platform'],
      ['http://192.168.1.1/video.mp4', 'Local links'],
      ['https://user:pw@youtube.com/watch?v=x', 'isn\'t safe'],
      ['https://' + 'a'.repeat(2100) + '.com', 'too long']
    ];
    for (const [input, expected] of cases) {
      await send(page, input);
      const t = await lastRow(page);
      check(`rejects: ${input.slice(0, 40)}`, t.includes(expected), t.slice(0, 90));
    }

    await send(page, '<img src=x onerror=alert(1)>');
    check('XSS input is escaped', await page.evaluate(() => !document.querySelector('#messages img[src="x"]')));

    await send(page, 'https://www.linkedin.com/posts/someone_video-activity-123');
    let acts = await actions(page);
    check('LinkedIn on desktop: honest "Download the Android app" + Copy link', acts[0].text.includes('Download the Android app') && acts[1].action === 'copy');

    await send(page, 'https://x.com/user/status/12345');
    acts = await actions(page);
    check('desktop: one "Download" button + app link', acts[0].text === 'Download' && acts[1].text === 'Download the Android app', acts.map((a) => a.text).join(' | '));

    // Opening a link: new tab must open at cobalt with the link
    const newTarget = new Promise((resolve) => browser.once('targetcreated', resolve));
    await page.evaluate(() => { const s = document.querySelectorAll('[data-actions]'); s[s.length - 1].querySelector('a').click(); });
    const target = await Promise.race([newTarget, sleep(5000).then(() => null)]);
    check('web download opens new tab at cobalt.tools with link', target && target.url().startsWith('https://cobalt.tools/'), target && target.url());
    if (target) { const p = await target.page(); if (p) await p.close(); }

    // Direct image: real in-browser download of a same-origin image
    const port = server.address().port;
    const client = await page.target().createCDPSession();
    const dl = path.join(OUT, 'downloads');
    fs.rmSync(dl, { recursive: true, force: true });
    fs.mkdirSync(dl, { recursive: true });
    await client.send('Browser.setDownloadBehavior', { behavior: 'allow', downloadPath: dl });
    await send(page, `http://localhost:${port}/og-image.png`);
    // localhost is treated as local -> expect rejection; use a public-looking alias instead via inspect API
    const imgCheck = await page.evaluate(() => window.__lanv.inspectLink('https://i.pinimg.com/originals/aa/bb/cc.jpg'));
    check('direct image link detected', imgCheck.isDirectImage === true);

    // Drawer & menus
    await page.click('#menuBtn');
    await sleep(350);
    check('drawer opens', await page.$eval('#drawer', (d) => d.classList.contains('open') && !d.hasAttribute('inert')));
    await page.keyboard.press('Escape');
    await sleep(300);
    check('Escape closes drawer', await page.$eval('#drawer', (d) => !d.classList.contains('open') && d.hasAttribute('inert')));
    await page.click('#menuBtn');
    await sleep(300);
    await page.click('[data-drawer="about"]');
    await sleep(300);
    check('Privacy card renders', (await lastRow(page)).includes('Privacy & fair use'));
    await page.click('#plusBtn');
    check('plus menu opens', await page.$eval('#plusMenu', (m) => !m.hidden));
    await page.click('#clearChatBtn');
    await sleep(200);
    check('clear conversation resets to hero', await page.evaluate(() => !document.getElementById('heroState').hidden && document.getElementById('messages').children.length === 0));

    // Shift+Enter should not send
    await page.type('#promptInput', 'https://youtube.com/watch?v=1');
    await page.keyboard.down('Shift'); await page.keyboard.press('Enter'); await page.keyboard.up('Shift');
    check('Shift+Enter does not send', await page.evaluate(() => document.getElementById('messages').children.length === 0));

    await page.screenshot({ path: path.join(OUT, 'desktop.png') });
    check('no console/page errors (desktop)', errors.length === 0, errors.join(' | '));
    await page.close();
  }

  // ---------- ?url= deep link into the website ----------
  {
    const { page, errors } = await openPage(browser, 'desktop', '?url=' + encodeURIComponent('https://www.tiktok.com/@a/video/123'));
    check('?url= prefill auto-runs', (await lastRow(page)).includes('TikTok link ready'));
    check('?url= removed from address bar', !page.url().includes('?url='));
    check('no errors (?url=)', errors.length === 0, errors.join(' | '));
    await page.close();
  }

  // ---------- Nothing covers the controls (Netlify's free-plan badge sits bottom-right) ----------
  for (const device of ['android', 'small', 'desktop']) {
    const { page } = await openPage(browser, device);
    if (!process.env.BASE_URL) {
      // Simulate the badge Netlify injects on live deploys.
      await page.evaluate(() => {
        const f = document.createElement('iframe');
        f.id = 'nl-badge-frame';
        f.style.cssText = 'position:fixed;right:0;bottom:0;width:216px;height:92px;border:0;z-index:2147483647';
        document.body.appendChild(f);
      });
    }
    await page.waitForFunction(() => {
      const f = document.getElementById('nl-badge-frame');
      return !f || f.getBoundingClientRect().height > 0;
    }, { timeout: 8000 }).catch(() => {});
    await sleep(500);
    await page.type('#promptInput', 'https://youtu.be/jNQXAC9IVRw');
    const hit = await page.evaluate(() => {
      const r = document.getElementById('sendBtn').getBoundingClientRect();
      const el = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
      return { ok: !!el && !!el.closest('#sendBtn'), at: el ? el.tagName + '#' + el.id : 'none' };
    });
    check(`${device}: Send button is not covered by anything`, hit.ok, hit.at);
    const sendBox = await page.$eval('#sendBtn', (b) => { const r = b.getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height / 2 }; });
    await page.mouse.click(sendBox.x, sendBox.y);
    await sleep(900);
    check(`${device}: tapping Send (by position) sends the link`, (await lastRow(page)).includes('YouTube link ready'));
    await page.close();
  }

  // ---------- Small phone layout ----------
  {
    const { page, errors } = await openPage(browser, 'small');
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth);
    check('320px: no horizontal overflow (hero)', !overflow);
    await send(page, 'https://www.facebook.com/watch/?v=123');
    const overflow2 = await page.evaluate(() => Array.from(document.querySelectorAll('#messages *')).some((el) => el.getBoundingClientRect().right > window.innerWidth + 1));
    check('320px: chat cards fit the screen', !overflow2);
    await page.screenshot({ path: path.join(OUT, 'small-options.png') });
    check('no errors (small)', errors.length === 0, errors.join(' | '));
    await page.close();
  }

  // ---------- Static assets ----------
  {
    const { page, errors } = await openPage(browser, 'desktop', 'does-not-exist');
    check('404 page renders', (await page.content()).includes('Page not found'));
    const manifest = await page.evaluate(async () => (await fetch('manifest.webmanifest')).json());
    check('manifest icons exist', manifest.icons.length === 3);
    for (const icon of manifest.icons) {
      const status = await page.evaluate(async (src) => (await fetch(src)).status, icon.src);
      check(`asset ${icon.src}`, status === 200);
    }
    await page.close();
  }

  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  await browser.close();
  server.close();
  process.exit(failed.length ? 1 : 0);
})();

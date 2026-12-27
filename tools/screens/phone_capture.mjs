// Screenshots of the two phone pages (local network and internet) at a phone's size.
// The pages are opened as static files; their scripts cannot reach a TV here, so the paired
// view is shown by un-hiding it and adding two sample lines of conversation.
import { chromium } from 'playwright';
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';

const [, , outDir] = process.argv;
fs.mkdirSync(outDir, { recursive: true });

const types = { '.html': 'text/html; charset=utf-8', '.css': 'text/css', '.js': 'text/javascript', '.webmanifest': 'application/manifest+json', '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon' };
function serve(root) {
  return new Promise((resolve) => {
    const server = http.createServer((req, res) => {
      const url = decodeURIComponent(req.url.split('?')[0]);
      const file = path.join(root, url === '/' ? 'index.html' : url);
      if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
        res.writeHead(404); res.end(); return;
      }
      res.writeHead(200, { 'Content-Type': types[path.extname(file)] || 'application/octet-stream' });
      fs.createReadStream(file).pipe(res);
    });
    server.listen(0, '127.0.0.1', () => resolve(server));
  });
}

const pages = [
  { name: 'phone-local', root: path.resolve('app/src/main/assets/companion') },
  { name: 'phone-internet', root: path.resolve('firebase/public') },
];

const browser = await chromium.launch();
const context = await browser.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, locale: 'mn-MN' });
for (const p of pages) {
  const server = await serve(p.root);
  const base = `http://127.0.0.1:${server.address().port}/`;
  const page = await context.newPage();
  // Nothing outside this server is loaded (no Firebase SDK, no TV).
  await page.route('**/*', (route) => (route.request().url().startsWith(base) ? route.continue() : route.abort()));
  await page.goto(base, { waitUntil: 'load' });
  await page.waitForTimeout(800);
  await page.evaluate(() => {
    document.getElementById('paired').hidden = true;
    document.getElementById('unpaired').hidden = false;
    document.getElementById('status').textContent = 'ТВ-тэй холбогдоогүй';
  });
  await page.screenshot({ path: path.join(outDir, `${p.name}-unpaired.png`), fullPage: true });
  await page.evaluate(() => {
    document.getElementById('unpaired').hidden = true;
    document.getElementById('paired').hidden = false;
    document.getElementById('status').textContent = 'Холбогдсон: Зочны өрөөний ТВ';
    const log = document.getElementById('log');
    log.innerHTML = '';
    [['me', 'Дууг 30 болго'], ['tv', 'Дууг 30% болголоо.'], ['me', 'Улаанбаатарын цаг агаар'], ['tv', 'Улаанбаатарт -18°, цэлмэг.']]
      .forEach(([who, text]) => {
        const li = document.createElement('li');
        li.className = who === 'me' ? 'user' : 'tv';
        li.textContent = text;
        log.appendChild(li);
      });
  });
  await page.screenshot({ path: path.join(outDir, `${p.name}-paired.png`), fullPage: true });
  await page.close();
  server.close();
}
await browser.close();
console.log('phone screenshots done');

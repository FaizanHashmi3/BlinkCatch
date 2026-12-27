#!/usr/bin/env node
// Usage: node scripts/set-domain.js https://your-domain.com
// Fills the canonical URL, social-preview image URLs, sitemap and robots.txt, then syncs the site copies.
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const input = process.argv[2];
let origin;
try {
  const parsed = new URL(input);
  if (parsed.protocol !== 'https:') throw new Error('Use an https:// URL');
  origin = parsed.origin;
} catch (err) {
  console.error('Usage: node scripts/set-domain.js https://your-domain.com\n' + (input ? err.message : ''));
  process.exit(1);
}

const docs = path.resolve(__dirname, '..', 'docs');
const read = (f) => fs.readFileSync(path.join(docs, f), 'utf8');
const write = (f, c) => fs.writeFileSync(path.join(docs, f), c);

const tags = [
  '  <!-- site-url:start (run `node scripts/set-domain.js https://your-domain.com`) -->',
  `  <link rel="canonical" href="${origin}/">`,
  `  <meta property="og:url" content="${origin}/">`,
  `  <meta property="og:image" content="${origin}/og-image.png">`,
  `  <meta name="twitter:image" content="${origin}/og-image.png">`,
  '  <!-- site-url:end -->'
].join('\n');

const html = read('index.html');
const updated = html.replace(/  <!-- site-url:start[\s\S]*?<!-- site-url:end -->/, tags);
if (updated === html && !html.includes(origin)) {
  console.error('Could not find the site-url markers in docs/index.html');
  process.exit(1);
}
write('index.html', updated);

write('sitemap.xml', read('sitemap.xml').replace(/<loc>[^<]*<\/loc>/, `<loc>${origin}/</loc>`));
write('robots.txt', `User-agent: *\nAllow: /\n\nSitemap: ${origin}/sitemap.xml\n`);

execFileSync(process.execPath, [path.join(__dirname, 'sync-website.js')], { stdio: 'inherit' });
console.log(`Domain set to ${origin}`);

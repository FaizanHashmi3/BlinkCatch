#!/usr/bin/env node
// docs/ is the single source of truth for the website. This mirrors it into website/ and
// website/docs/ so the site deploys correctly whichever folder Netlify/GitHub Pages points at.
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const source = path.join(root, 'docs');
const targets = [path.join(root, 'website'), path.join(root, 'website', 'docs')];
const keep = new Set(['netlify.toml', 'docs']);

function copyDir(from, to) {
  fs.mkdirSync(to, { recursive: true });
  for (const entry of fs.readdirSync(from, { withFileTypes: true })) {
    const src = path.join(from, entry.name);
    const dest = path.join(to, entry.name);
    if (entry.isDirectory()) copyDir(src, dest);
    else fs.copyFileSync(src, dest);
  }
}

const sourceNames = new Set(fs.readdirSync(source));
for (const target of targets) {
  fs.mkdirSync(target, { recursive: true });
  for (const name of fs.readdirSync(target)) {
    if (keep.has(name) && target === targets[0]) continue;
    if (!sourceNames.has(name)) fs.rmSync(path.join(target, name), { recursive: true, force: true });
  }
  copyDir(source, target);
  console.log('synced', path.relative(root, target));
}

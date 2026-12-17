import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';

const raw = readFileSync(new URL('./index.html', import.meta.url), 'utf8');
const html = process.env.TURNSTILE_SITE_KEY
  ? raw.replace('YOUR_TURNSTILE_SITE_KEY', process.env.TURNSTILE_SITE_KEY)
  : raw;

createServer((req, res) => {
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
  res.end(html);
}).listen(3000, () => console.log('http://localhost:3000'));

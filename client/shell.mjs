import { readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { createHash } from 'node:crypto'

const paths = ['index.html', 'app.webmanifest', 'icon-192.png', 'icon-512.png',
  ...readdirSync('dist/assets').sort().map(name => 'assets/' + name)]
const template = readFileSync('src/worker.js', 'utf8')
const hash = createHash('sha256').update(template)
for (const path of paths) hash.update(path).update(readFileSync('dist/' + path))
writeFileSync('dist/sw.js', template.replace('__REVISION__', hash.digest('hex'))
  .replace('__FILES__', JSON.stringify(paths.map(path => '/' + path))))

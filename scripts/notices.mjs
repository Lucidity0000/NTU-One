import { readFileSync, writeFileSync } from 'node:fs'
const packages = [
  'react',
  'react-dom',
  'scheduler',
  'lucide-react',
  '@fontsource-variable/dm-sans',
  'ical.js',
]
const notices = packages.map((pkg) => {
  const dir = 'node_modules/' + pkg
  const { version } = JSON.parse(readFileSync(dir + '/package.json', 'utf8'))
  return (
    pkg +
    ' ' +
    version +
    '\nhttps://www.npmjs.com/package/' +
    pkg +
    '/v/' +
    version +
    '\n\n' +
    readFileSync(dir + '/LICENSE', 'utf8').trim()
  )
})
writeFileSync(
  (process.env.NOTICES_DIR || 'dist') + '/notices.txt',
  (process.env.APP_TITLE || 'NTU COOL Companion') +
    '\nThird-party software and fonts\n\nThe source for ical.js is available under MPL 2.0 at https://github.com/kewisch/ical.js and in the versioned npm package below.\n\n' +
    notices.join('\n\n--------------------\n\n') +
    '\n',
)

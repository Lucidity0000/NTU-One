// The Android views and the web app use the same illustration, icons and sample courses.
import { mkdirSync, readFileSync, writeFileSync, copyFileSync } from 'node:fs'
import { join } from 'node:path'
import { Resvg } from '@resvg/resvg-js'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import * as icons from 'lucide-react'
import { covers } from '../src/lib/model.ts'
import { sampleBoard } from '../src/lib/sample.ts'

const dest = join(process.argv[2], 'mobile')
mkdirSync(dest, { recursive: true })
for (const lang of ['en', 'zh']) copyFileSync('android/academic-' + lang + '.tsv', join(dest, 'academic-' + lang + '.tsv'))
function raster(name, svg, width) {
  const r = new Resvg(svg, { fitTo: { mode: 'width', value: width } })
  writeFileSync(join(dest, name + '.png'), r.render().asPng())
}
for (const name of `GripVertical Moon Sun SlidersHorizontal ArrowDownUp RefreshCcw CalendarRange CalendarCheck Cloud House BookOpen ListChecks CalendarDays Ellipsis Search Bell ChevronRight
  ChevronLeft ArrowLeft ArrowRight Star Clock Plus X Check Calendar CheckCheck Download Upload
  MapPin Pencil Settings Megaphone GraduationCap ExternalLink Link2 User Languages CircleHelp
  BookMarked Bookmark RotateCcw Trash2 CheckCircle2 FolderOpen CalendarPlus NotepadText
  ClipboardList AlignLeft Circle ChevronDown ChevronUp Save FileText ArrowUpRight
  Mail MailOpen MailCheck Inbox Send Reply Paperclip ShieldCheck LockKeyhole Globe RefreshCw
  LogIn LogOut SquarePen WifiOff PanelsTopLeft CircleAlert ShieldAlert CloudDownload
  LibraryBig FileDown ArrowDownToLine KeyRound University ArrowUp ArrowDown ChartNoAxesColumn`.split(/\s+/)) {
  if (!icons[name]) throw new Error('Missing icon ' + name)
  raster(
    name,
    renderToStaticMarkup(createElement(icons[name], { size: 24, strokeWidth: 1.85, color: '#000' })),
    92,
  )
}
raster("mail-art", readFileSync("android/mail-art.svg"), 560)
for (const name of covers) raster(name, readFileSync('public/covers/' + name + '.svg'), 780)
for (const name of ['icon', 'alex']) raster(name, readFileSync('public/' + name + '.svg'), 160)
// The device shifts every timestamp relative to this anchor on first use.
const anchor = new Date('2026-01-15T04:00:00Z')
writeFileSync(join(dest, 'demo.json'), JSON.stringify(sampleBoard(anchor)))
copyFileSync('android/fonts/DM-Sans.ttf', join(dest, 'DM-Sans.ttf'))

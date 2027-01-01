import { useEffect, useRef } from 'react'
import { courseCards, moveCourse } from '../lib/model'
import type { Course } from '../lib/model'
import { useApp } from '../state'
import { CourseCard } from './Common'

// Keep taps and scrolling native until a deliberate hold. The floating card is the
// existing element, so no course or account data goes to the system drag clipboard.
function enableDrag(grid: HTMLDivElement, drop: (from: string, to: string) => void) {
  let source: HTMLElement | undefined
  let over: HTMLElement | undefined
  let pointer = -1,
    timer = 0,
    frame = 0
  let startX = 0,
    startY = 0,
    x = 0,
    y = 0,
    scroll = 0
  let held = false,
    suppressClick = false
  function finish() {
    clearTimeout(timer)
    cancelAnimationFrame(frame)
    source?.classList.remove('lifted')
    source?.style.removeProperty('transform')
    over?.classList.remove('destination')
    if (grid.hasPointerCapture(pointer)) grid.releasePointerCapture(pointer)
    source = over = undefined
    held = false
    pointer = -1
  }
  function position() {
    if (!held || !source) return
    const dx = x - startX,
      dy = y - startY + window.scrollY - scroll
    source.style.transform = `translate(${dx}px, ${dy}px) scale(.95)`
    const target = document.elementFromPoint(x, y)?.closest<HTMLElement>('.course-card')
    const next = target && grid.contains(target) ? target : undefined
    if (over !== next) {
      over?.classList.remove('destination')
      over = next
      over?.classList.add('destination')
    }
  }
  function autoScroll() {
    if (!held) return
    const amount = y < 84 ? -8 : y > innerHeight - 64 ? 8 : 0
    if (amount) {
      window.scrollBy(0, amount)
      position()
    }
    frame = requestAnimationFrame(autoScroll)
  }
  function down(event: PointerEvent) {
    finish()
    suppressClick = false
    if (!event.isPrimary || event.button !== 0 || !(event.target instanceof Element)) return
    const card = event.target.closest('.course-content')?.closest<HTMLElement>('.course-card')
    if (!card) return
    source = card
    pointer = event.pointerId
    startX = x = event.clientX
    startY = y = event.clientY
    scroll = window.scrollY
    timer = window.setTimeout(() => {
      if (source !== card || !card.isConnected || Math.abs(window.scrollY - scroll) > 6) return
      grid.setPointerCapture(pointer)
      held = suppressClick = true
      card.classList.add('lifted')
      position()
      autoScroll()
    }, 430)
  }
  function move(event: PointerEvent) {
    if (event.pointerId !== pointer) return
    x = event.clientX
    y = event.clientY
    if (!held && Math.hypot(x - startX, y - startY) > 8) finish()
    else position()
  }
  function up(event: PointerEvent) {
    if (event.pointerId !== pointer) return
    move(event)
    const from = source?.dataset.courseId,
      to = over?.dataset.courseId
    finish()
    if (from && to && from !== to) drop(from, to)
  }
  function blockScroll(event: TouchEvent) {
    if (held && event.cancelable) event.preventDefault()
  }
  function context(event: Event) {
    if (source) event.preventDefault()
  }
  function click(event: MouseEvent) {
    if (suppressClick && event.detail) {
      event.preventDefault()
      event.stopPropagation()
      suppressClick = false
    }
  }
  function escape(event: KeyboardEvent) {
    if (event.key === 'Escape') finish()
  }
  grid.addEventListener('pointerdown', down)
  grid.addEventListener('touchmove', blockScroll, { passive: false })
  grid.addEventListener('contextmenu', context)
  grid.addEventListener('click', click, true)
  window.addEventListener('pointermove', move)
  window.addEventListener('pointerup', up)
  window.addEventListener('pointercancel', finish)
  window.addEventListener('blur', finish)
  window.addEventListener('keydown', escape)
  return () => {
    finish()
    grid.removeEventListener('pointerdown', down)
    grid.removeEventListener('touchmove', blockScroll)
    grid.removeEventListener('contextmenu', context)
    grid.removeEventListener('click', click, true)
    window.removeEventListener('pointermove', move)
    window.removeEventListener('pointerup', up)
    window.removeEventListener('pointercancel', finish)
    window.removeEventListener('blur', finish)
    window.removeEventListener('keydown', escape)
  }
}

export function CourseGrid({ items, enabled }: { items: Course[]; enabled: boolean }) {
  const { board, update, t } = useApp()
  const ref = useRef<HTMLDivElement>(null)
  const sorted = courseCards(items)
  const canMove = enabled && board.courses.length > 1
  function move(from: string, to: string) {
    update((b) => ({ ...b, courses: moveCourse(b.courses, from, to) }))
  }
  useEffect(() => {
    if (ref.current && canMove) return enableDrag(ref.current, move)
  }, [canMove, board.courses])
  const custom = sorted.some((c) => c.cardPosition !== undefined)
  function reset() {
    update((b) => ({ ...b, courses: b.courses.map(({ cardPosition, ...course }) => course) }))
  }
  return (
    <>
      {canMove && (
        <div className="course-order">
          <span>
            {t('Hold and drag to reorder.', '長按並拖曳以調整順序。')}
            <span className="course-shortcut">{t(' Or use Alt + ↑ / ↓.', ' 或使用 Alt + ↑ / ↓。')}</span>
          </span>
          {custom && (
            <button className="link small" onClick={reset}>
              {t('Reset order', '重設順序')}
            </button>
          )}
        </div>
      )}
      <div
        ref={ref}
        className={'course-grid big-grid' + (canMove ? ' arrange' : '')}
        onKeyDown={(e) => {
          if (!canMove || !e.altKey || !['ArrowUp', 'ArrowDown'].includes(e.key)) return
          const id = (e.target as Element).closest<HTMLElement>('.course-card')?.dataset.courseId
          if (!id) return
          e.preventDefault()
          const index = sorted.findIndex((c) => c.id === id)
          const next = sorted[index + (e.key === 'ArrowUp' ? -1 : 1)]
          if (next) move(id, next.id)
        }}
      >
        {sorted.map((c) => (
          <CourseCard key={c.id} course={c} />
        ))}
      </div>
    </>
  )
}

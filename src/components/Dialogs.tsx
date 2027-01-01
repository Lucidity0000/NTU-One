import { useLayoutEffect, useRef } from 'react'
import { useApp } from '../state'
import { Sidebar, Toast } from '../App'
import { EventDetails, NewsDetails, TaskDetails } from './Details'
import { CourseEditor, EventEditor, GradeEditor, TaskEditor } from './Editors'
import { Notifications, SearchDialog } from './Lookup'
import { Help, Install, ProfileMenu } from './Settings'
import { ImportCalendar } from './ImportCalendar'
import { RestoreBackup } from './Backup'

function Contents() {
  const { active } = useApp()
  switch (active?.kind) {
    case 'task':
      return <TaskDetails id={active.id} />
    case 'event':
      return <EventDetails id={active.id} date={active.date} />
    case 'news':
      return <NewsDetails id={active.id} />
    case 'edit-task':
      return <TaskEditor action={active} />
    case 'edit-course':
      return <CourseEditor action={active} />
    case 'edit-event':
      return <EventEditor action={active} />
    case 'edit-grade':
      return <GradeEditor action={active} />
    case 'notifications':
      return <Notifications />
    case 'profile':
      return <ProfileMenu />
    case 'search':
      return <SearchDialog />
    case 'menu':
      return <Sidebar mobile />
    case 'help':
      return <Help />
    case 'install':
      return <Install />
    case 'import':
      return <ImportCalendar />
    case 'restore':
      return <RestoreBackup />
  }
}
export function Dialogs() {
  const { active, close, t } = useApp()
  const ref = useRef<HTMLDialogElement>(null)
  const outside = useRef(false)
  const kind = active?.kind
  useLayoutEffect(() => {
    const dialog = ref.current
    if (!dialog) return
    dialog.showModal()
    const target = dialog.querySelector<HTMLElement>('input:not([type=checkbox]),textarea')
    if (target && kind !== 'profile' && window.matchMedia('(pointer:fine)').matches) target.focus()
    return () => dialog.close()
  }, [kind])
  const isMenu = kind === 'menu'
  return (
    <dialog
      ref={ref}
      className={'dialog dialog-' + kind}
      aria-labelledby={isMenu ? undefined : 'dialog-heading'}
      aria-label={isMenu ? t('Menu', '選單') : undefined}
      onCancel={(e) => {
        e.preventDefault()
        close()
      }}
      onPointerDown={(e) => {
        outside.current = e.target === e.currentTarget
      }}
      onClick={(e) => {
        if (outside.current && e.target === e.currentTarget) close()
      }}
    >
      <div className="dialog-content">
        <Contents key={kind} />
      </div>
      <Toast />
    </dialog>
  )
}

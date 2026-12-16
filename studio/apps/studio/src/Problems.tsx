import { removeUnused, type Problem } from '@opendashboard/studio-core'
import { useState } from 'react'
import { IconButton } from './fields.tsx'
import { Icon } from './icons.tsx'
import { studio, useStudio } from './studio.ts'

const SEVERITY: Record<Problem['severity'], string> = { error: 'Error', warning: 'Note', degradation: 'Limited', hint: 'Hint' }

/** Opens the list, and says how the theme is doing. */
export function ProblemsButton() {
  const s = useStudio()
  const errors = s.checked.problems.filter((p) => p.severity === 'error').length
  const count = s.checked.problems.length
  const hints = s.hints?.length ?? 0
  return (
    <button className={errors > 0 ? 'problems-button errors' : 'problems-button'} aria-expanded={s.problemsOpen} onClick={() => studio.set({ problemsOpen: !s.problemsOpen })}>
      {count > 0 && <Icon name="warning" size={14} />}
      {count === 0 ? 'No problems' : count === 1 ? '1 problem' : `${count} problems`}
      {hints > 0 && <small>{hints === 1 ? '1 hint' : `${hints} hints`}</small>}
    </button>
  )
}

/** What the launcher would say about the theme, and below that what would make it hard to use in a car. */
export function Problems() {
  const { checked, hints } = useStudio()
  const [all, setAll] = useState(false)
  const shown = all ? (hints ?? []) : (hints ?? []).slice(0, 12)
  const errors = checked.problems.some((p) => p.severity === 'error')
  const unused = hints?.some((p) => p.code === 'design.unused')
  return (
    <div className="problems" role="region" aria-label="Problems">
      <header>
        <b>Problems</b>
        <span className="note">The launcher refuses a theme with errors. Notes and hints do no harm.</span>
        <IconButton icon="close" label="Close" onClick={() => studio.set({ problemsOpen: false })} />
      </header>
      {checked.problems.length === 0 && <p className="note">Everything is in order.</p>}
      <ul>
        {checked.problems.map((p, i) => (
          <Line key={i} p={p} />
        ))}
      </ul>
      {!errors && (
        <>
          <header>
            <b>In the car</b>
            <span className="note">{hints === null ? 'Looking at every page on every screen …' : hints.length === 0 ? 'Every page was looked at on every screen: sizes for fingers, contrast, cut texts.' : 'Worth a look on every page and screen: sizes for fingers, contrast, cut texts.'}</span>
            {unused && (
              <button className="link" onClick={() => studio.say(`${removeUnused(studio.editor!)} unused files were removed. Undo brings them back.`)}>
                Remove unused files
              </button>
            )}
          </header>
          <ul>
            {shown.map((p, i) => (
              <Line key={i} p={p} />
            ))}
          </ul>
          {shown.length < (hints?.length ?? 0) && (
            <button className="link" onClick={() => setAll(true)}>
              Show all {hints!.length}
            </button>
          )}
        </>
      )}
    </div>
  )
}

function Line({ p }: { p: Problem }) {
  return (
    <li>
      <button onClick={() => studio.showProblem(p)} className={p.severity}>
        <em>{SEVERITY[p.severity]}</em>
        <span>{p.message}</span>
        <small>{p.file && `${p.file}${p.line > 0 ? `, line ${p.line}` : ''}`}</small>
      </button>
    </li>
  )
}

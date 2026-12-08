import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import type { ImportResult, Member } from './rosterPreview'

type Props = {
  mode: 'upload' | 'view'
  name: string
  onClose: () => void
  load: (signal: AbortSignal) => Promise<Member[]>
  upload: (file: File) => Promise<ImportResult>
}

export default function CourseRosterDialog({ mode, name, onClose, load, upload }: Props) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [members, setMembers] = useState<Member[] | null>(null)
  const [result, setResult] = useState<ImportResult | null>(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    if (!dialog.current?.open) dialog.current?.showModal()
  }, [])

  useEffect(() => {
    if (mode !== 'view') return
    const controller = new AbortController()
    load(controller.signal).then(setMembers).catch(error => {
      if (!controller.signal.aborted) setError(error.message)
    })
    return () => controller.abort()
  }, [load, mode])

  function closeDialog() {
    dialog.current?.close()
    onClose()
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const file = new FormData(event.currentTarget).get('file')
    if (!(file instanceof File) || busy) return
    setBusy(true)
    setError('')
    setResult(null)
    try {
      setResult(await upload(file))
    } catch (error) {
      setError((error as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <dialog ref={dialog} className={'course-dialog' + (mode === 'view' ? ' course-roster-view' : '')}
      aria-labelledby="course-roster-title" onCancel={event => {
        event.preventDefault()
        if (!busy) closeDialog()
      }}>
      <div className="courses-heading">
        <h2 id="course-roster-title">{mode === 'upload' ? 'Upload Student Roster' : 'Course Roster'}</h2>
        <button aria-label="Close" disabled={busy} onClick={closeDialog}>×</button>
      </div>
      <p>{name}</p>
      {error && <p role="alert">{error}</p>}
      {mode === 'upload' ? (
        <form onSubmit={submit}>
          <p className="course-roster-help">Upload a UTF-8 CSV with <code>name,email</code> headers. Add
            <code> student_id</code> as an optional column.</p>
          <label>Roster CSV<input type="file" name="file" accept=".csv,text/csv" required disabled={busy} /></label>
          {result && (
            <div role={result.invalidRecords.length ? 'alert' : 'status'}>
              <p>{result.enrolled} newly enrolled, {result.skipped} rows skipped, {result.invalidRecords.length} invalid records.</p>
              {result.invalidRecords.length > 0 && (
                <>
                  <p>No changes were saved. Fix these records and try again.</p>
                  <ul>{result.invalidRecords.map((message, index) => <li key={index}>{message}</li>)}</ul>
                </>
              )}
            </div>
          )}
          <div className="course-actions">
            <button type="button" disabled={busy} onClick={closeDialog}>Cancel</button>
            <button type="submit" className="course-primary" disabled={busy}>Import Students</button>
          </div>
        </form>
      ) : (
        <>
          {!members && !error && <p role="status">Loading roster…</p>}
          {members?.length === 0 && <p>No members enrolled.</p>}
          {!!members?.length && (
            <div className="course-roster-table">
              <table>
                <thead><tr><th>Name</th><th>Email</th><th>Student ID</th><th>Course role</th></tr></thead>
                <tbody>{members.map(member => (
                  <tr key={member.id}>
                    <td>{member.name}</td><td>{member.email}</td>
                    <td>{member.studentId ?? '—'}</td><td>{member.role}</td>
                  </tr>
                ))}</tbody>
              </table>
            </div>
          )}
        </>
      )}
    </dialog>
  )
}

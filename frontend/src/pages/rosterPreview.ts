export type Member = {
  id: number
  name: string
  email: string
  studentId: string | null
  role: 'STUDENT' | 'TA' | 'INSTRUCTOR'
}

export type ImportResult = { enrolled: number; skipped: number; invalidRecords: string[] }

type Student = Pick<Member, 'name' | 'email' | 'studentId'>

// Supports quoted fields, escaped quotes, and embedded line breaks in the local preview.
function readRecords(text: string): string[][] {
  const records: string[][] = []
  let record: string[] = []
  let field = ''
  let quoted = false
  let closed = false

  function endField() {
    record.push(field.trim())
    field = ''
    closed = false
  }

  for (let i = 0; i < text.length; i++) {
    const char = text[i]
    if (quoted) {
      if (char === '"' && text[i + 1] === '"') {
        field += '"'
        i++
      } else if (char === '"') {
        quoted = false
        closed = true
      } else field += char
    } else if (char === ',' || char === '\n' || char === '\r') {
      endField()
      if (char !== ',') {
        if (record.length > 1 || record[0] !== '') records.push(record)
        record = []
        if (char === '\r' && text[i + 1] === '\n') i++
      }
    } else if (char === '"' && !closed && field.trim() === '') {
      quoted = true
      field = ''
    } else if ((closed && char.trim()) || char === '"') {
      throw new Error('Use valid CSV quoting.')
    } else if (!closed) field += char
  }
  if (quoted) throw new Error('The CSV has an unclosed quoted field.')
  endField()
  if (record.length > 1 || record[0] !== '') records.push(record)
  return records
}

export async function previewImport(file: File, members: Member[], allMembers: Member[]) {
  const records = readRecords(await file.text())
  const headers = (records.shift() ?? []).map(value => value.toLowerCase())
  if (!headers.includes('name') || !headers.includes('email') || new Set(headers).size !== headers.length
      || headers.some(value => !['name', 'email', 'student_id'].includes(value))) {
    throw new Error('Use the name,email headers, with an optional student_id header.')
  }
  if (records.length === 0) throw new Error('The CSV must contain at least one student.')

  const invalidRecords: string[] = []
  const byEmail = new Map<string, Student>()
  const byId = new Map<string, string>()
  const existingByEmail = new Map(allMembers.map(member => [member.email, member]))
  const existingById = new Map(allMembers.filter(member => member.studentId)
    .map(member => [member.studentId, member.email]))

  records.forEach((record, index) => {
    const name = record[headers.indexOf('name')] ?? ''
    const email = (record[headers.indexOf('email')] ?? '').toLowerCase()
    const studentId = record[headers.indexOf('student_id')] || null
    const previous = byEmail.get(email)
    const existing = existingByEmail.get(email)
    const knownId = previous?.studentId ?? existing?.studentId
    const claimedEmail = studentId === null ? null : byId.get(studentId) ?? existingById.get(studentId)
    let reason = ''
    if (record.length !== headers.length) reason = 'Incorrect number of fields.'
    else if (!name || name.length > 255 || name.includes('\0')) reason = 'Enter a valid name.'
    else if (email.length > 255 || email.includes('\0') || !/^[^\s@]+@[^\s@]+$/.test(email)) reason = 'Enter a valid email.'
    else if (studentId && (studentId.length > 255 || studentId.includes('\0'))) reason = 'Enter a valid student ID.'
    else if (studentId && ((knownId && studentId !== knownId) || (claimedEmail && claimedEmail !== email))) {
      reason = 'Email and student ID conflict.'
    }

    if (reason) invalidRecords.push('CSV record ' + (index + 1) + ': ' + reason)
    else {
      if (!previous || (!previous.studentId && studentId)) byEmail.set(email, { name, email, studentId })
      if (studentId) byId.set(studentId, email)
    }
  })
  if (invalidRecords.length) return { members, result: { enrolled: 0, skipped: 0, invalidRecords } }

  let nextId = Math.max(0, ...allMembers.map(member => member.id)) + 1
  const enrolledEmails = new Set(members.map(member => member.email))
  const additions: Member[] = []
  for (const student of byEmail.values()) {
    if (enrolledEmails.has(student.email)) continue
    const existing = existingByEmail.get(student.email)
    additions.push(existing ? { ...existing, role: 'STUDENT' } : { ...student, id: nextId++, role: 'STUDENT' })
  }
  return {
    members: [...members, ...additions],
    result: { enrolled: additions.length, skipped: records.length - additions.length, invalidRecords },
  }
}

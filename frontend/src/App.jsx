import { Fragment, useEffect, useState } from 'react';
import { api } from './api';

const DAYS = ['MON', 'TUE', 'WED', 'THU', 'FRI'];
const SIMULATED_DATES = [
  { label: 'Aug 3, 2026 (Registration Open)', value: '2026-08-03T10:00:00+05:30' },
  { label: 'Today (Window Closed Check)', value: new Date().toISOString() },
];

export default function App() {
  const [tab, setTab] = useState('courses');
  const [students, setStudents] = useState([]);
  const [selectedStudentId, setSelectedStudentId] = useState('');
  const [asOf, setAsOf] = useState(SIMULATED_DATES[0].value);
  const [sections, setSections] = useState([]);
  const [timetable, setTimetable] = useState([]);
  const [transcript, setTranscript] = useState(null);
  const [analytics, setAnalytics] = useState(null);
  const [expandedWaitlist, setExpandedWaitlist] = useState(null);
  const [waitlistRows, setWaitlistRows] = useState([]);
  const [busyKey, setBusyKey] = useState(null);
  const [toast, setToast] = useState(null);

  const selectedStudent = students.find((s) => String(s.studentId) === String(selectedStudentId));

  useEffect(() => {
    api.students()
      .then((list) => {
        setStudents(list);
        if (list.length > 0) setSelectedStudentId(String(list[0].studentId));
      })
      .catch((err) => showToast('error', `API unreachable: ${err.message}`));
  }, []);

  useEffect(() => {
    if (!selectedStudent) return;
    refreshAll(selectedStudent);
  }, [selectedStudentId, tab]);

  async function refreshAll(student = selectedStudent) {
    if (!student) return;
    try {
      const [secData, ttData, trData, anData] = await Promise.all([
        api.sections(student.studentId),
        api.timetable(student.rollNumber),
        api.transcript(student.rollNumber),
        api.analytics(),
      ]);
      setSections(secData);
      setTimetable(ttData);
      setTranscript(trData);
      setAnalytics(anData);
      if (expandedWaitlist) {
        const wl = await api.waitlist(expandedWaitlist);
        setWaitlistRows(wl);
      }
    } catch (err) {
      showToast('error', err.message);
    }
  }

  function showToast(type, message) {
    setToast({ type, message });
  }

  async function handleAction(action, section) {
    if (!selectedStudent) return;
    setBusyKey(`${action}-${section.sectionId}`);
    setToast(null);
    try {
      let res;
      if (action === 'enroll') {
        res = await api.enroll(selectedStudent.studentId, section.sectionId, asOf);
        showToast('success', res.message);
      } else if (action === 'waitlist') {
        res = await api.joinWaitlist(selectedStudent.studentId, section.sectionId, asOf);
        showToast('success', res.message);
      } else if (action === 'drop') {
        res = await api.drop(selectedStudent.studentId, section.sectionId, asOf);
        const skippedNote =
          res.skippedStudentIds && res.skippedStudentIds.length > 0
            ? ` (skipped ineligible student IDs: ${res.skippedStudentIds.join(', ')})`
            : '';
        showToast('success', `${res.message}${skippedNote}`);
      }
      await refreshAll(selectedStudent);
    } catch (err) {
      showToast('error', err.message);
    } finally {
      setBusyKey(null);
    }
  }

  async function toggleWaitlist(sectionId) {
    if (expandedWaitlist === sectionId) {
      setExpandedWaitlist(null);
      setWaitlistRows([]);
      return;
    }
    try {
      const rows = await api.waitlist(sectionId);
      setExpandedWaitlist(sectionId);
      setWaitlistRows(rows);
    } catch (err) {
      showToast('error', err.message);
    }
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand">
          <div className="brand-icon">CH</div>
          <div>
            <h1>CourseHub</h1>
            <p>University Course Registration &amp; Seat Allocation · 2026-2027 ODD</p>
          </div>
        </div>

        <div className="controls">
          <div className="control-group">
            <label htmlFor="student-select">Active Student</label>
            <select
              id="student-select"
              value={selectedStudentId}
              onChange={(e) => setSelectedStudentId(e.target.value)}
            >
              {students.map((s) => (
                <option key={s.studentId} value={s.studentId}>
                  {s.rollNumber} — {s.fullName} ({s.departmentCode})
                </option>
              ))}
            </select>
          </div>

          <div className="control-group">
            <label htmlFor="date-select">Clock Mode</label>
            <select id="date-select" value={asOf} onChange={(e) => setAsOf(e.target.value)}>
              {SIMULATED_DATES.map((d) => (
                <option key={d.label} value={d.value}>
                  {d.label}
                </option>
              ))}
            </select>
          </div>
        </div>
      </header>

      <nav className="tabs">
        {[
          { id: 'courses', label: 'Courses & Registration' },
          { id: 'timetable', label: 'My Timetable' },
          { id: 'transcript', label: 'Transcript & GPA' },
          { id: 'analytics', label: 'Admin Analytics' },
        ].map((t) => (
          <button
            key={t.id}
            className={`tab-btn ${tab === t.id ? 'active' : ''}`}
            onClick={() => setTab(t.id)}
          >
            {t.label}
          </button>
        ))}
      </nav>

      {toast && (
        <div className={`toast ${toast.type}`} role="alert">
          <span>{toast.message}</span>
          <button onClick={() => setToast(null)} aria-label="Dismiss">×</button>
        </div>
      )}

      {tab === 'courses' && (
        <section className="card">
          <div className="card-header">
            <div>
              <h2>Available Sections</h2>
              <p className="subtitle">
                Every action runs an ACID PostgreSQL transaction with row-level locking (<code>FOR UPDATE</code>).
              </p>
            </div>
            <button className="btn btn-ghost" onClick={() => refreshAll()}>
              Refresh
            </button>
          </div>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Course</th>
                  <th>Title</th>
                  <th>Instructor</th>
                  <th>Credits</th>
                  <th>Seats</th>
                  <th>Your Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {sections.map((sec) => {
                  const pct = Math.min(100, Math.round((sec.enrolledCount / sec.capacity) * 100));
                  const isFull = sec.availableSeats <= 0;
                  const state = sec.studentState;
                  return (
                    <Fragment key={sec.sectionId}>
                      <tr>
                        <td className="mono">
                          {sec.courseCode}-{sec.sectionCode}
                        </td>
                        <td>{sec.courseName}</td>
                        <td>{sec.instructorName}</td>
                        <td>{sec.credits}</td>
                        <td>
                          <div className="bar-wrap">
                            <span style={{ fontSize: 12 }}>
                              {sec.enrolledCount}/{sec.capacity}
                              {sec.waitingCount > 0 ? ` · ${sec.waitingCount} waitlisted` : ''}
                            </span>
                            <div className="bar-track">
                              <div className={`bar-fill ${isFull ? 'full' : ''}`} style={{ width: `${pct}%` }} />
                            </div>
                          </div>
                        </td>
                        <td>
                          {state === 'ENROLLED' && <span className="badge enrolled">ENROLLED</span>}
                          {state === 'WAITLISTED' && <span className="badge waitlisted">WAITLISTED</span>}
                          {state === 'DROPPED' && <span className="badge dropped">DROPPED</span>}
                          {state === 'NONE' && (
                            <span className={`badge ${isFull ? 'full' : 'open'}`}>
                              {isFull ? 'FULL' : 'OPEN'}
                            </span>
                          )}
                        </td>
                        <td>
                          <div className="actions">
                            {state === 'NONE' && !isFull && (
                              <button
                                className="btn btn-primary"
                                disabled={busyKey !== null}
                                onClick={() => handleAction('enroll', sec)}
                              >
                                Enroll
                              </button>
                            )}
                            {state === 'NONE' && isFull && (
                              <button
                                className="btn btn-warn"
                                disabled={busyKey !== null}
                                onClick={() => handleAction('waitlist', sec)}
                              >
                                Join Waitlist
                              </button>
                            )}
                            {state === 'ENROLLED' && (
                              <button
                                className="btn btn-danger"
                                disabled={busyKey !== null}
                                onClick={() => handleAction('drop', sec)}
                              >
                                Drop
                              </button>
                            )}
                            {sec.waitingCount > 0 && (
                              <button className="btn btn-ghost" onClick={() => toggleWaitlist(sec.sectionId)}>
                                {expandedWaitlist === sec.sectionId ? 'Hide Queue' : 'View Queue'}
                              </button>
                            )}
                          </div>
                        </td>
                      </tr>
                      {expandedWaitlist === sec.sectionId && (
                        <tr>
                          <td colSpan={7} className="waitlist-panel">
                            <strong>FIFO Waitlist Queue — {sec.courseCode}-{sec.sectionCode}</strong>
                            {waitlistRows.length === 0 ? (
                              <p className="empty-state">No waiting students.</p>
                            ) : (
                              <table style={{ marginTop: 8 }}>
                                <thead>
                                  <tr>
                                    <th>#</th>
                                    <th>Roll No</th>
                                    <th>Name</th>
                                    <th>Joined At</th>
                                    <th>Status</th>
                                  </tr>
                                </thead>
                                <tbody>
                                  {waitlistRows.map((w) => (
                                    <tr key={w.waitlistId}>
                                      <td className="mono">{w.fifoPosition}</td>
                                      <td className="mono">{w.rollNumber}</td>
                                      <td>{w.firstName}</td>
                                      <td>{new Date(w.joinedAt).toLocaleString()}</td>
                                      <td>
                                        <span className="badge waitlisted">{w.status}</span>
                                      </td>
                                    </tr>
                                  ))}
                                </tbody>
                              </table>
                            )}
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  );
                })}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {tab === 'timetable' && (
        <section className="card">
          <div className="card-header">
            <div>
              <h2>Weekly Timetable — {selectedStudent?.rollNumber}</h2>
              <p className="subtitle">Ordered chronologically using PostgreSQL <code>array_position()</code>.</p>
            </div>
          </div>
          {timetable.length === 0 ? (
            <p className="empty-state">No enrolled meetings yet for this semester.</p>
          ) : (
            <div className="week-grid">
              {DAYS.map((day) => {
                const slots = timetable.filter((t) => t.dayOfWeek === day);
                return (
                  <div className="day-col" key={day}>
                    <div className="day-title">{day}</div>
                    {slots.length === 0 ? (
                      <div style={{ fontSize: 12, color: '#94a3b8' }}>No classes</div>
                    ) : (
                      slots.map((s, idx) => (
                        <div className="slot-card" key={idx}>
                          <div className="slot-time">
                            {s.startTime.slice(0, 5)} – {s.endTime.slice(0, 5)}
                          </div>
                          <div className="slot-course">
                            {s.courseCode}-{s.sectionCode}
                          </div>
                          <div className="slot-room">Room {s.room}</div>
                        </div>
                      ))
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </section>
      )}

      {tab === 'transcript' && transcript && (
        <>
          <div className="stats-grid">
            <div className="stat-box">
              <div className="stat-label">Student</div>
              <div className="stat-value" style={{ fontSize: 22 }}>{transcript.rollNumber}</div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Cumulative GPA</div>
              <div className="stat-value">{Number(transcript.cumulativeGpa).toFixed(2)}</div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Completed Credits</div>
              <div className="stat-value">{transcript.totalCredits}</div>
            </div>
          </div>

          <section className="card">
            <h2>Completed Course History</h2>
            {transcript.courses.length === 0 ? (
              <p className="empty-state">No completed courses recorded yet.</p>
            ) : (
              <div className="table-wrap" style={{ marginTop: 10 }}>
                <table>
                  <thead>
                    <tr>
                      <th>Semester</th>
                      <th>Course</th>
                      <th>Title</th>
                      <th>Credits</th>
                      <th>Grade</th>
                      <th>Grade Points</th>
                    </tr>
                  </thead>
                  <tbody>
                    {transcript.courses.map((c, idx) => (
                      <tr key={idx}>
                        <td>{c.academicYear} {c.term}</td>
                        <td className="mono">{c.courseCode}</td>
                        <td>{c.courseName}</td>
                        <td>{c.credits}</td>
                        <td><span className="badge open">{c.finalGrade}</span></td>
                        <td className="mono">{Number(c.gradePoints).toFixed(2)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}

      {tab === 'analytics' && analytics && (
        <>
          <div className="stats-grid">
            <div className="stat-box">
              <div className="stat-label">Open Sections</div>
              <div className="stat-value">{analytics.sections.length}</div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Active Enrollments</div>
              <div className="stat-value">
                {analytics.sections.reduce((acc, s) => acc + s.enrolledCount, 0)}
              </div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Total Waitlisted</div>
              <div className="stat-value">
                {analytics.sections.reduce((acc, s) => acc + s.waitingCount, 0)}
              </div>
            </div>
          </div>

          <section className="card">
            <h2>Course Demand Ranking (<code>DENSE_RANK()</code>)</h2>
            <div className="table-wrap" style={{ marginTop: 10 }}>
              <table>
                <thead>
                  <tr>
                    <th>Rank</th>
                    <th>Course</th>
                    <th>Title</th>
                    <th>Enrolled</th>
                    <th>Waitlisted</th>
                    <th>Total Demand</th>
                  </tr>
                </thead>
                <tbody>
                  {analytics.demandRanking.map((d) => (
                    <tr key={d.courseCode}>
                      <td className="mono">#{d.demandRank}</td>
                      <td className="mono">{d.courseCode}</td>
                      <td>{d.courseName}</td>
                      <td>{d.enrolled}</td>
                      <td>{d.waitlisted}</td>
                      <td className="mono">{d.totalDemand}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>

          <section className="card">
            <h2>Department Breakdown</h2>
            <div className="table-wrap" style={{ marginTop: 10 }}>
              <table>
                <thead>
                  <tr>
                    <th>Code</th>
                    <th>Department</th>
                    <th>Courses Offered</th>
                    <th>Active Enrollments</th>
                    <th>Distinct Students</th>
                  </tr>
                </thead>
                <tbody>
                  {analytics.departments.map((dep) => (
                    <tr key={dep.departmentCode}>
                      <td className="mono">{dep.departmentCode}</td>
                      <td>{dep.departmentName}</td>
                      <td>{dep.coursesOffered}</td>
                      <td>{dep.activeEnrollments}</td>
                      <td>{dep.distinctStudents}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        </>
      )}
    </div>
  );
}

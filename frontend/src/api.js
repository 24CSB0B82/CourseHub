const JSON_HEADERS = { 'Content-Type': 'application/json' };

async function request(url, options = {}) {
  const res = await fetch(url, options);
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(data.error || `Request failed (${res.status})`);
  }
  return data;
}

export const api = {
  health: () => request('/api/health'),
  students: () => request('/api/students'),
  sections: (studentId) =>
    request(`/api/sections?academicYear=2026-2027&term=ODD${studentId ? `&studentId=${studentId}` : ''}`),
  timetable: (rollNumber) =>
    request(`/api/timetable?rollNumber=${encodeURIComponent(rollNumber)}&academicYear=2026-2027&term=ODD`),
  transcript: (rollNumber) =>
    request(`/api/transcript?rollNumber=${encodeURIComponent(rollNumber)}`),
  waitlist: (sectionId) =>
    request(`/api/waitlist?sectionId=${sectionId}`),
  analytics: () =>
    request('/api/analytics?academicYear=2026-2027&term=ODD'),
  enroll: (studentId, sectionId, asOf) =>
    request('/api/enroll', {
      method: 'POST',
      headers: JSON_HEADERS,
      body: JSON.stringify({ studentId, sectionId, asOf }),
    }),
  joinWaitlist: (studentId, sectionId, asOf) =>
    request('/api/waitlist', {
      method: 'POST',
      headers: JSON_HEADERS,
      body: JSON.stringify({ studentId, sectionId, asOf }),
    }),
  drop: (studentId, sectionId, asOf) =>
    request('/api/drop', {
      method: 'POST',
      headers: JSON_HEADERS,
      body: JSON.stringify({ studentId, sectionId, asOf }),
    }),
};

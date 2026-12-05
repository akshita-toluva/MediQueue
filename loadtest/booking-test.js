// k6 load test for MediQueue. Runs INSIDE the Docker network, straight against the backend container.
// Needs a FRESH database (docker compose down -v): it bootstraps its own admin.
import http from 'k6/http';
import exec from 'k6/execution';
import { check, sleep } from 'k6';

const BASE = __ENV.BASE || 'http://backend:8080';   // "backend" = compose service name
const SECRET = __ENV.SECRET;                         // BOOTSTRAP_SECRET from .env
const PATIENTS = 50;
const JSON_HEADERS = { 'Content-Type': 'application/json' };

export const options = {
  scenarios: {
    // 1) Correctness: 50 patients book the SAME doctor at the same moment
    simultaneous_booking: { executor: 'per-vu-iterations', vus: PATIENTS, iterations: 1, exec: 'book' },
    // 2) Speed: 50 users keep reading their visits and the doctor list for 1 minute
    steady_load: { executor: 'constant-vus', vus: PATIENTS, duration: '1m', startTime: '15s', exec: 'browse' },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],                            // under 1% errors
    'http_req_duration{scenario:steady_load}': ['p(95)<500'],  // 95% of reads under 500 ms
    checks: ['rate==1.0'],                                     // every check must pass
  },
};

const auth = (token) => ({ headers: { ...JSON_HEADERS, Authorization: `Bearer ${token}` } });

// Runs ONCE before the scenarios: admin, one doctor, 50 patients
export function setup() {
  const run = Date.now();
  const admin = http.post(`${BASE}/api/auth/bootstrap-admin`,
    JSON.stringify({ name: 'Load Admin', email: `admin.${run}@k6.test`, password: 'Admin@12345', role: 'ADMIN' }),
    { headers: { ...JSON_HEADERS, 'X-Bootstrap-Secret': SECRET } });
  check(admin, { 'admin bootstrapped': (r) => r.status === 200 });

  const doctorEmail = `doctor.${run}@k6.test`;
  const doc = http.post(`${BASE}/api/auth/admin/register`,
    JSON.stringify({ name: 'Dr Load', email: doctorEmail, password: 'Doctor@12345', role: 'DOCTOR',
      department: 'Cardiology', avgConsultationTime: 10 }),
    auth(admin.json('token')));
  check(doc, { 'doctor created': (r) => r.status === 200 });

  const login = http.post(`${BASE}/api/auth/login`,
    JSON.stringify({ email: doctorEmail, password: 'Doctor@12345' }), { headers: JSON_HEADERS });

  const patients = [];
  for (let i = 0; i < PATIENTS; i++) {
    const p = http.post(`${BASE}/api/auth/register`,
      JSON.stringify({ name: `Patient ${i}`, email: `p${i}.${run}@k6.test`, password: 'Patient@12345', role: 'PATIENT' }),
      { headers: JSON_HEADERS });
    patients.push(p.json('token'));
  }
  return { doctorId: doc.json('doctorId'), doctorToken: login.json('token'), patients };
}

// Scenario 1: each virtual user = one different patient, books once
export function book(data) {
  const token = data.patients[exec.scenario.iterationInTest];   // 0..49, unique per booking
  const res = http.post(`${BASE}/api/appointments/book`,
    JSON.stringify({ doctorId: data.doctorId, symptomDescription: 'fever and cough', redFlags: [] }),
    auth(token));
  check(res, { 'booking accepted': (r) => r.status === 200 });
}

// Scenario 2: realistic reads
export function browse(data) {
  const token = data.patients[(exec.vu.idInTest - 1) % data.patients.length];
  check(http.get(`${BASE}/api/appointments/my`, auth(token)), { 'my visits 200': (r) => r.status === 200 });
  check(http.get(`${BASE}/api/doctors/available`, auth(token)), { 'doctor list 200': (r) => r.status === 200 });
  sleep(1);
}

// Runs ONCE at the end: are the 50 queue positions exactly 1..50, with no duplicates?
export function teardown(data) {
  const res = http.get(`${BASE}/api/doctors/me/queue`, auth(data.doctorToken));
  const positions = res.json('waiting').map((w) => w.queuePosition).sort((a, b) => a - b);
  const unique = new Set(positions).size;
  console.log(`QUEUE: ${positions.length} waiting, ${unique} unique positions, min ${positions[0]}, max ${positions[positions.length - 1]}`);
  check(positions, {
    'all 50 bookings in the queue': (p) => p.length === PATIENTS,
    'no duplicate positions': () => unique === PATIENTS,
    'positions are exactly 1..50': (p) => p.every((v, i) => v === i + 1),
  });
}
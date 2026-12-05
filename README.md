# MediQueue — Hospital OPD Queue Management System

**Live:** https://mediqueue-akshita.duckdns.org  ·  **Stack:** Java 21 · Spring Boot 4 · React 19 · PostgreSQL · Valkey (Redis) · WebSockets · Docker · AWS

MediQueue runs a hospital outpatient (OPD) queue end to end: patients book a visit and watch their place in line update live, doctors call patients in priority order, and admins see department load, no-show rates and how accurate the wait-time estimates really are.

> Try it: register as a patient on the live site and book a visit.

---

## Features

**Patient portal**
- Book a visit by department and doctor; live queue position over WebSockets (no refresh)
- Red-flag triage checklist (e.g. heavy bleeding, chest pain) — any tick moves the visit to the front
- Wait-time estimate per visit; read approved discharge summaries after the visit

**Doctor portal**
- Live queue: call next, complete, mark no-show, change priority (every change audit-logged)
- Sees *why* a visit is urgent (the red flags the patient ticked)
- Discharge summary with optional AI diet suggestions — visible to the patient **only after the doctor approves**

**Admin portal**
- Create doctor and admin accounts (fixed department list)
- Dashboard: department load, peak hours, 30-day no-show rates, wait-time estimate accuracy (Recharts)

---

## Architecture

```mermaid
flowchart LR
    B["Browser<br/>React SPA"] -->|HTTPS| C["Caddy<br/>TLS · reverse proxy"]
    C -->|static files| R["React build"]
    C -->|/api/*| S["Spring Boot API"]
    C -->|/ws/* STOMP WebSocket| S
    S --> P[("PostgreSQL<br/>Flyway migrations")]
    S --> V[("Valkey<br/>cache · token blocklist · rate limits")]
    S -->|diet suggestions only| G["Gemini API<br/>(Spring AI)"]
```

All four services run with Docker Compose on one AWS EC2 instance (Mumbai). Caddy obtains and renews the Let's Encrypt certificate automatically; the database and cache are not exposed to the internet.

---

## Engineering decisions

| Problem | Decision |
|---|---|
| Two patients booking the same doctor at the same moment could get the same queue position | Pessimistic row lock on the doctor (`SELECT … FOR UPDATE`) serialises bookings per doctor. **Load-tested: 50 simultaneous bookings → 50 unique positions** |
| Emergency triage must be explainable and consistent | Deterministic rules, not an AI model: a structured red-flag checklist plus a keyword backup on free text. Over-triage is the safe failure — a doctor can downgrade in one logged click |
| Wait-time estimates | Computed from the doctor's own recent consultation times (recency-weighted, outliers dropped, discounted by the no-show rate); formula fallback when there is no history. The estimate shown at booking is frozen, so the admin dashboard measures real accuracy (within ±10 min, average miss, bias) |
| Where AI is (and isn't) used | Only for advisory diet suggestions in the discharge summary: 20 s timeout, doctor approval required, disclaimer always shown, every call and every patient view audit-logged |
| Schema changes | Flyway versioned migrations; Hibernate only validates (`ddl-auto=validate`) |
| Security | JWT with server-side revocation (logout), role-based access, token-bucket rate limiting on login and admin bootstrap, WebSocket origin check, secrets only via environment variables |
| Data safety | Nightly `pg_dump` backups with 14-day retention (`deploy/backup.sh`), restore tested |

Data structures used: min-heap priority queue (call order), sliding-window no-show tracker (30 days), HashMap + Redis doctor-availability cache.

---

## Testing

| Layer | What | Result |
|---|---|---|
| Unit / integration | JUnit 5 + Mockito, Spring context and concurrency tests | 97 tests, run in GitHub Actions CI on every PR |
| API regression | Postman suite (run with Newman) | 293 assertions |
| Load | k6 (`loadtest/booking-test.js`) | 50 concurrent bookings → 0 duplicate positions; 50 concurrent users → **p95 45 ms, 0% errors** |

---

## Run locally

Requires Docker Desktop.

```bash
git clone https://github.com/akshita-toluva/MediQueue.git
cd MediQueue
# create .env with: DB_PASSWORD, JWT_SECRET, BOOTSTRAP_SECRET, GEMINI_API_KEY (optional), DOMAIN=localhost
docker compose up --build
```

Open https://localhost (accept the local certificate warning). Create the first admin once with `POST /api/auth/bootstrap-admin` and the `X-Bootstrap-Secret` header.

Run the load test against the running stack:

```bash
docker run --rm --network mediqueue_default -v "$PWD/loadtest:/scripts" -e SECRET=<BOOTSTRAP_SECRET> grafana/k6 run /scripts/booking-test.js
```

---

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4, Spring Security, JWT, Spring Data JPA, Flyway, Spring AI |
| Frontend | React 19, Vite, Tailwind CSS 4, Recharts, STOMP over WebSocket |
| Data | PostgreSQL 16, Valkey 8 |
| Testing | JUnit 5, Mockito, Postman/Newman, k6 |
| DevOps | Docker (multi-stage builds), Docker Compose, Caddy, GitHub Actions, AWS EC2 |

## Known limitations

- Single server: no horizontal scaling or managed database
- Live updates use Spring's in-memory STOMP broker (fine for one instance)
- The AI suggestions are advisory and depend on an external API; the rest of the app works without it
# MediQueue — Hospital OPD Queue Management System

**Live:** https://mediqueue-akshita.duckdns.org  ·  **Stack:** Java 21 · Spring Boot 4 · React 19 · PostgreSQL · Valkey (Redis) · WebSockets · Docker · AWS · Spring AI · MCP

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
- **Ask analytics** (AI agent): ask questions like "Which department had the most no-shows this month?" — answered from the real analytics through read-only tools

---

## Architecture

```mermaid
flowchart TB
  subgraph Clients
    U["Patient / Doctor / Admin<br/>React 19 SPA"]
    MC["MCP client<br/>e.g. MCP Inspector"]
  end

  subgraph EC2["AWS EC2 · Docker Compose"]
    CADDY["Caddy<br/>auto-HTTPS · serves React<br/>proxies /api and /ws"]

    subgraph APP["Spring Boot 4 backend · Java 21"]
      SEC["Security filter chain<br/>JWT + revocation check · role rules<br/>Bucket4j rate limits"]
      REST["REST controllers<br/>auth · appointments · patient · doctor · admin"]
      WS["STOMP WebSocket broker<br/>live queue positions<br/>JWT checked on CONNECT"]
      AGENT["Admin AI agent<br/>/api/admin/agent/chat"]
      MCPS["MCP server<br/>/api/mcp"]
      TOOLS["Audited read-only tools<br/>admin check · rate limit · audit row"]
      SVC["Services<br/>booking with row lock · rule-based triage<br/>wait-time estimates · discharge summaries"]
      DSA["DSA layer<br/>min-heap call order · sliding-window no-shows<br/>HashMap doctor cache"]
      JOB["Scheduled job<br/>closes stale visits at 00:05 IST"]
    end

    PG[("PostgreSQL 16<br/>Flyway migrations · audit tables")]
    VK[("Valkey 8<br/>doctor availability · revoked tokens")]
    BK["Nightly pg_dump backup<br/>14-day retention"]
  end

  GEM["Google Gemini API<br/>diet suggestions · admin agent"]
  CI["GitHub Actions<br/>all tests on every PR"]

  U -->|HTTPS| CADDY
  MC -->|HTTPS + admin JWT| CADDY
  CADDY -->|/api| SEC
  CADDY -->|/ws| WS
  SEC --> REST
  SEC --> AGENT
  SEC --> MCPS
  REST --> SVC
  SVC --> DSA
  SVC -->|push queue updates| WS
  AGENT <-->|prompt and tool calls| GEM
  AGENT --> TOOLS
  MCPS --> TOOLS
  TOOLS -->|read-only| SVC
  SVC --> PG
  SVC --> VK
  DSA --> VK
  SVC -->|diet suggestion| GEM
  JOB --> SVC
  PG -.-> BK
  CI -.->|tests the code that is deployed| APP
```

**How it would scale** (today: one instance, by design)
- **Stateless API:** JWT auth, no server sessions, so more backend instances can run behind a load balancer.
- **What must change first:** the in-memory STOMP broker → a shared broker (RabbitMQ/ActiveMQ relay) so every instance sees queue updates; the in-memory rate limiter → Bucket4j on Valkey so limits are shared.
- **Booking correctness holds:** the per-doctor row lock is in PostgreSQL, so it stays correct with many instances.
- **Database:** managed PostgreSQL with a read replica for admin analytics; off-server backups.


## Engineering decisions

| Problem | Decision |
|---|---|
| Two patients booking the same doctor at the same moment could get the same queue position | Pessimistic row lock on the doctor (`SELECT … FOR UPDATE`) serialises bookings per doctor. **Load-tested: 50 simultaneous bookings → 50 unique positions** |
| Emergency triage must be explainable and consistent | Deterministic rules, not an AI model: a structured red-flag checklist plus a keyword backup on free text. Over-triage is the safe failure — a doctor can downgrade in one logged click |
| Wait-time estimates | Computed from the doctor's own recent consultation times (recency-weighted, outliers dropped, discounted by the no-show rate); formula fallback when there is no history. The estimate shown at booking is frozen, so the admin dashboard measures real accuracy (within ±10 min, average miss, bias) |
| Where AI is (and isn't) used | Never for safety decisions (triage is rule-based). Used for (1) advisory diet suggestions — 20 s timeout, doctor approval, disclaimer, audit-logged; (2) the admin analytics agent — read-only, admin-only tools, every tool call audit-logged |
| Schema changes | Flyway versioned migrations; Hibernate only validates (`ddl-auto=validate`) |
| Security | JWT with server-side revocation (logout), role-based access, token-bucket rate limiting on login and admin bootstrap, WebSocket origin check, secrets only via environment variables |
| Data safety | Nightly `pg_dump` backups with 14-day retention (`deploy/backup.sh`), restore tested |

Data structures used: min-heap priority queue (call order), sliding-window no-show tracker (30 days), HashMap + Redis doctor-availability cache.

---

## AI Admin Agent & MCP

Admins can ask analytics questions in plain English ("Ask analytics" on the dashboard). The same five tools are also exposed as an **MCP server** at `/api/mcp`, so any MCP client (e.g. MCP Inspector) can use them with an admin JWT.

- **Tools:** today's department load, peak booking hours, no-show rates, average wait, wait-estimate accuracy. Aggregates per department only; `days` limited to 1–90; no free-text or SQL input.
- **Read-only:** tools only call `AdminService` (`@Transactional(readOnly = true)`).
- **Admin-only:** no token → 401, PATIENT/DOCTOR → 403 on both the chat endpoint and `/api/mcp`; the tool wrapper checks the role again.
- **Audit-logged:** every tool call (in-app or MCP, success or failure) writes one row to `admin_tool_audit`: admin, channel, tool, arguments, result, duration, time.
- **Connect:** `npx @modelcontextprotocol/inspector` → Streamable HTTP → `http://localhost:8080/api/mcp` → header `Authorization: Bearer <admin JWT>`.

---

## Testing

| Layer | What | Result                                                                                         |
|---|---|------------------------------------------------------------------------------------------------|
| Unit / integration | JUnit 5 + Mockito, Spring context and concurrency tests | 102 tests, run in GitHub Actions CI on every PR                                                |
| API regression | Postman suite (run with Newman) | 293 assertions                                                                                 |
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
| Backend | Java 21, Spring Boot 4, Spring Security, JWT, Spring Data JPA, Flyway, Spring AI (Gemini, tool calling), MCP server |
| Frontend | React 19, Vite, Tailwind CSS 4, Recharts, STOMP over WebSocket |
| Data | PostgreSQL 16, Valkey 8 |
| Testing | JUnit 5, Mockito, Postman/Newman, k6 |
| DevOps | Docker (multi-stage builds), Docker Compose, Caddy, GitHub Actions, AWS EC2 |

## Known limitations

- Single server: no horizontal scaling or managed database
- Live updates use Spring's in-memory STOMP broker (fine for one instance)
- The AI suggestions are advisory and depend on an external API; the rest of the app works without it
- AI admin agent: read-only and aggregates only; the model can misread or mis-summarise numbers (answers carry a disclaimer); no conversation memory
- MCP over HTTP uses the app's JWT (24 h) — no OAuth flow, so clients that need OAuth (e.g. Claude Desktop custom connectors) need a bridge such as `mcp-remote`
- Spring AI 2.0.2 marks `toolCallbacks(...)` as deprecated; to be updated when upgrading Spring AI
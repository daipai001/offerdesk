# OfferDesk — Public Case Study

## Summary

OfferDesk is a job-search workspace for WeChat mini-program users and an operations console for administrators. It turns raw job descriptions into structured requirements, produces evidence-backed match reports, manages resume versions, and tracks applications from first application through interview and offer.

- **Live:** https://myhyw.asia (health: `GET /api/v1/health/ready`)
- **Repo:** https://github.com/daipai001/offerdesk (MIT)
- **Stack:** Java 21, Spring Boot 4.0.10 / Spring Framework 7.0.11, MyBatis, MySQL 8, Redis, Vue 3, native WeChat mini program, Docker Compose, GitHub Actions.

## The problem

Job seekers juggle JD text in screenshots/links, multiple resume versions, match judgments, and follow-up tasks across spreadsheet/notes. A generic AI chat answer is hard to audit and often ignores hard gates (degree, years, location) or invents experience. On the operator side, changing matching rules or user support actions needs permissions, audit trails, and safe handling of personal data.

OfferDesk splits the problem into a deterministic matching core, an optional AI explanation layer, and an admin console with explicit operations.

## What was built

### User-facing loop

- Capture jobs from manual entry, links, or screenshots (SSRF/URL validation, size limits, parse status tracking).
- Parse JDs into requirements with rule/LLM engines, confidence, and edit/split/merge operations.
- Manage resume assets and immutable resume versions; AI resume optimization and file import (PDF/DOCX/TXT/MD) with rule fallback.
- Match engine: hard gates, weighted coverage, evidence and capped scores; reports are immutable snapshots.
- Application pipeline with a strict status machine, interviews, reviews, task reminders, career direction, and statistics.
- Data rights: scoped export, deletion with a cooling period, self-cancel, WeChat step-up confirmation, and AI consent/privacy controls.

### Admin console

- RBAC with permission checks at interceptor + service layers.
- Admin login hardening: captcha, account lockout, access/refresh rotation, session revocation, TOTP MFA for high-risk operations.
- Audit log query/CSV export (formula-injection guarded), user operations, data requests, rules drafts/publish/rollback, parse task checks, match review, career taxonomy, AI budget and system settings.
- Database backup status + manual backup; optional encrypted OSS offsite backup.

## Engineering decisions and trade-offs

| Decision | Why | Trade-off |
|---|---|---|
| Modular monolith | Solo maintenance, one transaction boundary, simple deployment | Less independent scaling than services |
| Rule-first matching + AI explanation | Scores stay deterministic/reproducible; AI only explains and suggests, never recalculates | More domain code; prompt/JSON validation needed |
| AI gate (consent + budget + fallback) | Prevent surprise cost or external data sharing; keep features usable when AI is off | Some features degrade to rule-based output |
| Separate user/admin JWT keys and sessions | Prevent mini-program tokens from reaching `/admin/**`; support instant session revocation | Two auth stacks |
| Remove Swagger UI webjar, keep API-only Springdoc | Bundled DOMPurify triggered OWASP findings; production already disabled Springdoc | Developers use snapshots in `docs/contracts/` |
| 70% coverage with focus on risk | Tests on auth/MFA, deletion, backup, imports, job lifecycle, application state machine, match scoring, resume versions and real MySQL/Redis integration | Not a "high coverage" claim; some smaller helper/client branches remain uncovered |
| Spring Boot 4.0.10 + Spring Framework 7.0.11 | Cleared three Spring 6.2 advisories and removed `backend/osv-scanner.toml`; restored `spring-boot-restclient` after Boot 4 starter split | Business code kept on Jackson 2 via `spring-boot-jackson2` + `preferred-json-mapper=jackson2`; migrating to Jackson 3 is a separate refactor |

## Delivery & operations

- GitHub Actions: CI (backend tests incl. Docker-based MySQL/Redis Testcontainers, admin tests/build, DB init smoke, Docker build, full Compose health check, mini-program syntax), CD (SSH deploy with health check/rollback), Security (OSV + npm audit).
- Docker Compose deployment with Nginx TLS, MySQL 8, Redis, `db-init` migrations, persistent data volume.
- Backups encrypted locally with AES-GCM; optional OSS offsite copy with retention cleanup and a documented restore drill.
- Admin MFA: code and UI are deployed; the production admin must bind a real Authenticator before high-risk operations are enabled.

## Measurements

See [`metrics.md`](metrics.md) for test counts, coverage, security posture, and deployment facts. Headline numbers as of 2026-12-17:

- **522 backend tests** (0 failures; 4 real MySQL/Redis Testcontainers tests including full Spring Boot 4 context smoke run in CI and skip locally without Docker), **16 admin-web tests**
- **70.0% instruction / 68.3% line / 56.6% branch** coverage
- `ApplicationServiceImpl` 98.3%, `MatchServiceImpl` 96.4%, `ResumeServiceImpl` 97.5% instruction coverage
- `Security` workflow passing with OSV-Scanner v2.8.0 + npm audit; 0 affected runtime packages without exceptions

## What I would do next

1. Evaluate migrating business code from the Jackson 2 compatibility layer to Jackson 3 and remove the dual-Jackson auto-configuration.
2. Collect feedback from a small cohort of real job seekers; measure parse accuracy, report usefulness, and task completion before making any growth claims.
3. Add a small sanitized demo environment with a seeded synthetic account and scheduled reset.
4. Keep raising coverage on the remaining smaller helper and client branches.

## Screenshots

Sanitized screenshots were copied from the synthetic prototype source in `docs/prototype/png-app/` and contain no production user data. They are stored in `docs/showcase/assets/`.

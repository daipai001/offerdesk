# OfferDesk — Measured Engineering Metrics

All figures below were measured from the repository on **2026-12-17** (local + GitHub Actions runs). They are self-reported test/build metrics, not production load or business-growth claims.

## Repository & deployment

| Item | Value |
|---|---|
| License | MIT |
| Live site | https://myhyw.asia (health: `/api/v1/health/ready`) |
| Deployment | Single 2C4G server, Docker Compose + Nginx + HTTPS |
| Runtime | Java 21, Spring Boot 3.5.16, MyBatis, MySQL 8, Redis |
| Clients | Native WeChat mini program (18 pages), Vue 3 + Vite + Element Plus admin console (11 views) |
| CI/CD | GitHub Actions `CI`, `CD`, `Security` workflows; Dependabot for Maven/npm/Actions |
| Database changes | Versioned SQL migrations + `db-init` smoke job in CI |

## Test & coverage metrics

Measured with `mvn -B test` in `backend/` (JaCoCo report in `target/site/jacoco/` and uploaded as the `offerdesk-jacoco` CI artifact):

| Metric | Value |
|---|---:|
| Backend tests | **426** passing, 1 Testcontainers test skipped locally |
| Admin-web tests | **16** passing (Vitest) |
| Backend instruction coverage | **63.9%** |
| Backend line coverage | **62.8%** |
| Backend branch coverage | **49.8%** |

Interpretation: coverage is mid-60s with deliberate tests on high-risk service flows (auth/MFA, account deletion, permissions, AI gates, backup/offsite backup, import parsing, admin read/write paths, job lifecycle and resume optimization). It is **not** a "high coverage" project; remaining lower-coverage areas are large application/match/resume services.

Coverage history in this repo: 41.2% → 45.1% → 55.9% → **63.9%** instruction coverage across the 2026-12 hardening rounds. In the latest round, `JobServiceImpl` rose from 0% to **97.0%** instruction coverage and `ResumeOptimizationServiceImpl` from 0% to **97.6%**.

## Security & operations

- **Admin auth:** BCrypt password hashing, captcha, login lockout, short-lived admin JWT + refresh rotation, session revocation, TOTP MFA with single-use 5-minute ticket and high-risk operation enforcement.
- **RBAC & audit:** permission codes checked in both interceptor and service layers; admin write/login/export actions are audited.
- **Data protection:** AI consent gate + budget/usage accounting; desensitization before external AI; scoped export and account deletion with step-up verification.
- **Dependency security:**
  - Weekly `Security` workflow runs **OSV-Scanner v2.8.0** against backend Maven dependencies and `npm audit --omit=dev --audit-level=high` against the admin console.
  - Spring Boot BOM versions overridden to patched releases for Jackson, Tomcat, Netty, OpenTelemetry, Commons Lang, Log4j and BouncyCastle.
  - Three Spring Framework 6.2.19 advisories that are fixed only in Spring 7 / Spring Boot 4 are explicitly recorded with reason and expiry in `backend/osv-scanner.toml` (until 2027-03-31) rather than silently suppressed.
  - Swagger UI was removed from runtime dependencies; API contracts are exported to `docs/contracts/`.
- **Backups:** daily `mysqldump` → gzip → AES-GCM encryption (`03:20 Asia/Shanghai`), retention from admin settings; optional Aliyun OSS offsite upload with explicit failure semantics (local backup is kept, error surfaced) and documented restore drill in `docs/deployment.md`.
- **Production MFA status:** TOTP code and UI are deployed; the production admin account still needs to complete binding in 「系统设置 → 我的账号安全」 with a real Authenticator before high-risk operations are available.

## Known limitations (honest notes)

- No real-user growth, retention, or revenue metrics are claimed; the project has not been validated with a large user cohort.
- OfferDesk is a modular monolith, not microservices; this is an intentional trade-off for a solo-maintained deployment.
- Full Spring Boot 4 migration is pending; it is required to clear the remaining three Spring Framework advisories without exceptions.
- Real WeChat mini-program regression runs only when a self-hosted runner is available; CI otherwise runs syntax checks and Playwright/browser tests where applicable.
- Screenshots in `docs/showcase/assets/` are generated from the synthetic prototype dataset (`docs/prototype/png-app/`), not production accounts.

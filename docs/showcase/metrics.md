# OfferDesk — Measured Engineering Metrics

All figures below were measured from the repository on **2026-12-17** (local + GitHub Actions runs). They are self-reported test/build metrics, not production load or business-growth claims.

## Repository & deployment

| Item | Value |
|---|---|
| License | MIT |
| Live site | https://myhyw.asia (health: `/api/v1/health/ready`) |
| Deployment | Single 2C4G server, Docker Compose + Nginx + HTTPS |
| Runtime | Java 21, Spring Boot 4.0.10 / Spring Framework 7.0.11, MyBatis Spring Boot Starter 4.1.0, MySQL 8, Redis |
| Clients | Native WeChat mini program (18 pages), Vue 3 + Vite + Element Plus admin console (11 views) |
| CI/CD | GitHub Actions `CI`, `CD`, `Security` workflows; Dependabot for Maven/npm/Actions |
| Database changes | Versioned SQL migrations + `db-init` smoke job in CI |

## Test & coverage metrics

Measured with `mvn -B verify` in `backend/` (JaCoCo report in `target/site/jacoco/` and uploaded as the `offerdesk-jacoco` CI artifact):

| Metric | Value |
|---|---:|
| Backend tests | **522** passing (0 failures; 4 real MySQL/Redis Testcontainers tests skip locally when Docker is unavailable and run in GitHub Actions CI) |
| Admin-web tests | **16** passing (Vitest) |
| Backend instruction coverage | **70.0%** |
| Backend line coverage | **68.3%** |
| Backend branch coverage | **56.6%** |

Interpretation: coverage is now ~70% instruction / ~68% line with deliberate tests on high-risk service flows (auth/MFA, account deletion, permissions, AI gates, backup/offsite backup, import parsing, admin read/write paths, job lifecycle, resume optimization, application state machine, match gates/scoring, and resume/version lifecycle). The latest round lifted the three previously weak large services: `ApplicationServiceImpl` **98.3%**, `MatchServiceImpl` **96.4%**, `ResumeServiceImpl` **97.5%** instruction coverage, and added real MySQL 8.4 + Redis 7 Testcontainers integration tests, including a full `@SpringBootTest` context smoke covering Boot 4 production defaults, health/readiness and Jackson 2 configuration. Remaining gaps are concentrated in smaller helper/client branches rather than the large application/match/resume services.

Coverage history in this repo: 41.2% → 45.1% → 55.9% → 63.9% → **70.0%** instruction coverage across the 2026-12 hardening rounds. In the previous round, `JobServiceImpl` rose from 0% to **97.0%** instruction coverage and `ResumeOptimizationServiceImpl` from 0% to **97.6%**.

## Security & operations

- **Admin auth:** BCrypt password hashing, captcha, login lockout, short-lived admin JWT + refresh rotation, session revocation, TOTP MFA with single-use 5-minute ticket and high-risk operation enforcement.
- **RBAC & audit:** permission codes checked in both interceptor and service layers; admin write/login/export actions are audited.
- **Data protection:** AI consent gate + budget/usage accounting; desensitization before external AI; scoped export and account deletion with step-up verification.
- **Dependency security:**
  - Weekly `Security` workflow runs **OSV-Scanner v2.8.0** against backend Maven dependencies and `npm audit --omit=dev --audit-level=high` against the admin console.
  - Backend runs **Spring Boot 4.0.10 / Spring Framework 7.0.11**, which cleared the three Spring Framework 6.2 advisories; `backend/osv-scanner.toml` was removed and OSV scan of the 150 runtime packages reports **0 affected** without exceptions.
  - Spring Boot 3 BOM overrides for Jackson/Tomcat/Netty/Commons Lang/Log4j were removed; only OpenTelemetry `1.69.0` (Boot 4.0.10 manages 1.55.0 with two advisories) and BouncyCastle `1.87` (transitive via Aliyun OSS) are pinned explicitly.
  - Business code stays on Jackson 2 through `spring-boot-jackson2` and `spring.http.converters.preferred-json-mapper: jackson2`; `JacksonBoot4SmokeTest` guards the HTTP/JSON behavior.
  - Swagger UI was removed from runtime dependencies; API contracts are exported to `docs/contracts/`.
- **Backups:** daily `mysqldump` → gzip → AES-GCM encryption (`03:20 Asia/Shanghai`), retention from admin settings; optional Aliyun OSS offsite upload with explicit failure semantics (local backup is kept, error surfaced) and documented restore drill in `docs/deployment.md`.
- **Production MFA status:** TOTP code and UI are deployed; the production admin account still needs to complete binding in 「系统设置 → 我的账号安全」 with a real Authenticator before high-risk operations are available.

## Known limitations (honest notes)

- No real-user growth, retention, or revenue metrics are claimed; the project has not been validated with a large user cohort.
- OfferDesk is a modular monolith, not microservices; this is an intentional trade-off for a solo-maintained deployment.
- Business code remains on Jackson 2 while Boot 4/springdoc bring Jackson 3 transitively; migrating business code to Jackson 3 is deferred as a separate refactor.
- Real MySQL/Redis integration tests require Docker and run in GitHub Actions; local runs without Docker skip the four Testcontainers tests.
- Real WeChat mini-program regression runs only when a self-hosted runner is available; CI otherwise runs syntax checks and Playwright/browser tests where applicable.
- Screenshots in `docs/showcase/assets/` are generated from the synthetic prototype dataset (`docs/prototype/png-app/`), not production accounts.

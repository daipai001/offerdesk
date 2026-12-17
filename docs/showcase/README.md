# OfferDesk Public Showcase Plan

This document defines what can be published when OfferDesk is used as a public portfolio project, and how to keep production user data out of the showcase.

## 1. Goal

Publish a credible, reproducible case study without exposing:

- real users, resumes, JDs, applications, interviews, or AI prompts;
- production credentials, `.env` files, database dumps, SSH keys, or server IPs;
- admin sessions, audit logs, or internal operational data.

The public repo may contain source code, architecture, sanitized screenshots, demo seed data, and engineering metrics.

## 2. Safe to publish

- Architecture diagrams, module boundaries, API contracts, and database schema (no data).
- Source code after a secret scan.
- Screenshots generated from the prototype or a dedicated demo deployment.
- Test counts, CI results, coverage reports, and performance numbers clearly labeled as local/self-run.
- Deployment topology at the domain level (`https://myhyw.asia`), not server IPs or SSH paths.
- Demo account credentials only if the account is isolated, read-only, and reset on a schedule.

## 3. Never publish

- `.env`, `application-local.yml`, backup files, database dumps, OSS keys, JWT secrets, WeChat secrets, AI keys.
- Real `openid` / `unionid`, phone numbers, emails, ID numbers, avatars, or resume originals.
- Raw JD text or resume text copied from production.
- Admin audit logs, deletion tickets, export files, or notification consent records.
- Production server IP, SSH key path, panel URL, or sudo/deployment commands containing credentials.
- Screenshots with browser tabs, bookmarks, account menus, or notification popups that reveal identity.

## 4. Demo environment

Use a separate demo deployment or a dedicated demo account:

1. Create a `demo` user via the normal registration flow.
2. Seed only synthetic data: companies such as `Acme Labs`, `Northwind`, `Example Corp`; resumes with fictional names.
3. Disable outbound WeChat subscription messages and external AI, or use a mock AI profile.
4. Make the demo account read-only where possible; never give it admin permissions.
5. Reset the demo database on a schedule and rotate the demo password.
6. Keep the public admin console behind authentication; provide screenshots instead of live admin access.

Suggested seed data command (local/demo only):

```bash
mysql --default-character-set=utf8mb4 -uroot -p offerdesk \
  < docs/migrations/manual/seed-demo-data.sql
```

## 5. Screenshot redaction workflow

1. Prefer screenshots from `docs/prototype/png-app/`; they contain no production data.
2. If using the demo deployment, use a clean browser profile with no bookmarks, extensions, or saved passwords.
3. Replace names, emails, phones, company names, and JD text with synthetic values before capture; do not rely on blur alone.
4. Crop out browser chrome, URL query strings, account menus, and notification badges.
5. Remove EXIF metadata:
   - Windows: `exiftool -all= image.png`
   - or re-export through a tool that strips metadata.
6. Review every image at 200% zoom for small text, avatars, and browser autofill.
7. Store only the sanitized copies under `docs/showcase/assets/`.

## 6. Repository checklist

- [ ] Run a secret scan over the working tree and full Git history.
- [x] Confirm `.env`, backups, local configs, and admin bootstrap SQL are ignored.
- [x] Add `LICENSE` (MIT), `SECURITY.md`, and a support/contact section.
- [x] Add English README first screen and Mermaid architecture diagram (plus PNG/SVG fallback).
- [x] Add 5 sanitized screenshots under `docs/showcase/assets/` (from synthetic prototype source). Demo GIF is deferred.
- [x] Add measured metrics only: [`metrics.md`](metrics.md) records test counts, coverage, CI/security posture, and deployment facts; no unverified claims.
- [x] Verify the live site and health endpoint before publishing.
- [ ] Enable GitHub secret scanning, Dependabot alerts, and branch protection.
- [ ] Tag a release (for example `v1.0.0-showcase`) so the showcased commit is stable.

## 9. Published showcase index

- [`case-study.md`](case-study.md) — problem, implementation, engineering trade-offs, next steps
- [`metrics.md`](metrics.md) — measured test/coverage/security/deployment facts and limitations
- `assets/` — architecture diagram (PNG/SVG) and sanitized prototype screenshots:
  - `offerdesk-today.png`
  - `offerdesk-jobs.png`
  - `offerdesk-match-report.png`
  - `offerdesk-resume.png`
  - `offerdesk-insights.png`

Demo data note: `docs/migrations/manual/seed-demo-data.sql` is intended for a local/demo database only. It seeds synthetic profile/rule data for a demo account; do not run it against production and do not publish real account identifiers.

## 7. Suggested public case-study structure

```text
README.md                 # English first screen, live links, architecture
docs/showcase/
  README.md               # this plan
  architecture.md         # deeper component and data-flow notes
  assets/                 # sanitized screenshots / GIF
  metrics.md              # test, coverage, latency, deployment facts
```

Recommended README order:

1. One-line product description.
2. Live demo + demo account policy.
3. Architecture diagram.
4. Three differentiators (matching gates, data rights, AI privacy).
5. Measured engineering evidence.
6. Quick start and test commands.
7. Security and license.

## 8. Rollback

If anything sensitive is discovered after publication:

1. Make the repository private immediately.
2. Rotate exposed credentials and invalidate sessions.
3. Remove the sensitive commit from the current branch; rewrite history only after coordinating with collaborators.
4. Re-run secret scanning and review the public diff.
5. Publish a short incident note if user data or credentials were exposed.

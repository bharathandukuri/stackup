# Production & Deployment Guide

StackUp runs in production as a single-host Docker Compose stack ([`compose.prod.yaml`](../compose.prod.yaml)) fronted by **Caddy**, with prebuilt container images published to Docker Hub and optionally deployed automatically to AWS EC2 via GitHub Actions + AWS Systems Manager (SSM).

## Architecture Overview

```text
Internet (:80 / :443)
  └── caddy (caddy:2-alpine)
        └── web-client (nginx:1.30.9, port 8080)
              ├── /       ──► static React SPA (/usr/share/nginx/html)
              ├── /api/   ──► assessment-service:8080 (rewrites /api/* → /*)
              └── /api/actuator ──► 404 (blocked externally)
                    └── assessment-service (eclipse-temurin:25-jre-alpine)
                          ├── postgres:5432 (internal Docker network only)
                          └── redis:6379    (internal Docker network only)
```

Key production security defaults:

- `postgres` and `redis` expose **no host ports** (`ports: !reset []` in [`compose.prod.yaml`](../compose.prod.yaml)).
- [`services/web-client/nginx.conf`](../services/web-client/nginx.conf) blocks external access to `/api/actuator*` (`404`) and preserves Caddy's `X-Forwarded-Proto` header when forwarding `/api/` requests to `assessment-service`.
- `assessment-service` runs with `SPRING_PROFILES_ACTIVE=prod`, hiding Actuator health component details from unauthenticated responses (`show-details=never`).
- See [Nginx Reverse Proxy Limits](nginx-proxy.md) for payload size and timeout tuning.

---

## Option 1: Self-Hosted Docker Compose

Use this path on any Linux host or VM with Docker and Docker Compose (or `task` installed).

### 1. Create `.env.prod`

Copy [`.env.prod.example`](../.env.prod.example) to `.env.prod` and restrict permissions (`chmod 600 .env.prod`):

| Variable | Required | Default | Description |
| --- | --- | --- | --- |
| `DOCKERHUB_USERNAME` | Yes | — | Docker Hub namespace hosting `stackup-assessment-service` and `stackup-web-client`. |
| `IMAGE_TAG` | No | `latest` | Image tag to run (e.g. `0.2.2` or `latest`). |
| `POSTGRES_DB` | No | `stackup` | PostgreSQL database name. |
| `DATABASE_USERNAME` | Yes | — | PostgreSQL user for `postgres` and `assessment-service`. |
| `DATABASE_PASSWORD` | Yes | — | Strong PostgreSQL password (`openssl rand -hex 24`). |
| `REDIS_USERNAME` | No | empty | Optional Redis ACL username (empty uses default user). |
| `REDIS_PASSWORD` | Yes | — | Strong Redis password (`openssl rand -hex 24`). |
| `REDIS_DATABASE` | No | `0` | Redis logical database index. |
| `CORS_ALLOWED_ORIGIN` | No | empty | Allowed cross-origin frontend URL (only needed if external origins call the API directly). |
| `SITE_ADDRESS` | No | `:80` | Caddy `--from` address (`:80` for HTTP by IP; set to a domain or `<ip>.sslip.io` for automatic HTTPS). |
| `WEB_PORT` | No | `80` | Host HTTP port mapped to Caddy `:80`. |
| `HTTPS_PORT` | No | `443` | Host HTTPS/HTTP3 port mapped to Caddy `:443` (`tcp` + `udp`). |

> **Never commit `.env.prod` to Git.** Keep it only on the target host with `chmod 600`.

### 2. Validate, Pull, and Start

Using root [`Taskfile.yml`](../Taskfile.yml) tasks (or equivalent `docker compose -f compose.prod.yaml --env-file .env.prod ...` commands):

```bash
task prod:config   # Validate and inspect resolved Compose config
task prod:pull     # Pull images from Docker Hub
task prod:up       # Start stack detached and wait until all healthchecks pass
```

### 3. Day-2 Operations

```bash
task prod:status                # Show container states and health
task prod:logs                  # Follow logs for all services (tail 100)
task prod:logs -- assessment-service
task prod:restart               # Restart containers
task prod:stop                  # Stop containers (preserves containers and volumes)
task prod:down                  # Remove containers/network (preserves postgres_data, redis_data, media_data, caddy_*)
task prod:clean                 # WARNING: removes containers AND deletes persistent volumes
```

### Enabling HTTPS with `sslip.io` (Temporary Domain) or a Custom Domain

Refresh tokens are already issued with `HttpOnly; SameSite=Strict; Path=/api/auth` ([`RefreshCookieService.java`](../services/assessment-service/src/main/java/com/stackup/assessment_service/auth/service/RefreshCookieService.java)), and setting `COOKIE_SECURE=true` adds the `Secure` attribute so browsers only send them over HTTPS.

To enable automatic HTTPS using a temporary `sslip.io` domain (or your own domain):

1. Compute your server's `sslip.io` hostname by replacing dots with dashes in its public IP (for example `203.0.113.10` → `203-0-113-10.sslip.io`; the [`EC2 Control`](../.github/workflows/ec2.yaml) workflow summary also prints this for your instance).
2. Update `.env.prod` cleanly:
   - `SITE_ADDRESS=203-0-113-10.sslip.io`
   - `COOKIE_SECURE=true`
   - `MAIL_BASE_URL=https://203-0-113-10.sslip.io`
   - `CORS_ALLOWED_ORIGIN=https://203-0-113-10.sslip.io`
3. If Cloudflare Turnstile is enabled (`CAPTCHA_ENABLED=true`), add `203-0-113-10.sslip.io` to **Hostname Management** on your Turnstile widget in Cloudflare.
4. Ensure your firewall / EC2 security group allows inbound TCP `80` and `443` (and optionally UDP `443` for HTTP/3).
5. Recreate Caddy (`task prod:up`). Caddy obtains and renews Let's Encrypt certificates automatically, redirects HTTP → HTTPS, and passes `X-Forwarded-Proto: https` through Nginx to Spring Boot.

> Note: If an EC2 instance does not use an Elastic IP, its public IP (and therefore its `sslip.io` hostname) changes after an EC2 stop/start cycle. You can set `AUTO_SSLIP=true` in `/opt/stackup/.env.prod` so [`ec2-deploy.sh`](../.github/workflows/deploy/scripts/ec2-deploy.sh) refreshes `SITE_ADDRESS`, `MAIL_BASE_URL`, `CORS_ALLOWED_ORIGIN`, and `COOKIE_SECURE=true` automatically on deploy.

---

## Option 2: Automated CI/CD Release & AWS EC2 Deploy

The repository automates versioning, container security scanning, image publishing, and EC2 deployment across four workflows:

1. **[`release.yaml`](../.github/workflows/release.yaml) (`Release`)**
   Runs `release-please` on pushes to `main`. When release-worthy Conventional Commits land (see [Versioning & Release Rules](versioning.md)), it opens/updates a release PR (`chore(main): release X.Y.Z`). Merging that PR creates Git tag `vX.Y.Z` and a GitHub Release.
2. **[`publish.yaml`](../.github/workflows/publish.yaml) (`Publish Docker Images`)**
   Triggered automatically when a GitHub Release is published (or manually via `workflow_dispatch`). For both `assessment-service` and `web-client`, it:
   - Builds the image and loads it locally (`push: false`).
   - Scans it with **Trivy** (`severity: CRITICAL,HIGH`, `ignore-unfixed: true`, `exit-code: "1"`).
   - If the scan passes, pushes `<DOCKERHUB_USERNAME>/stackup-<service>:X.Y.Z`, `X.Y`, `sha-...`, and `latest`.
3. **[`deploy.yaml`](../.github/workflows/deploy.yaml) (`Deploy to AWS EC2`)**
   Triggered automatically when `Publish Docker Images` finishes with `conclusion == 'success'` for a `release` event (or manually via `workflow_dispatch` with a `tag` input such as `0.2.2`).
   - Assumes the AWS IAM role via GitHub OIDC (`environment: production`).
   - Checks that the EC2 instance is `running`.
   - Sends [`scripts/ec2-deploy.sh`](../.github/workflows/deploy/scripts/ec2-deploy.sh) over **AWS SSM** (`AWS-RunShellScript`), which:
     - Verifies `/opt/stackup/.env.prod` exists on the EC2 host.
     - Fetches `compose.prod.yaml` and the `postgres`/`redis` compose fragments for the release ref into `/opt/stackup/`.
     - Updates `IMAGE_TAG` in `/opt/stackup/.env.prod` (preserving `chmod 600`).
     - Runs `docker compose pull` and `docker compose up -d --wait --remove-orphans`.
     - Verifies `http://127.0.0.1/api/health` responds successfully, then prunes unused images.
4. **[`ec2.yaml`](../.github/workflows/ec2.yaml) (`EC2 Control`)**
   Manual `workflow_dispatch` workflow (`action`: `start`, `stop`, or `status`) to start/stop the EC2 instance without opening the AWS Console.

### Required GitHub Repository / Environment Configuration

Under **Settings → Environments → `production`** (and repository variables/secrets used by `publish.yaml`):

- **Secrets:**
  - `DOCKERHUB_USERNAME` — Docker Hub username
  - `DOCKERHUB_PASSWORD` — Docker Hub access token
  - `AWS_ROLE_ARN` — IAM role trusted by GitHub OIDC (`repo:<owner>/<repo>:environment:production`) with EC2 & SSM permissions
- **Variables:**
  - `AWS_REGION` — AWS region of the EC2 instance (e.g. `ap-south-2`)
  - `EC2_INSTANCE_ID` — Target EC2 instance ID (e.g. `i-...`)

### EC2 Host Prerequisites & Hardening

- **No SSH port needed:** Only inbound TCP `80` and `443` should be open in the EC2 Security Group; deployments and shell access use AWS SSM (`AmazonSSMManagedInstanceCore` on the instance IAM role).
- **Host env file:** Create `/opt/stackup/.env.prod` (`chmod 600`) before running `deploy.yaml`.
- **IMDSv2:** Require IMDSv2 (`HttpTokens=required`) on the EC2 instance metadata options to protect instance role credentials.
- **Database & media backups:** Schedule automated `pg_dump` backups from the `postgres` container **and** archive/sync the `media_data` volume (`/var/lib/stackup/media`, deduplicated uploaded images referenced by MCQs) to an encrypted, versioned S3 bucket via cron so database rows and stored files stay consistent on restore.
- **Elastic IP billing note:** AWS charges a small hourly fee for an attached Elastic IP while the EC2 instance is stopped.

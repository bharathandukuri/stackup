# Local Development Guide

Run StackUp locally with Docker-backed PostgreSQL and Redis containers, plus native hot-reloading processes for `assessment-service` (Spring Boot) and `web-client` (React + Vite).

## Prerequisites

- **Docker** and **Docker Compose** (for PostgreSQL and Redis)
- **[Devbox](https://www.jetify.com/devbox)** (recommended) — pins all local CLI tools in [`devbox.json`](../devbox.json):
  - `go-task` (`3.53.1`)
  - `openjdk25` (`25.0.5.1+2`)
  - `nodejs` (`26.14.0`)
  - `act` (`0.2.99`) and `gh` (`2.103.0`)

Enter the Devbox shell from the repository root:

```bash
devbox shell
```

If you prefer not to use Devbox, install **Java 25**, **Node.js 26**, **Task 3**, and **Docker Compose** globally.

## Quick Start

All root commands are orchestrated by [`Taskfile.yml`](../Taskfile.yml) (which loads an optional root `.env` file if present).

1. **Start PostgreSQL and Redis** (waits until both containers report healthy):

   ```bash
   task postgres:start
   task redis:start
   ```

2. **Install dependencies (first run or after dependency updates):**

   ```bash
   task assessment-service:install
   task web-client:install
   ```

3. **Start the backend (`assessment-service`) and frontend (`web-client`)** in separate terminals:

   ```bash
   task assessment-service:run
   ```

   ```bash
   task web-client:run
   ```

4. **Open the application:**

   - **Web Client (Vite dev server):** <http://localhost:5173>
   - **Backend API (proxied from `/api/*`):** <http://localhost:8080>
   - **Health endpoint (direct):** <http://localhost:8080/actuator/health> (`dev` profile shows component details)

Vite's dev server in [`vite.config.ts`](../services/web-client/vite.config.ts) proxies all `/api/*` requests to `http://localhost:8080` and strips the `/api` prefix.

## Default Local Ports & Credentials

Defaults are configured in the service Taskfiles ([`services/assessment-service/Taskfile.yaml`](../services/assessment-service/Taskfile.yaml), [`services/postgres-database/Taskfile.yaml`](../services/postgres-database/Taskfile.yaml), [`services/redis-database/Taskfile.yaml`](../services/redis-database/Taskfile.yaml), [`services/web-client/Taskfile.yaml`](../services/web-client/Taskfile.yaml)):

| Component | Default Endpoint | Default Credentials / Profile |
| --- | --- | --- |
| `web-client` | `http://localhost:5173` | `VITE_API_URL=/api` |
| `assessment-service` | `http://localhost:8080` | `SPRING_PROFILES_ACTIVE=dev`, `CORS_ALLOWED_ORIGIN=http://localhost:5173` |
| `postgres` | `localhost:5432` (`stackup`) | user `postgres`, password `postgres` (`postgres:19-alpine`) |
| `redis` | `localhost:6379` (DB `0`) | no password (`redis:8.12.1-alpine`) |

Override any variable via a root `.env` file or Task variable assignment (for example `DATABASE_PASSWORD=... task postgres:start`).

## Common Local Tasks

Run `task` from the repository root to list every available task.

### Verification & Builds

```bash
# Backend tests & full Maven verify (JUnit + Flyway/JPA checks as configured)
task assessment-service:test
task assessment-service:verify
task assessment-service:build

# Frontend typecheck, ESLint, and Vite production bundle
task web-client:typecheck
task web-client:lint
task web-client:build
task web-client:verify
```

### Database & Cache Utilities

```bash
# Inspect status or follow logs
task postgres:status
task postgres:logs
task redis:status
task redis:logs

# Interactive shells (also supports non-interactive args after --)
task postgres:psql
task postgres:psql -- -c '\dt'
task redis:cli
task redis:cli -- PING

# Stop containers (keep data) vs. wipe volumes and start clean
task postgres:stop
task redis:stop
task postgres:reset
task redis:reset
```

## Testing GitHub Workflows Locally (`act`)

Each GitHub Actions workflow has a companion Taskfile and sample event payloads under `.github/workflows/<name>/`:

- **CI:** `task -d .github/workflows/ci all`
- **PR Title validation:** `task -d .github/workflows/pr-title all`
- **Release Please (dry/local check):** `task -d .github/workflows/release all`
- **Publish Docker Images:** `task -d .github/workflows/publish all`
- **EC2 Control & Deploy:** `task -d .github/workflows/ec2 all` and `task -d .github/workflows/deploy all`

## Contributing Changes (`Protect main`)

Direct pushes to `main` are blocked by repository branch protection (`Protect main`). Always submit changes via a Pull Request from a feature branch:

1. Create a branch from latest `main`:

   ```bash
   git checkout main && git pull origin main
   git checkout -b feat/my-change
   ```

2. Commit and push your branch, then open a PR with a **Conventional Commits** title (required by `validate-pr-title`; see [Versioning & Release Rules](versioning.md)):

   ```bash
   git push -u origin feat/my-change
   gh pr create --base main --title "feat: short description" --body "Summary of changes"
   ```

3. Once `ci-status` and `validate-pr-title` pass, squash-merge into `main` (`gh pr merge --squash --delete-branch`).

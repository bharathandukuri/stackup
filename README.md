# StackUp

An open-source, self-hosted platform for creating, conducting, and practicing technical assessments, including coding challenges, multiple-choice questions, and other skill-based evaluations.

## Why StackUp?

While there are plenty of assessment platforms available, StackUp takes a different approach by giving you the freedom to host and manage your own assessment platform.

StackUp is built to deliver an assessment experience similar to established technical interview and assessment platforms, without depending on third-party hosted services.

Whether you're an organization looking to conduct technical assessments or an individual preparing for technical interviews, StackUp provides an environment to create assessments, evaluate candidates, and practice real-world assessment scenarios.

**Open source. Self-hosted. Built for practice and evaluation.**

## Architecture

- **Frontend (`services/web-client`):** React + TypeScript + Vite SPA served by Nginx in production (proxies `/api/*` to the backend and blocks external `/api/actuator*` routes).
- **Backend (`services/assessment-service`):** Java 25 + Spring Boot REST API with Flyway migrations and Spring Actuator health probes.
- **Data & Cache:** PostgreSQL 19 and Redis 8.
- **Edge Proxy (Production):** Caddy (`compose.prod.yaml`) for HTTP/automatic HTTPS reverse proxying.

## Quick Start

### Local Development

```bash
devbox shell                   # Optional: loads Task, Java 25, Node.js 26, act, gh
task postgres:start            # Start PostgreSQL 19 in Docker
task redis:start               # Start Redis 8 in Docker
task assessment-service:run    # Run Spring Boot API on :8080
task web-client:run            # Run Vite dev server on :5173 (proxies /api -> :8080)
```

### Self-Hosted Production

```bash
cp .env.prod.example .env.prod # Populate Docker Hub, DB/Redis credentials, and SITE_ADDRESS
chmod 600 .env.prod
task prod:up                   # Pull images and start stack via compose.prod.yaml
```

## Documentation

- [Local Development Guide](docs/local-development.md) — Prerequisites, Taskfile commands, local ports/credentials, workflow testing with `act`, and PR rules.
- [Production & Deployment Guide](docs/production.md) — Self-hosted `compose.prod.yaml` setup, HTTPS with Caddy, automated CI/CD release + Trivy scan + AWS EC2/SSM deployment, and host hardening.
- [Nginx Reverse Proxy Limits](docs/nginx-proxy.md) — Request size and proxy timeout defaults for `/api/`.
- [Versioning & Release Rules](docs/versioning.md) — Conventional Commits rules driving automated releases.

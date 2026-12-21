# Containerization

Files: [`backend/Dockerfile`](backend/Dockerfile), [`backend/.dockerignore`](backend/.dockerignore), [`docker-compose.yml`](docker-compose.yml), [`.github/workflows/docker-build.yml`](.github/workflows/docker-build.yml).

## Run it

```bash
mkdir -p secrets
openssl rand -hex 16 > secrets/db_password.txt
openssl rand -hex 16 > secrets/db_root_password.txt
docker compose up -d --build
curl http://localhost:8082/actuator/health      # {"status":"UP"}
```

## Dockerfile

Two stages: **build** (`maven:3.9-eclipse-temurin-17`) compiles the jar; **runtime** (`eclipse-temurin:17-jre`) contains only the JRE and the jar.

| Anti-pattern avoided | How |
|---|---|
| Huge image with build tools and sources | multi-stage build: Maven, JDK and `src/` stay in the build stage |
| Re-downloading all dependencies on every code change | `pom.xml` copied and resolved before `src/`, plus a BuildKit cache mount for `~/.m2` |
| Running as `root` | dedicated system user `app` without login shell (`USER app`) |
| Sending secrets/junk to the daemon | `.dockerignore` excludes `target/`, `.env*`, IDE files, logs |
| No way to know if the app is alive | `HEALTHCHECK` on `/actuator/health` |
| JVM ignoring container memory limits | `-XX:MaxRAMPercentage=75`, `-XX:+ExitOnOutOfMemoryError` (fail fast, let the orchestrator restart) |
| Shell as PID 1 swallowing `SIGTERM` | `exec java ...`: the JVM is PID 1 and shuts down gracefully |
| Unknown image provenance | OCI labels (`title`, `source`, `licenses`) |

The Alpine JRE was tried first but it is published for **amd64 only**, so the `linux/arm64` build failed; the Ubuntu-based image is multi-arch.

## docker-compose.yml

Services: `db` (MySQL 8.0) and `backend`.

- **Durability**: named volume `db_data` on `/var/lib/mysql`; `docker compose down` + `up` keeps the data.
- **Health checks**: `db` uses `mysqladmin ping`; `backend` uses the image `HEALTHCHECK`.
- **Start order**: `backend` `depends_on` `db` with `condition: service_healthy`, so it does not start against a database that is still initialising.
- **Failure recovery**: `restart: on-failure` on both services.
- **Secrets management**: passwords are **Docker secrets** (files mounted in `/run/secrets`, not environment variables, so they do not appear in `docker inspect`). MySQL reads them with `MYSQL_*_PASSWORD_FILE`; Spring Boot reads `/run/secrets/DB_PASSWORD` through `spring.config.import=optional:configtree:/run/secrets/`. The `secrets/` folder is git-ignored.
- **Least privilege / attack surface**: MySQL has no published port (only the internal network `backend-net`); the app uses a dedicated `pharmacy` DB user instead of `root`; the backend container is `read_only` (with a `tmpfs` for `/tmp`) and has `no-new-privileges`.

The original `docker/docker-compose.yml` had `MYSQL_ROOT_PASSWORD: root` in plain text and published port 3306 on the host; it was replaced.

### Verified locally
- both containers `healthy`; `/actuator/health` returns `UP`; app runs as `uid=999(app)`; `/app` not writable;
- no password in `docker inspect`;
- user registered, then `down` + `up`: login still works (volume);
- `stop db`: health `DOWN`, login fails; `start db`: app reconnects, `UP`;
- `SIGTERM` to the app: restarted by `on-failure` (`docker kill` does not, it counts as a manual stop).

## CI/CD: docker-build.yml

1. Triggered by `workflow_run` when the **CI** workflow completes on `main`; the job runs only if it **succeeded**, so untested code is never published (also `workflow_dispatch`).
2. Checks out exactly the commit CI tested (`workflow_run.head_sha`).
3. QEMU + Buildx build for `linux/amd64` and `linux/arm64`, with the GitHub Actions layer cache.
4. Logs in with `DOCKER_USERNAME` / `DOCKER_PASSWORD` (an access token, not the password) from GitHub Secrets and pushes `latest` and `sha-<commit>` tags. Without the secrets the image is still built, only not pushed.

Image: [`aniellotremulo/medicare-backend`](https://hub.docker.com/r/aniellotremulo/medicare-backend) (`latest`, `sha-<commit>`; amd64 + arm64). Use it instead of a local build with `DOCKER_IMAGE=aniellotremulo/medicare-backend:latest docker compose up -d --no-build`.

## Audit of the reference workflow (SorrentoMarina)

- Builds the jar with Maven on the runner **and** relies on it inside the image: two build paths; here the Dockerfile builds the jar itself, so local and CI builds are identical.
- Tags `latest` and a literal `version-tag`: not traceable. Here each image also gets the commit SHA tag.
- No `permissions:` block, so the default token permissions apply; here `contents: read`.
- Uses `setup-java@v4` / `actions/cache@v4`, deprecated (Node 20 runtime); here current major versions.
- Good practices kept: `workflow_run` gate on CI success, secrets for Docker Hub, Buildx cache, multi-arch build.

## Orchestration (Lab 2b)

The image exposes a health endpoint, reads configuration from environment variables and secrets, keeps no state on disk and stops cleanly on `SIGTERM`, so it can be used as-is in a Kubernetes Deployment with liveness/readiness probes on `/actuator/health`.

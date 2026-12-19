# CI/CD Pipeline

The pipeline is defined in [`.github/workflows/ci.yml`](.github/workflows/ci.yml) and runs on **GitHub Actions**.

## When it runs

| Event | Why |
|---|---|
| `push` to `main` | every change that lands on the main branch is built and tested |
| `pull_request` to `main` | a change is verified **before** it is merged |
| `workflow_dispatch` | manual re-run from the Actions tab |

A `concurrency` group cancels an older run on the same branch when a newer commit is pushed, so feedback always refers to the latest code.

## Jobs

The two jobs run **in parallel** on fresh `ubuntu-latest` runners.

### 1. `backend` (Spring Boot, Java 17)

1. **Checkout** of the commit under test (`actions/checkout@v7`).
2. **Set up JDK 17** (Eclipse Temurin) with `actions/setup-java@v6`. The `cache: maven` option caches `~/.m2`, keyed on the hash of `pom.xml`, so dependencies are downloaded only when the POM changes.
3. **Run tests**: `mvn -B clean test`. Any failing test fails the job and marks the commit red.
4. **Package**: `mvn -B package -DskipTests` builds the executable jar (tests already ran in step 3).
5. **Artifacts**: the Surefire test reports (uploaded even when tests fail, `if: always()`, to help diagnose the failure) and the jar, named after the commit SHA, are kept for 14 days.

### 2. `frontend` (React + Vite, Node 22)

1. Checkout and **Node 22** (LTS) with npm cache keyed on `frontend/package-lock.json`.
2. `npm ci` installs exactly the versions in the lock file.
3. `npm run build` checks that the production bundle compiles.

## Reproducibility

- **Ephemeral, standard environment**: each job starts from a clean VM, so a build cannot depend on files left on a developer machine ("works on my machine").
- **Pinned toolchain**: Java 17 Temurin and Node 22 are fixed in the workflow; Maven plugins (compiler, Surefire, Spring Boot) and Spring Boot itself have explicit versions in `pom.xml`.
- **Locked dependencies**: `npm ci` fails if `package-lock.json` and `package.json` disagree; Maven resolves fixed versions from the POM and the Spring Boot BOM.
- **Pinned actions**: every action uses an explicit major version tag (`@v7`, `@v6`).
- **Traceable artifacts**: each jar is named after the commit SHA that produced it.

The same commands work locally:

```bash
cd backend  && mvn clean test && mvn package -DskipTests
cd frontend && npm ci && npm run build
```

## Code quality and security

- **Regression detection**: the test suite runs on every push and pull request, so a change that breaks existing behaviour is caught before merge.
- **Least privilege**: the workflow declares `permissions: contents: read`; the `GITHUB_TOKEN` cannot push code or change the repository.
- **Secrets outside the workflow**: the database password is read from an environment variable (see `backend/.env.example`); when the pipeline needs credentials they are injected from encrypted **GitHub Secrets** (`${{ secrets.NAME }}`), never written in the workflow file. *Known issue:* the JWT signing key is still hard-coded in `JwtUtil.java`; it will be moved to an environment variable during the security analysis stage.

## Planned extensions

Later stages of the project add to this pipeline: coverage (JaCoCo), mutation testing (PiTest), the Docker image build and push to Docker Hub, and security analysis (SonarQube, Snyk, GitGuardian).

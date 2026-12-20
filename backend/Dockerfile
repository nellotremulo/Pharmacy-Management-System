# syntax=docker/dockerfile:1

# ---------- Stage 1: build ----------
# Full JDK + Maven only here; none of it ends up in the final image.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src

# Copy the POM first: the dependency layer is cached until pom.xml changes.
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline

COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package -DskipTests \
 && cp target/pharmacy-backend-*.jar /src/app.jar

# ---------- Stage 2: runtime ----------
# Small JRE-only image (no compiler, no Maven, no sources).
FROM eclipse-temurin:17-jre-alpine

LABEL org.opencontainers.image.title="medicare-pharmacy-backend" \
      org.opencontainers.image.source="https://github.com/nellotremulo/Pharmacy-Management-System" \
      org.opencontainers.image.licenses="MIT"

# Least privilege: dedicated unprivileged user, no shell login.
RUN addgroup -S app && adduser -S -G app -s /sbin/nologin app
WORKDIR /app
COPY --from=build --chown=app:app /src/app.jar app.jar
USER app

ENV SERVER_PORT=8082 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8082

# Docker flags the container as unhealthy if the app stops answering.
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
  CMD wget -qO- http://localhost:${SERVER_PORT}/actuator/health | grep -q '"UP"' || exit 1

# exec: the JVM becomes PID 1 and receives SIGTERM for a graceful shutdown.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

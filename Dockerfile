# syntax=docker/dockerfile:1

# ---- build stage: compile the jar inside Docker, no local `mvnw package` needed ----
# JDK + the Maven wrapper rather than the `maven` image: Maven comes from .mvn/wrapper/maven-wrapper.properties,
# the same version as locally and in CI. Run with `sh` because mvnw may lack the exec bit (Windows checkouts).
FROM eclipse-temurin:21-jdk AS build
WORKDIR /build

# resolve dependencies first (Maven itself included) so this layer is cached until pom.xml or the wrapper changes
COPY mvnw pom.xml ./
COPY .mvn ./.mvn
RUN sh ./mvnw -B -q dependency:go-offline

COPY src ./src
RUN sh ./mvnw -B -q package -DskipTests

# ---- runtime stage: JRE only ----
# The image ships curl, which the compose healthcheck uses (GET /actuator/health).
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN groupadd --system app && useradd --system --gid app --no-create-home app
COPY --from=build /build/target/biorxiv-service-0.0.1-SNAPSHOT.jar app.jar
USER app

# Port 8080 serves only /actuator/health, for the container healthcheck; compose publishes no port.
# Configuration comes from environment variables (see docker-compose.prod.yaml and .env.prod.example):
#   DB_HOST / DB_PORT / DB_NAME / DB_USERNAME / DB_PASSWORD, TELEGRAM_BOT_PROD_TOKEN / _USERNAME
# The JVM time zone is set to UTC by the application's main method.
ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8080
# Small server (1 GB RAM shared with another app): heap is 50% of the container limit (the rest is metaspace, code cache, threads), Serial GC
# (one-core box, lowest overhead), smaller thread stacks.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-XX:+UseSerialGC", "-Xss512k", "-jar", "/app/app.jar"]

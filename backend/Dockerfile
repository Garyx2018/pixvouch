# Stage 1: Build Spring Boot executable JAR & collect runtime deps (glibc-based)
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build

# Cache Maven dependencies separately from source code for faster rebuilds
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package \
    && mvn -B -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=/build/playwright-deps

# Stage 2: glibc-based Eclipse Temurin 21 JRE runtime with Playwright Chromium (non-root)
FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app

ENV PLAYWRIGHT_BROWSERS_PATH=/ms-playwright

COPY --from=builder /build/playwright-deps /tmp/playwright-deps

# Install curl for healthcheck and Playwright Chromium + OS shared libraries into /ms-playwright
RUN export DEBIAN_FRONTEND=noninteractive && apt-get update \
    && apt-get install -y --no-install-recommends curl libatomic1 \
    && mkdir -p /ms-playwright \
    && java -cp "/tmp/playwright-deps/*" com.microsoft.playwright.CLI install --with-deps chromium \
    && rm -rf /tmp/playwright-deps /var/lib/apt/lists/* \
    && groupadd --system pixvouch \
    && useradd --system --gid pixvouch --create-home pixvouch \
    && mkdir -p /app/uploads/reports \
    && chown -R pixvouch:pixvouch /app \
    && chmod -R a+rX /ms-playwright

COPY --from=builder --chown=pixvouch:pixvouch /build/target/*.jar /app/app.jar

USER pixvouch

EXPOSE 8080

ENTRYPOINT ["java", "-Djava.awt.headless=true", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]

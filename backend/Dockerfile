# Stage 1: Build Spring Boot executable JAR with Maven + JDK 21
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

# Cache dependencies separately from source code for faster rebuilds
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

# Stage 2: Minimal non-root Eclipse Temurin 21 JRE runtime
FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

# curl for container healthcheck; fontconfig + dejavu ensure headless Java AWT/ImageIO works cleanly on Alpine
RUN apk add --no-cache curl fontconfig ttf-dejavu \
    && addgroup -S pixvouch \
    && adduser -S -G pixvouch pixvouch \
    && mkdir -p /app/uploads/reports \
    && chown -R pixvouch:pixvouch /app

COPY --from=builder --chown=pixvouch:pixvouch /build/target/*.jar /app/app.jar

USER pixvouch

EXPOSE 8080

ENTRYPOINT ["java", "-Djava.awt.headless=true", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]

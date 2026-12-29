FROM maven:3.10.3-eclipse-temurin-25 AS builder

WORKDIR /app

COPY pom.xml ./

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B --no-transfer-progress dependency:resolve dependency:resolve-plugins

COPY src ./src

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B --no-transfer-progress clean package -DskipTests


FROM eclipse-temurin:25-jre-alpine AS runner

WORKDIR /app

RUN apk upgrade --no-cache \
    && addgroup -S app \
    && adduser -S app -G app \
    && mkdir -p /var/lib/stackup/media \
    && chown -R app:app /var/lib/stackup/media

COPY --from=builder --chown=app:app /app/target/*.jar app.jar

USER app

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:InitialRAMPercentage=50.0", "-jar", "app.jar"]

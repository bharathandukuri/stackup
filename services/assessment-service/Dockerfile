FROM eclipse-temurin:25-jdk AS builder

WORKDIR /app

COPY pom.xml mvnw ./
COPY .mvn .mvn

RUN chmod +x mvnw
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B --no-transfer-progress dependency:resolve dependency:resolve-plugins

COPY src ./src

RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B --no-transfer-progress clean package -DskipTests


FROM eclipse-temurin:25-jre-alpine AS runner

WORKDIR /app

RUN apk upgrade --no-cache \
    && addgroup -S app \
    && adduser -S app -G app

COPY --from=builder --chown=app:app /app/target/*.jar app.jar

USER app

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:InitialRAMPercentage=50.0", "-jar", "app.jar"]

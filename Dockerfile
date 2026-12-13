# syntax=docker/dockerfile:1.7
FROM eclipse-temurin:25-jdk-jammy AS build
WORKDIR /workspace
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY src/main ./src/main
RUN --mount=type=cache,target=/root/.gradle sh gradlew --no-daemon bootJar

FROM eclipse-temurin:25-jre-jammy AS runtime
WORKDIR /app
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/auth.jar"]

FROM runtime AS dev
COPY --chown=10001:10001 build/libs/auth-0.1.0-SNAPSHOT.jar /app/auth.jar

FROM runtime AS production
COPY --from=build --chown=10001:10001 /workspace/build/libs/auth-0.1.0-SNAPSHOT.jar /app/auth.jar

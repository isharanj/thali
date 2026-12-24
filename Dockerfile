# Stage 1: build the jar with Maven. Tests are skipped here because they need Docker (Testcontainers);
# CI runs them on every push (see .github/workflows).
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

# Stage 2: a small runtime image with only a JRE and the jar, running as a non-root user.
FROM eclipse-temurin:21-jre
RUN useradd --system --create-home thali
WORKDIR /app
COPY --from=build /build/target/*.jar app.jar
USER thali
EXPOSE 8080
# Render and Railway set PORT; the app reads it (server.port=${PORT:8080}).
# MaxRAMPercentage lets the JVM size its heap from the container's memory limit.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]

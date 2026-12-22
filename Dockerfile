# syntax=docker/dockerfile:1

# Stage 1: Build the application using Gradle and JDK 21 (Temurin)
FROM gradle:8.10-jdk21 AS build
WORKDIR /app

COPY build.gradle.kts settings.gradle.kts ./
COPY src ./src

# Reuse Gradle caches across builds via a BuildKit cache mount
# Using the 'gradle' command directly since it's pre-installed
RUN --mount=type=cache,target=/home/gradle/.gradle \
    gradle bootJar --no-daemon

# Stage 2: Minimal runtime image using Eclipse Temurin 21 JRE
# Keep runtime configuration in sync with docker/ci.Dockerfile
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Copy the built JAR from the previous stage
COPY --from=build /app/build/libs/*.jar app.jar
COPY --from=build /app/src/main/resources /app/resources

ENV JAVA_OPTS="-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005"
ENV SPRING_PROFILES_ACTIVE=docker

# Application configuration
EXPOSE 8080 5005
ENTRYPOINT exec java $JAVA_OPTS -jar app.jar

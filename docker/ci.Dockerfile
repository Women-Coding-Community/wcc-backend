# Runtime-only image for CI jobs that pre-build the JAR on the runner using
# cached Gradle dependencies, avoiding uncached Maven Central downloads inside Docker.
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

COPY build/libs/*.jar app.jar
COPY src/main/resources /app/resources

ENV JAVA_OPTS="-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005"
ENV SPRING_PROFILES_ACTIVE=docker

EXPOSE 8080 5005
ENTRYPOINT exec java $JAVA_OPTS -jar app.jar

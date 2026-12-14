# Build stage: compile and package the Spring Boot fat jar.
FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace
COPY gradlew .
COPY gradle gradle
COPY build.gradle settings.gradle ./
# Resolve dependencies first, in their own layer. This layer is cached and only
# re-runs when build.gradle/settings.gradle change, so editing source code no
# longer re-downloads every dependency.
RUN ./gradlew --no-daemon dependencies --configuration runtimeClasspath
COPY src src
RUN ./gradlew --no-daemon bootJar

# Run stage: a slim JRE with only the built jar.
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
EXPOSE 8090
ENTRYPOINT ["java", "-jar", "app.jar"]
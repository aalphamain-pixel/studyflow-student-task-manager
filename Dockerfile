# ---- Build stage: compile with Maven + Java 21 ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -q -DskipTests package

# ---- Run stage: small JRE image ----
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/student-task-manager.jar app.jar
RUN useradd --system --home /app studyflow && chown -R studyflow /app
USER studyflow
EXPOSE 8080
# DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET and PORT
# are provided by the hosting platform / docker-compose.
# Tuned for Render free 512 MB: heap ~55% leaves room for metaspace,
# code cache, thread stacks, direct buffers and multipart uploads.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=55", "-XX:InitialRAMPercentage=40", \
  "-XX:MaxMetaspaceSize=160m", "-XX:ReservedCodeCacheSize=64m", "-Xss512k", \
  "-XX:+UseSerialGC", "-XX:MaxDirectMemorySize=64m", "-jar", "app.jar"]

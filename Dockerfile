# ---------- Stage 1: build the jar (has JDK + Maven, thrown away afterwards) ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY mvnw pom.xml ./
COPY .mvn .mvn
# Windows line endings break shell scripts on Linux; make mvnw executable
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
COPY src src
# Cache Maven downloads between builds (BuildKit cache mount): only the FIRST build downloads.
# No -q: you can see progress instead of a silent screen.
RUN --mount=type=cache,target=/root/.m2 ./mvnw package -DskipTests -B
# ---------- Stage 2: run (JRE only, much smaller, no build tools) ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
# Never run as root inside the container
RUN useradd -r -u 1001 mediqueue
COPY --from=build /app/target/*.jar app.jar
USER mediqueue
EXPOSE 8080
# Heap = 75% of the memory the container is allowed (set in docker-compose)
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
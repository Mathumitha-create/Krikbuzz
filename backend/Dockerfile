# syntax=docker/dockerfile:1
FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY pom.xml .
COPY src src
# Keep successful downloads between builds and retries; avoid an extra plugin/goal
# download for dependency:go-offline. Tests run separately before deployment.
RUN --mount=type=cache,id=krikbuzz-maven,target=/root/.m2,sharing=locked \
    sh .mvn/package-with-retry.sh

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 krikbuzz
COPY --from=build /app/target/krikbuzz-1.0.0.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","app.jar"]

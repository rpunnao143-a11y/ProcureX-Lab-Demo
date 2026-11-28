# Stage 1: Build the Spring Boot application
FROM maven:3.9-eclipse-temurin-24 AS build

WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN mvn -B -DskipTests package

# Stage 2: Run the application
FROM eclipse-temurin:24-jre-noble

WORKDIR /app

COPY --from=build /app/target/procurex-0.0.1-SNAPSHOT.jar app.jar

USER 10001:10001

EXPOSE 10000

ENTRYPOINT ["java", "-jar", "/app/app.jar"]

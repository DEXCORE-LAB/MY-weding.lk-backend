# ---- Stage 1: build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

# ---- Stage 2: run ----
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN groupadd --system spring && useradd --system --gid spring --no-create-home spring

COPY --from=build /app/target/*.jar app.jar
RUN chown spring:spring app.jar

# A new volume copies this owner, so the app user can write
RUN mkdir private-documents uploads && chown spring:spring private-documents uploads

USER spring
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

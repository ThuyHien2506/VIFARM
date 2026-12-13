FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY services/core-service services/core-service
RUN mvn -q -f services/core-service/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/services/core-service/target/core-service-0.1.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

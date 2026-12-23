#Build
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/

RUN chmod +x mvnw \
    && ./mvnw -B -DskipTests package


#Runtime
FROM eclipse-temurin:21-jre-jammy

WORKDIR /app

ENV TZ=UTC

COPY --from=build \
    /workspace/target/parkflow-1.0-SNAPSHOT.jar \
    /app/parkflow.jar

USER 10001:10001

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/parkflow.jar"]
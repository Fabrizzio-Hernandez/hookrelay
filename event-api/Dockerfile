FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
COPY mvnw mvnw.cmd pom.xml ./
COPY .mvn .mvn
COPY event-api/pom.xml event-api/pom.xml
COPY delivery-worker/pom.xml delivery-worker/pom.xml
RUN chmod +x mvnw && ./mvnw -pl event-api dependency:go-offline -B
COPY event-api/src event-api/src
RUN ./mvnw -pl event-api package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/event-api/target/event-api-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

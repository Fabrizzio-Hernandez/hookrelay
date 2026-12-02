FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
COPY mvnw mvnw.cmd pom.xml ./
COPY .mvn .mvn
COPY event-api/pom.xml event-api/pom.xml
COPY delivery-worker/pom.xml delivery-worker/pom.xml
RUN chmod +x mvnw && ./mvnw -pl delivery-worker dependency:go-offline -B
COPY delivery-worker/src delivery-worker/src
RUN ./mvnw -pl delivery-worker package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/delivery-worker/target/delivery-worker-*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]

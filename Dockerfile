FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system app && mkdir data && chown app data
COPY --from=build /build/target/invoice-check-*.jar app.jar
USER app
# Sized for a 512 MB free server.
CMD ["java", "-XX:+UseSerialGC", "-XX:MaxRAMPercentage=65", "-jar", "app.jar"]

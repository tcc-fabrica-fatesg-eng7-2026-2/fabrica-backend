# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY pom.xml .
COPY fabrica-platform-common/pom.xml fabrica-platform-common/pom.xml
COPY iam-service/pom.xml iam-service/pom.xml
COPY equipment-service/pom.xml equipment-service/pom.xml
COPY scheduling-service/pom.xml scheduling-service/pom.xml
COPY integration-service/pom.xml integration-service/pom.xml
COPY notification-service/pom.xml notification-service/pom.xml
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY fabrica-platform-common/src fabrica-platform-common/src
COPY notification-service/src notification-service/src
RUN mvn -pl notification-service -am package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S fabrica && adduser -S fabrica -G fabrica
WORKDIR /app
COPY --from=builder /workspace/notification-service/target/notification-service-*.jar app.jar
USER fabrica
EXPOSE 8085
HEALTHCHECK --interval=30s --timeout=5s --retries=3 CMD wget -qO- http://127.0.0.1:8085/api/v1/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]

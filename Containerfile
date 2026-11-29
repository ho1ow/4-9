# Stage 1: Build & Layer Extraction
# B1 (V0): pinned by digest to Temurin 25.0.5.1 (2026-11-17), which contains the fix for
# CVE-2026-114938 (Java4Shell). Update the digest deliberately, never via a floating tag.
FROM eclipse-temurin:25-jdk-alpine@sha256:22edbb1021420ae6e248519d1af07577742314d67d4c60fcbb2e285b7e47fa78 AS builder
WORKDIR /build

COPY gradlew gradlew.bat settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon || true

COPY src ./src
RUN ./gradlew bootJar --no-daemon -x test
RUN cp build/libs/*.jar application.jar && \
    java -Djarmode=tools -jar application.jar extract --layers --application-filename application.jar --destination extracted

# Stage 2: Runtime Container with Java 25 AOT Cache
FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89 AS runner
WORKDIR /app

RUN apk add --no-cache curl \
    && addgroup -S kronyka && adduser -S kronyka -G kronyka \
    && chown -R kronyka:kronyka /app

COPY --from=builder --chown=kronyka:kronyka /build/extracted/dependencies/ ./
COPY --from=builder --chown=kronyka:kronyka /build/extracted/spring-boot-loader/ ./
COPY --from=builder --chown=kronyka:kronyka /build/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=kronyka:kronyka /build/extracted/application/ ./

ENV SERVER_PORT=8080
ENV JAVA_TOOL_OPTIONS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError"

# Execute AOT Cache training run in the runtime container environment
RUN java -XX:AOTCacheOutput=app.aot \
    -Dspring.context.exit=onRefresh \
    -Dspring.datasource.url=jdbc:h2:mem:aotdb \
    -Dspring.datasource.driver-class-name=org.h2.Driver \
    -Djwt.secret=aot-training-only-secret-never-used-at-runtime-0123 \
    -Dspring.flyway.enabled=false \
    -Dspring.exposed.show-sql=false \
    -jar application.jar \
    && chown kronyka:kronyka app.aot

USER kronyka
EXPOSE 8080

ENTRYPOINT ["java", "-XX:AOTCache=app.aot", "-jar", "application.jar"]

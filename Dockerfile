# Build stage
FROM eclipse-temurin:24-jdk-noble AS build

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends maven \
    && rm -rf /var/lib/apt/lists/*

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

# Runtime stage
FROM eclipse-temurin:24-jre-noble

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends gosu \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 1001 --create-home appuser \
    && mkdir -p /app/data /app/logs /app/fw /app/ipt \
    && chown -R appuser:appuser /app

COPY --from=build /app/target/iot-*.jar /app/app.jar
RUN chown appuser:appuser /app/app.jar \
    && printf '%s\n' \
        '#!/bin/sh' \
        'mkdir -p /app/data /app/logs /app/fw' \
        'chown -R appuser:appuser /app/data /app/logs /app/fw 2>/dev/null || true' \
        'exec gosu appuser:appuser java ${JAVA_OPTS} -jar /app/app.jar' \
        > /docker-entrypoint.sh \
    && chmod +x /docker-entrypoint.sh

EXPOSE 8080

ENV JAVA_OPTS="" \
    SPRING_PROFILES_ACTIVE="prod" \
    SPRING_DATASOURCE_URL="jdbc:h2:file:/app/data/iot;IGNORECASE=TRUE" \
    LOGGING_FILE_NAME="/app/logs/iot.log" \
    IOT_SEED_TEST_DATA="false" \
    IOT_SECURITY_SEED_ADMIN="true"

ENTRYPOINT ["sh", "/docker-entrypoint.sh"]

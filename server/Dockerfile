# Baut den Familyplaner-Server aus dem Quellcode (Aufruf aus dem Projekt-Hauptordner):
#   docker build -f server/Dockerfile -t familyplaner-server .
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
ENV FP_SERVER_ONLY=1
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
COPY shared ./shared
COPY server ./server
RUN chmod +x gradlew && ./gradlew :server:installDist --no-daemon -q

FROM eclipse-temurin:17-jre
RUN apt-get update && apt-get install -y --no-install-recommends wget && rm -rf /var/lib/apt/lists/*  && useradd --system --uid 10001 familyplaner && mkdir -p /data && chown familyplaner /data
COPY --from=build /src/server/build/install/server /app
COPY server/familyplaner-admin /usr/local/bin/familyplaner-admin
RUN chmod 755 /usr/local/bin/familyplaner-admin
USER familyplaner
ENV FP_DATA_DIR=/data FP_PORT=8080
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s CMD wget -qO- http://localhost:8080/api/v1/health || exit 1
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60"
ENTRYPOINT ["/app/bin/server"]

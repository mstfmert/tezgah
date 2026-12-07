# Build context is the repository root: docker build -f server/Dockerfile .
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
ENV TEZGAH_SERVER_ONLY=true
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
RUN ./gradlew --version --no-daemon
COPY shared shared
COPY server server
RUN ./gradlew :server:installDist --no-daemon --console=plain

FROM eclipse-temurin:17-jre
RUN useradd --system --uid 10001 --home-dir /app tezgah \
    && mkdir -p /data && chown tezgah /data
COPY --from=build /src/server/build/install/server /app
USER tezgah
# JSON logs for the log collector, and a heap sized from the container's memory limit.
ENV DATA_DIR=/data PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Dlogback.configurationFile=logback-json.xml"
VOLUME /data
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=20s CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080 && printf "GET /health HTTP/1.0\r\n\r\n" >&3 && grep -q "200" <&3'
ENTRYPOINT ["/app/bin/server"]

FROM eclipse-temurin:17-jdk AS builder
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
COPY shared shared
COPY server server
COPY webApp webApp

RUN chmod +x gradlew \
    && ./gradlew --no-daemon --max-workers=1 \
       -Dorg.gradle.jvmargs="-Xmx1536m -Dfile.encoding=UTF-8" \
       -Dkotlin.daemon.jvm.options="-Xmx4096m" \
       :webApp:wasmJsBrowserDistribution :server:installDist

FROM eclipse-temurin:17-jre
RUN groupadd -r plg && useradd -r -g plg -m plg
WORKDIR /app

COPY --from=builder /src/server/build/install/server /app/server
COPY --from=builder /src/webApp/build/dist/wasmJs/productionExecutable /app/web
COPY --from=builder /src/shared/src/commonAudio/raw /app/audio

RUN mkdir -p /data && chown -R plg:plg /data /app
USER plg

ENV PLG_HOST=0.0.0.0 \
    PLG_PORT=8080 \
    PLG_DB_PATH=/data/plg.db \
    PLG_STATIC_DIR=/app/web \
    PLG_AUDIO_DIR=/app/audio \
    PLG_TRUST_PROXY=true

VOLUME ["/data"]
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD wget -qO- http://127.0.0.1:${PLG_PORT}/healthz || exit 1

ENTRYPOINT ["/app/server/bin/server"]

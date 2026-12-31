# ---- Traditional JVM Deployment (Full JRE) ----
# Pre-requisite: ./gradlew :archforge-server-admin:bootJar -x test
# Build with: docker build -f docker/fulljre/Dockerfile -t archforge:fulljre .
#
# Simplest deployment mode — uses the complete Azul Zulu JRE.
# Larger image (~500MB) but zero build complexity, full JDK tooling available.
FROM azul/zulu-openjdk-alpine:25-jre
WORKDIR /app

RUN addgroup -g 1001 archforge && adduser -u 1001 -G archforge -D archforge \
    && mkdir -p /app/logs /app/uploads && chown archforge:archforge /app/logs /app/uploads
USER archforge

ARG JAR_FILE=archforge-server-admin/build/libs/archforge-server-admin.jar
ARG APP_PORT=8080
ARG VERSION
ARG REVISION
LABEL org.opencontainers.image.version=$VERSION \
      org.opencontainers.image.revision=$REVISION \
      org.opencontainers.image.source="https://github.com/sofn/ArchForge"
COPY ${JAR_FILE} app.jar

EXPOSE ${APP_PORT}

ENV JAVA_OPTS="-XX:+UseZGC \
    -XX:MaxRAMPercentage=75.0 \
    -XX:InitialRAMPercentage=50.0 \
    --enable-preview \
    --enable-native-access=ALL-UNNAMED \
    -Djava.security.egd=file:/dev/./urandom"
ENV SPRING_PROFILES_ACTIVE="prod"
ENV ARCH_FORGE_FILE_STORAGE_LOCAL_DIR="/app/uploads"
# the code takes "now" in the system zone; a container is UTC unless told otherwise
ENV TZ=Asia/Shanghai

ENTRYPOINT ["sh", "-c", "java ${JAVA_OPTS} -jar app.jar"]

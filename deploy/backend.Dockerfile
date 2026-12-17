# ------------------------------------------------------------
# OfferDesk 后端镜像
# 构建上下文：仓库根目录
# ------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS build

WORKDIR /build
COPY backend/pom.xml ./
# Maven Central occasionally returns 429 during CI image builds; retry with backoff.
RUN set -e; for i in 1 2 3; do \
      mvn -B -DskipTests dependency:go-offline && break; \
      [ "$i" = "3" ] && exit 1; \
      sleep $((i * 10)); \
    done

COPY backend/src ./src
RUN set -e; for i in 1 2 3; do \
      mvn -B -DskipTests package && break; \
      [ "$i" = "3" ] && exit 1; \
      sleep $((i * 10)); \
    done

FROM eclipse-temurin:21-jre-jammy@sha256:a8bff88f760e87e0c8844f8461f807c203fd5e8f78c951c843024647e965eaf5

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        fontconfig fonts-dejavu-core mysql-client wget \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system offerdesk \
    && useradd --system --gid offerdesk --create-home --shell /usr/sbin/nologin offerdesk

WORKDIR /app
COPY --from=build /build/target/offerdesk-backend-*.jar /app/offerdesk-backend.jar
RUN mkdir -p /data/avatars /data/exports /data/resumes /data/backups \
    && chown -R offerdesk:offerdesk /app /data

USER offerdesk
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/api/v1/health >/dev/null || exit 1

ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:-} -XX:MaxRAMPercentage=75 -jar /app/offerdesk-backend.jar"]

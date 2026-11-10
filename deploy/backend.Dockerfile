# ------------------------------------------------------------
# OfferDesk 后端镜像
# 构建上下文：仓库根目录
# ------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /build
COPY backend/pom.xml ./
RUN mvn -B -DskipTests dependency:go-offline

COPY backend/src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine

RUN apk add --no-cache fontconfig ttf-dejavu mariadb-client mariadb-connector-c \
    && addgroup -S offerdesk \
    && adduser -S offerdesk -G offerdesk

WORKDIR /app
COPY --from=build /build/target/offerdesk-backend-*.jar /app/offerdesk-backend.jar
RUN mkdir -p /data/avatars /data/exports /data/resumes /data/backups \
    && chown -R offerdesk:offerdesk /app /data

USER offerdesk
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/api/v1/health >/dev/null || exit 1

ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:-} -XX:MaxRAMPercentage=75 -jar /app/offerdesk-backend.jar"]

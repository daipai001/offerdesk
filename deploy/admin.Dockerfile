# ------------------------------------------------------------
# OfferDesk 管理端镜像
# 构建上下文：仓库根目录
# ------------------------------------------------------------
FROM node:20-alpine AS build

WORKDIR /app
COPY frontend/admin-web/package.json frontend/admin-web/package-lock.json ./
RUN npm ci

COPY frontend/admin-web/ ./
ARG VITE_API_BASE_URL=""
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL
RUN npm run build

FROM nginx:1.27-alpine

COPY deploy/nginx-docker.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD wget -qO- http://127.0.0.1/ >/dev/null || exit 1

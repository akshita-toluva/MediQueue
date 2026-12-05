# ---------- Stage 1: build React into plain HTML/JS/CSS files ----------
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci                      # exact versions from package-lock.json
COPY . .
RUN npm run build               # output: /app/dist

# ---------- Stage 2: Caddy serves those files + forwards /api and /ws ----------
FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /app/dist /srv
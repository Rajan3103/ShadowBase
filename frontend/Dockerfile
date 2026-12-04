# Dockerfile — builds the React app and serves it with Nginx.
#
# Stage 1 ("build"): install the npm packages and run "npm run build" → static files in dist/.
# Stage 2: a small Nginx image that serves those files and forwards /api, /ws and /connect to
#          the backend and Kafka Connect (see nginx.conf), like the Vite dev server does.
#
# Build and run alone:   docker build -t shadowbase-frontend ./frontend
# Usually it is started by the full stack: docker compose up -d   (repository root)

# ---- Stage 1: build ----
FROM node:20-alpine AS build
WORKDIR /app
# Copy only the package files first, so "npm ci" is cached until they change.
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# ---- Stage 2: serve ----
FROM nginx:1.27-alpine
# Our site settings replace Nginx's default ones.
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
# Nginx answers this; docker compose uses it to know the frontend is up.
HEALTHCHECK --interval=15s --timeout=5s --retries=5 CMD wget -qO- http://127.0.0.1/ >/dev/null || exit 1

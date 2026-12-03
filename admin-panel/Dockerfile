# MENUCHI admin panel — static build served by nginx.
#
# Stage 1 builds the Vite bundle (typecheck runs as part of `npm run build`).
# Stage 2 serves dist/ with nginx; /api/ requests are proxied to the
# `backend` service (see nginx.conf), so in the compose network the panel
# can also be used with a relative API base URL.

FROM node:20-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .

# Backend base URL, baked into the bundle at build time.
# Must match where the browser can reach the MENUCHI backend.
ARG VITE_API_BASE_URL=http://localhost:4000
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL

RUN npm run build

FROM nginx:alpine AS runtime
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80

# Stage 1: Build Angular 19 production bundle
FROM node:22-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --loglevel=error --no-progress --no-audit --no-fund

COPY . .
RUN npm run build -- --configuration=production

# Stage 2: Serve static SPA + reverse proxy /api/ to event-api
FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/web-dashboard/browser /usr/share/nginx/html

EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]

# Stage 1: Build the React + Vite web client
FROM node:22-alpine AS web-builder
WORKDIR /src/apps/desktop
COPY apps/desktop/package.json apps/desktop/package-lock.json* ./
RUN npm ci
COPY apps/desktop/ ./
RUN npm run build

# Stage 2: Build the Rust Hub binary
FROM rust:slim-bookworm AS hub-builder
WORKDIR /src
COPY Cargo.toml Cargo.lock* ./
COPY crates/ ./crates/
RUN cargo build --release -p sarau-hub

# Stage 3: Minimal runtime image
FROM debian:bookworm-slim
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates ffmpeg \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=hub-builder /src/target/release/sarau-hub /usr/local/bin/sarau-hub
COPY --from=web-builder /src/apps/desktop/dist /app/web

ENV SARAU_BIND=0.0.0.0:4545
ENV SARAU_DATA_DIR=/data
ENV SARAU_WEB_DIR=/app/web

VOLUME ["/data"]
EXPOSE 4545

CMD ["sarau-hub"]

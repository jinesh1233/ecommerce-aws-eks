# Catalog service: Go, multi-stage build -> tiny static binary.
FROM golang:1.22-alpine AS build
WORKDIR /src
COPY go.mod main.go ./
RUN CGO_ENABLED=0 GOOS=linux go build -trimpath -ldflags="-s -w" -o /catalog .

FROM alpine:3.20
RUN apk add --no-cache ca-certificates wget \
 && addgroup -S app && adduser -S app -G app
COPY --from=build /catalog /usr/local/bin/catalog
USER app
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/health || exit 1
ENTRYPOINT ["/usr/local/bin/catalog"]

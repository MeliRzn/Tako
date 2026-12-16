FROM golang:1.26 AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY *.go call.html client.mjs ./
COPY docs ./docs
COPY templates ./templates
COPY badges ./badges
RUN CGO_ENABLED=0 go build -o /tako .
FROM alpine:3.23
COPY --from=build /tako /usr/local/bin/tako
RUN mkdir /data && chown 10001 /data
WORKDIR /data
USER 10001
EXPOSE 8080
CMD ["tako"]

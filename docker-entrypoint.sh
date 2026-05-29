#!/bin/sh
# Reference copy — the image builds this script inside Dockerfile (Unix LF).
mkdir -p /app/data /app/logs
chown -R appuser:appuser /app/data /app/logs 2>/dev/null || true
exec gosu appuser:appuser java ${JAVA_OPTS} -jar /app/app.jar

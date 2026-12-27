#!/bin/sh
# Run from backend/. Requires Maven 3.9.11+ for the native HTTP retry options.
set -eu

if [ "$#" -eq 0 ]; then
  set -- -DskipTests package
fi

attempt=1
max_attempts=4
delay=10
build_log=$(mktemp)
trap 'rm -f "$build_log"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

while :; do
  # -U retries previously cached resolution failures, including a missing parent POM.
  # Native transport honors Retry-After, with a capped wait. Limit parallel downloads
  # to reduce pressure on shared build-network egress.
  if mvn --batch-mode --no-transfer-progress --update-snapshots \
      --settings .mvn/settings.xml \
      -Dstyle.color=never \
      -Dmaven.resolver.transport=native \
      -Daether.transport.http.connectTimeout=10000 \
      -Daether.transport.http.requestTimeout=60000 \
      -Daether.connector.basic.threads=2 \
      -Daether.transport.http.retryHandler.count=3 \
      -Daether.transport.http.retryHandler.interval=5000 \
      -Daether.transport.http.retryHandler.intervalMax=30000 \
      -Daether.transport.http.retryHandler.serviceUnavailable=429,502,503,504 \
      "$@" > "$build_log" 2>&1; then
    cat "$build_log"
    exit 0
  else
    status=$?
  fi
  cat "$build_log"

  # Retry only transient transfer failures, not compilation/test errors or 404s.
  if [ "$attempt" -ge "$max_attempts" ] || ! grep -Eiq \
      '(status code:?[[:space:]]*(429|502|503|504)|[[:space:]](429 Too Many Requests|502 Bad Gateway|503 Service Unavailable|504 Gateway Timeout)|Connection reset|Connection timed out|Read timed out|Temporary failure in name resolution)' \
      "$build_log"; then
    exit "$status"
  fi
  printf 'Temporary Maven transfer failure; retrying in %s seconds (attempt %s/%s).\n' \
      "$delay" "$((attempt + 1))" "$max_attempts"
  sleep "$delay"
  attempt=$((attempt + 1))
  delay=$((delay * 2))
done

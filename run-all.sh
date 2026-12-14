#!/usr/bin/env bash
#
# Starts (or stops) Kafka, the 5 reference services and the dashboard, in one go.
#
#   ./run-all.sh start     builds the reference services, starts everything, prints the dashboard URL
#   ./run-all.sh stop      stops everything started by 'start'
#   ./run-all.sh status    shows what is listening
#   ./run-all.sh kafka     starts only Kafka (the services' context tests call it when 9092 is closed)
#
# No step waits more than 30 s for a port: a service or Kafka that is not up by then is reported (see its log).
#
# Kafka: when nothing listens on 9092, Kafka is started in KRaft mode, from KAFKA_HOME if it is set,
# otherwise from an Apache Kafka release (https://kafka.apache.org/downloads) downloaded once into .run/,
# checked against its published SHA-512. Its data is kept in .run/kafka-data.
#
# Environment:
#   KAFKA_VERSION     the Kafka release to download (default: 4.4.0)
#   KAFKA_HOME        an existing Kafka folder to use instead of downloading one
#   MVN               the Maven command (default: the project's ./mvnw)
#   DASHBOARD_PORT    the dashboard port (default: 8090)
#
# Logs, PIDs, Kafka and its data are kept in .run/ (git-ignored).
# macOS / Linux only; needs Java 21+, Node 22.18+, curl, tar and lsof (Maven comes with ./mvnw).

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUN_DIR="$ROOT/.run"
LOG_DIR="$RUN_DIR/logs"
PID_DIR="$RUN_DIR/pids"
# the project's Maven wrapper, which downloads the Maven version it needs
MVN="${MVN:-$ROOT/mvnw}"
DASHBOARD_PORT="${DASHBOARD_PORT:-8090}"
KAFKA_PORT=9092
KAFKA_VERSION="${KAFKA_VERSION:-4.4.0}"
KAFKA_SCALA_VERSION=2.13
KAFKA_DATA_DIR="$RUN_DIR/kafka-data"

# the longest wait for a port, in seconds
MAX_WAIT=30

SERVICES="order-service:8081 billing-service:8082 customer-service:8083 restaurant-service:8084 delivery-service:8085"

port_open() {
    lsof -nP -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1
}

wait_port() {
    local port=$1 seconds=$2 i
    for ((i = 0; i < seconds; i++)); do
        if port_open "$port"; then return 0; fi
        sleep 1
    done
    return 1
}

stop_pid_file() {
    local file="$PID_DIR/$1.pid"
    if [ -f "$file" ]; then
        kill "$(cat "$file")" 2>/dev/null || true
        rm -f "$file"
    fi
}

stop_port() {
    local pids
    pids=$(lsof -ti tcp:"$1" -sTCP:LISTEN 2>/dev/null || true)
    if [ -n "$pids" ]; then
        kill $pids 2>/dev/null || true
    fi
}

# downloads and unpacks the Kafka release into .run/ (once), then prints its folder
download_kafka() {
    local name="kafka_${KAFKA_SCALA_VERSION}-${KAFKA_VERSION}"
    local home="$RUN_DIR/$name"
    if [ -x "$home/bin/kafka-server-start.sh" ]; then
        echo "$home"
        return
    fi

    local archive="$RUN_DIR/$name.tgz" base expected actual
    # the current releases are on downloads.apache.org, the older ones only on archive.apache.org
    for base in "https://downloads.apache.org/kafka" "https://archive.apache.org/dist/kafka"; do
        echo "Kafka:      downloading $name from $base" >&2
        if curl -fsSL --connect-timeout 10 -o "$archive" "$base/$KAFKA_VERSION/$name.tgz" &&
            curl -fsSL --connect-timeout 10 -o "$archive.sha512" "$base/$KAFKA_VERSION/$name.tgz.sha512"; then
            break
        fi
        rm -f "$archive" "$archive.sha512"
    done
    if [ ! -f "$archive" ]; then
        echo "Kafka $KAFKA_VERSION could not be downloaded (see https://kafka.apache.org/downloads)" >&2
        exit 1
    fi

    # the published checksum is formatted as 'file: HEX HEX ...', over several lines
    expected=$(cut -d: -f2- "$archive.sha512" | tr -d ' \n\r' | tr 'A-F' 'a-f')
    actual=$(shasum -a 512 "$archive" | cut -d' ' -f1)
    if [ "$expected" != "$actual" ]; then
        rm -f "$archive" "$archive.sha512"
        echo "The checksum of the downloaded Kafka archive does not match" >&2
        exit 1
    fi

    tar -xzf "$archive" -C "$RUN_DIR"
    rm -f "$archive" "$archive.sha512"
    echo "$home"
}

start_kafka() {
    if port_open $KAFKA_PORT; then
        echo "Kafka:      already running on $KAFKA_PORT (left as is)"
        return
    fi
    if ! command -v java >/dev/null; then
        echo "Kafka needs Java 17+ on the PATH" >&2
        exit 1
    fi

    local home="${KAFKA_HOME:-}"
    if [ -z "$home" ]; then
        home=$(download_kafka)
    fi

    # a copy of the KRaft config, with the data kept in .run/ instead of /tmp
    local config="$RUN_DIR/kafka-server.properties"
    sed "s|^log.dirs=.*|log.dirs=$KAFKA_DATA_DIR|" "$home/config/server.properties" >"$config"
    if [ ! -f "$KAFKA_DATA_DIR/meta.properties" ]; then
        echo "Kafka:      formatting the storage in $KAFKA_DATA_DIR"
        "$home/bin/kafka-storage.sh" format --standalone \
            -t "$("$home/bin/kafka-storage.sh" random-uuid)" -c "$config" >/dev/null
    fi

    echo "Kafka:      starting from $home"
    nohup "$home/bin/kafka-server-start.sh" "$config" >"$LOG_DIR/kafka.log" 2>&1 &
    echo $! >"$PID_DIR/kafka.pid"
    if ! wait_port $KAFKA_PORT $MAX_WAIT; then
        echo "Kafka did not start, see $LOG_DIR/kafka.log" >&2
        exit 1
    fi
    # the topics are created by the services (Kafka binder: auto-create-topics: true)
}

start_services() {
    echo "Services:   building"
    "$MVN" -q -B install -DskipTests -f "$ROOT/pom.xml" -pl reference-services -am -amd

    local entry name port
    for entry in $SERVICES; do
        name=${entry%%:*}
        port=${entry##*:}
        if port_open "$port"; then
            echo "Services:   $name already running on $port (left as is)"
            continue
        fi
        nohup "$MVN" -q -B spring-boot:run -f "$ROOT/pom.xml" -pl "reference-services/$name" \
            >"$LOG_DIR/$name.log" 2>&1 &
        echo $! >"$PID_DIR/$name.pid"
    done
}

start_dashboard() {
    if port_open "$DASHBOARD_PORT"; then
        echo "Dashboard:  already running on $DASHBOARD_PORT"
        return
    fi
    RUN_LOG_DIR="$LOG_DIR" DASHBOARD_PORT="$DASHBOARD_PORT" \
        nohup node "$ROOT/dashboard/server.ts" >"$LOG_DIR/dashboard.log" 2>&1 &
    echo $! >"$PID_DIR/dashboard.pid"
}

start() {
    mkdir -p "$LOG_DIR" "$PID_DIR"
    start_kafka
    start_services
    start_dashboard

    echo "Services:   starting (logs in $LOG_DIR)"
    local entry failed=0
    for entry in $SERVICES; do
        if ! wait_port "${entry##*:}" $MAX_WAIT; then
            echo "  ${entry%%:*} did not start, see $LOG_DIR/${entry%%:*}.log" >&2
            failed=1
        fi
    done
    status
    echo
    echo "Dashboard:  http://localhost:$DASHBOARD_PORT"
    return $failed
}

stop() {
    local entry
    stop_pid_file dashboard
    stop_port "$DASHBOARD_PORT"
    for entry in $SERVICES; do
        stop_pid_file "${entry%%:*}"
        # 'spring-boot:run' runs the application in a forked JVM: stop the process on the port as well
        stop_port "${entry##*:}"
    done
    # Kafka is stopped only when it was started by this script
    if [ -f "$PID_DIR/kafka.pid" ]; then
        stop_pid_file kafka
        echo "Kafka:      stopping"
        wait_port_closed $KAFKA_PORT $MAX_WAIT || true
    fi
    echo "Stopped"
}

wait_port_closed() {
    local port=$1 seconds=$2 i
    for ((i = 0; i < seconds; i++)); do
        if ! port_open "$port"; then return 0; fi
        sleep 1
    done
    return 1
}

status() {
    local entry state
    for entry in kafka:$KAFKA_PORT $SERVICES dashboard:$DASHBOARD_PORT; do
        if port_open "${entry##*:}"; then state=UP; else state=DOWN; fi
        printf '  %-20s %-6s %s\n' "${entry%%:*}" "${entry##*:}" "$state"
    done
}

case "${1:-start}" in
    start) start ;;
    stop) stop ;;
    status) status ;;
    kafka)
        mkdir -p "$LOG_DIR" "$PID_DIR"
        start_kafka
        ;;
    *)
        echo "Usage: $0 [start|stop|status|kafka]" >&2
        exit 1
        ;;
esac

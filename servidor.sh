#!/usr/bin/env bash
# Uso: ./servidor.sh [porta] [ip-publico]
cd "$(dirname "$0")"
[ -d out ] || ./compilar.sh
exec java -cp out pong.server.ServidorPong "$@"

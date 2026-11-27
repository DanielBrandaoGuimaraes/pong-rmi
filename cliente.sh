#!/usr/bin/env bash
# Uso: ./cliente.sh [host] [porta] [nome]
cd "$(dirname "$0")"
[ -d out ] || ./compilar.sh
exec java -cp out pong.client.ClientePong "$@"

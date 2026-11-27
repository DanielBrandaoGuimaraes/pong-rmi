#!/usr/bin/env bash
# Executa os testes de integração (RMI real em localhost). Leva cerca de 1 minuto.
cd "$(dirname "$0")"
./compilar.sh
exec java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp out pong.test.TesteIntegracao

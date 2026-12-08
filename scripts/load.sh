#!/usr/bin/env bash
# Genera tráfico variado contra la API.
#   ./scripts/load.sh [duración_s] [pausa_s]
#   ./scripts/load.sh              → 120 s, un pedido cada 2 s (~0,5 pedidos/s)
#   ./scripts/load.sh 60 0.1       → ráfaga: ~10 pedidos/s en paralelo (sube coffee_in_progress, vacía la leche rápido)
#
# Leche: 2 de cada 3 pedidos (latte/cappuccino) gastan 1 litro y hay 50.
#   pausa 2 s   → ~0,33 L/s → se vacía en ~150 s (con 120 s queda leche)
#   pausa 0.1 s → ~6,7 L/s  → se vacía en ~8 s
DURATION="${1:-120}"
PAUSE="${2:-2}"
BASE="${BASE_URL:-http://localhost:8080}"
TYPES=(espresso latte cappuccino)
END=$((SECONDS + DURATION))
echo "Generando tráfico contra $BASE durante ${DURATION}s, un pedido cada ${PAUSE}s... (Ctrl+C para detener)"
while [ $SECONDS -lt $END ]; do
  T=${TYPES[$((RANDOM % 3))]}
  curl -s -o /dev/null "$BASE/api/coffee/$T" &
  sleep "$PAUSE"
done
wait
echo "Listo."

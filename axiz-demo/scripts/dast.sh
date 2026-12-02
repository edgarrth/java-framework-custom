#!/bin/bash
# Solo demo local desechable. Umbral nativo de severidad OWASP ZAP y cobertura activa.
set -Eeuo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
exec python3 "$root/scripts/dast_runner.py"

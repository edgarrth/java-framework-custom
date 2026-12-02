#!/usr/bin/env bash
# Aceptación de un proyecto de ejemplo generado. Se ejecuta desde su directorio en un runner aislado.
set -euo pipefail
sample=${PWD##*/}
binary="$PWD/target/$sample"
log="$PWD/target/native-acceptance.log"
[[ -x "$binary" ]]
export AXIZ_CONFIG_ENVIRONMENT=local AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_REGION=us-east-1
compose=(docker compose -f compose.yaml)
pid=''
cleanup() {
  local status=$?
  if (( status != 0 )) && [[ -f "$log" ]]; then tail -100 "$log"; fi
  if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" || true; fi
  "${compose[@]}" down -v --remove-orphans
}
trap cleanup EXIT
bash local/dev-secrets.sh
# Los tests HTTP usan el emisor del proyecto con y sin el scope declarado por el contrato.
if [[ -f local/keycloak/axiz-realm.json && "$sample" != sample-notifications-processor ]]; then
  jq '.clientScopes += [{"name":"orders:read","protocol":"openid-connect","attributes":{"include.in.token.scope":"true"}}]
    | (.clients[] | select(.clientId=="local-client")).optionalClientScopes += ["orders:read"]' \
    local/keycloak/axiz-realm.json > target/native-realm.json
  cat > target/native-compose.yaml <<'YAML'
services:
  keycloak:
    volumes:
      - ./target/native-realm.json:/opt/keycloak/data/import/axiz-realm.json:ro
YAML
  compose+=(-f target/native-compose.yaml)
fi
mapfile -t dependencies < <("${compose[@]}" config --services | grep -vx otel-lgtm)
"${compose[@]}" up -d --build --wait "${dependencies[@]}"
if [[ -f local/keycloak/axiz-realm.json ]]; then
  realm=http://localhost:8180/realms/axiz
  # El servicio precarga las claves al arrancar. Compose considera iniciado Keycloak antes de importar el realm.
  ready_keys() { curl -fsS --max-time 3 "$realm/protocol/openid-connect/certs" 2>/dev/null | jq -e '.keys | length > 0' >/dev/null; }
  for _ in {1..90}; do if ready_keys; then break; fi; sleep 2; done
  ready_keys
  token_url="$realm/protocol/openid-connect/token"
fi
if [[ "$sample" == sample-settlement-batch ]]; then
  # La finalización del init de LocalStack puede ser posterior al healthcheck del proceso.
  wait_bucket() { "${compose[@]}" exec -T localstack awslocal s3api head-bucket --bucket local-bucket >/dev/null 2>&1; }
  for _ in {1..90}; do if wait_bucket; then break; fi; sleep 2; done
  wait_bucket
  printf 'reference;value\nNATIVE-1;verified\n' | "${compose[@]}" exec -T localstack awslocal s3 cp - s3://local-bucket/in/input.csv
  timeout 180 "$binary" --spring.profiles.active=local > "$log" 2>&1
  stored=$("${compose[@]}" exec -T postgres psql -U app -d sample_settlement_batch -Atc "SELECT line_value FROM input_line WHERE reference='NATIVE-1'")
  [[ "$stored" == verified ]]
  exit 0
fi
"$binary" --spring.profiles.active=local --server.address=127.0.0.1 --server.port=8080 > "$log" 2>&1 &
pid=$!
if [[ "$sample" == sample-notifications-processor ]]; then
  kafka=( "${compose[@]}" exec -T kafka )
  # El consumidor usa earliest. Publicar en el tópico de la prueba es válido incluso antes de la asignación.
  topic_ready() {
    "${kafka[@]}" /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
      --create --if-not-exists --topic example-events --partitions 1 --replication-factor 1
  }
  for _ in {1..30}; do
    kill -0 "$pid"
    if topic_ready 2>/dev/null; then break; fi
    sleep 2
  done
  topic_ready
  printf '%s\t%s\n' 'ce_specversion:1.0,ce_id:native-check,ce_source:urn:axiz:test,ce_type:pe.axiz.samples.example.created.v1,content-type:application/json' \
    '{"id":"native-1","description":"acceptance"}' | "${kafka[@]}" /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic example-events --reader-property parse.headers=true
  for _ in {1..60}; do
    kill -0 "$pid"
    if grep -Fq 'exampleId=native-1 eventId=native-check' "$log"; then exit 0; fi
    sleep 2
  done
  exit 1
fi
base=http://127.0.0.1:8080
for health in liveness readiness; do
  for _ in {1..90}; do
    kill -0 "$pid"
    if curl -fsS --max-time 3 "$base/actuator/health/$health" 2>/dev/null | jq -e '.status=="UP"' >/dev/null; then break; fi
    sleep 2
  done
  curl -fsS "$base/actuator/health/$health" | jq -e '.status=="UP"'
done
route="$base/v1/orders?status=OPEN"
expect_status() {
  local expected=$1 actual
  shift
  # El descubrimiento del emisor comparte una petición en curso y responde 503 con Retry-After.
  local deadline=$((SECONDS + 45))
  while :; do
    actual=$(curl -sS --max-time 15 -o target/native-problem.json -w '%{http_code}' "$@" "$route")
    if [[ $actual != 503 ]] || (( SECONDS >= deadline )); then break; fi
    sleep 2
  done
  if [[ $actual != "$expected" ]]; then
    echo "GET $route expected HTTP $expected and received $actual" >&2
    jq -c '{status,title,type}' target/native-problem.json >&2
    return 1
  fi
}
expect_status 401
token() { curl -fsS -u local-client:local-only -d grant_type=client_credentials "$@" "$token_url" | jq -er '.access_token'; }
limited=$(token)
expect_status 403 -H "Authorization: Bearer $limited"
reader=$(token -d scope=orders:read)
# El caso de uso de ejemplo declara explícitamente NOT_IMPLEMENTED hasta que el consumidor lo implemente.
expect_status 501 -H "Authorization: Bearer $reader"
jq -e '.status==501' target/native-problem.json

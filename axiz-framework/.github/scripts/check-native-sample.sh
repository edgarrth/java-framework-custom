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
  for _ in {1..90}; do
    kill -0 "$pid"
    if "${kafka[@]}" /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 \
        --describe --group "$sample" --members 2>/dev/null | grep -q 'consumer-'; then break; fi
    sleep 2
  done
  printf '%s\t%s\n' 'ce_specversion:1.0,ce_id:native-check,ce_source:urn:axiz:test,ce_type:pe.axiz.samples.example.created.v1,content-type:application/json' \
    '{"id":"native-1","description":"acceptance"}' | "${kafka[@]}" /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic example-events --property parse.headers=true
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
[[ $(curl -sS -o /dev/null -w '%{http_code}' "$route") == 401 ]]
token_url=http://localhost:8180/realms/axiz/protocol/openid-connect/token
for _ in {1..90}; do
  if curl -fsS http://localhost:8180/realms/axiz/.well-known/openid-configuration >/dev/null 2>&1; then break; fi
  sleep 2
done
token() { curl -fsS -u local-client:local-only -d grant_type=client_credentials "$@" "$token_url" | jq -er '.access_token'; }
limited=$(token)
[[ $(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $limited" "$route") == 403 ]]
reader=$(token -d scope=orders:read)
# El caso de uso de ejemplo declara explícitamente NOT_IMPLEMENTED hasta que el consumidor lo implemente.
status=$(curl -sS -o target/native-problem.json -w '%{http_code}' -H "Authorization: Bearer $reader" "$route")
[[ "$status" == 501 ]]
jq -e '.status==501' target/native-problem.json

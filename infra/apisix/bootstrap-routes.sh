#!/bin/sh
set -eu

admin_url="http://apisix:9180/apisix/admin/routes"
headers="X-API-KEY: ${APISIX_ADMIN_KEY}"

until curl --silent --show-error --fail --header "$headers" "$admin_url" >/dev/null; do
  sleep 2
done

configure_route() {
  route_id="$1"
  uri="$2"
  service="$3"
  port="$4"
  plugins="$5"
  payload=$(cat <<JSON
{
  "id": "${route_id}",
  "uri": "${uri}",
  "upstream": {
    "type": "roundrobin",
    "scheme": "http",
    "nodes": {"${service}:${port}": 1}
  },
  "plugins": ${plugins}
}
JSON
)
  curl --silent --show-error --fail \
    --request PUT \
    --header "$headers" \
    --header 'Content-Type: application/json' \
    --data "$payload" \
    "${admin_url}/${route_id}"
}

auth_plugins='{"cors":{"allow_origins":"http://localhost:4200","allow_methods":"GET,POST,PUT,PATCH,DELETE,OPTIONS","allow_headers":"Authorization,Content-Type","allow_credential":false},"openid-connect":{"client_id":"pedidos360-gateway","client_secret":"$ENV://APISIX_KEYCLOAK_CLIENT_SECRET","discovery":"http://id.pedidos360.test:8083/realms/pedidos360-local/.well-known/openid-configuration","bearer_only":true,"use_jwks":true}}'
no_auth='{"cors":{"allow_origins":"http://localhost:4200","allow_methods":"GET,POST,PUT,PATCH,DELETE,OPTIONS","allow_headers":"Authorization,Content-Type","allow_credential":false}}'
configure_route orders '/api/pedidos*' orders 8080 "$auth_plugins"
configure_route ping '/api/public/ping' orders 8080 "$no_auth"
configure_route worker-results '/api/results*' worker 8081 "$auth_plugins"
configure_route worker-metrics '/api/metrics*' worker 8081 "$auth_plugins"
configure_route kafka-admin '/api/kafka*' rabbit-admin 8082 "$auth_plugins"
configure_route rabbit-admin '/api/rabbitmq*' rabbit-admin 8082 "$auth_plugins"

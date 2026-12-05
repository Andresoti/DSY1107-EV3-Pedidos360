# Pedidos360 EV3 — local development

This workspace contains an Angular frontend, Spring Boot services, PostgreSQL, a two-node RabbitMQ cluster, a three-broker Kafka cluster, Keycloak, Apache APISIX, and etcd. The default Compose flow is a local demonstration; it does not create or deploy AWS resources.

## Start the local stack

Requirements: Docker Engine with the Compose plugin. The frontend standalone workflow additionally uses the Node/npm versions and commands documented in `pedidos360-front/README.md`.

1. Copy the local environment template and replace every placeholder with local-only values:

   ```sh
   cp .env.example .env
   ```

   Set unique passwords for PostgreSQL, RabbitMQ, Keycloak, the demo user, and the APISIX Keycloak client; set an APISIX admin key and one shared RabbitMQ Erlang cookie. Use only alphanumeric values for the gateway client secret and demo user's password because the local realm template substitutes these values at startup. These values are for this local demo only. `.env` is ignored by Git; never commit it.

2. Map the local Keycloak hostname to loopback on the host. Add this line to `/etc/hosts` (or the Windows hosts file):

   ```text
   127.0.0.1 id.pedidos360.test
   ```

   This keeps the browser-visible OIDC issuer identical to the issuer in tokens while Docker services reach the same hostname through the host gateway.

3. `config/frontend.json` is preconfigured for the local public Keycloak client and API gateway. It contains public settings only; never put a client secret, token, password, or AWS credential in it.

4. Render and start the stack:

   ```sh
   docker compose config --quiet
   docker compose up --build -d --wait
   docker compose ps
   ```

   The frontend is at `http://localhost:4200`; sign in with the local `demo` user configured by `DEMO_USER_PASSWORD`. Keycloak is at `http://id.pedidos360.test:8083`, APISIX at `http://localhost:9080`, and Kafka UI at `http://localhost:8090`. Use the gateway URL for API requests; backend containers are not intended to be addressed directly by the browser. Kafka host listeners use ports `9092`–`9094`.

5. Follow startup or service errors with:

   ```sh
   docker compose logs --follow orders worker rabbit-admin
   ```

   Stop containers without deleting persistent database/broker volumes with `docker compose down`. Do not add `--volumes` unless you intentionally want to erase the local data.

The local realm import creates the public PKCE client, the API audience mapper, and a demo user. Protected APIs require a valid signed access token with the expected issuer, API audience, and route-specific scope; there is no local authentication bypass. Only the public ping endpoint is anonymous. Do not reuse these local demo credentials outside this environment.

## Event and metrics flow

Creating an order commits its database row and three outbox intents together. The relay publishes the order event to Kafka topic `pedidos.eventos` only after broker confirmation. The worker validates and aggregates events per customer, deduplicates redelivery by event identity, and publishes keyed latest-state snapshots to compacted topic `pedidos.metricas`. Invalid events and exhausted Kafka retries go to `pedidos.eventos.dlt`.

The protected worker endpoint `GET /api/metrics` returns persisted customer aggregates. In the Angular orders page, use **Refresh metrics** after asynchronous processing has had time to consume an event. The page refresh is manual; it does not poll continuously.

Kafka's local topic and group administration endpoints are available from the administration service at `/api/kafka`. Topic/group reads require `kafka/read` or `kafka/admin`; topic creation, deletion of non-application topics, and allowlisted config updates/deletions require `kafka/admin`. The three pipeline topics are protected from deletion. See `pedidos360-backend/README.md` for the complete API and messaging contracts.

## Verify builds and tests

Backend, from `pedidos360-backend/`:

```sh
./mvnw clean verify
```

Frontend, from `pedidos360-front/`:

```sh
npm ci --ignore-scripts
npm test
npm run typecheck
npm run build
npm audit
```

The Compose build runs `clean verify` for each backend image and builds the frontend image. Automated tests cover service contracts and error paths. The local Keycloak/APISIX integration can be tested entirely on the host; AWS deployment remains a separate, unapproved activity.

## Cloud-only checks

A real cloud demonstration needs an available AWS/cloud lab, approved temporary access, a configured identity provider and API Gateway, and the target database/broker deployment. No cloud resources are created by this local workflow. Do not provision, modify, or publish remote infrastructure until its account, scope, and any costs have been explicitly approved.

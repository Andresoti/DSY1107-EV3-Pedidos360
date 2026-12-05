# Pedidos360 EV3 — local development

This workspace contains an Angular frontend, Spring Boot services, PostgreSQL, a two-node RabbitMQ cluster, and a three-broker Kafka cluster. It is a local development stack; `docker compose up` does not create or deploy AWS resources.

## Start the local stack

Requirements: Docker Engine with the Compose plugin. The frontend standalone workflow additionally uses the Node/npm versions and commands documented in `pedidos360-front/README.md`.

1. Copy the local environment template and replace its placeholders:

   ```sh
   cp .env.example .env
   ```

   Set a local database password, RabbitMQ username/password, and one shared RabbitMQ Erlang cookie. Set `COGNITO_ISSUER` to the user-pool issuer and `COGNITO_CLIENT_ID` to its public app-client ID. The optional `COGNITO_AUDIENCE` may remain empty when the token has no separate audience requirement. `.env` is ignored by Git; never commit it.

2. Configure the public frontend values in `config/frontend.json` (or point `FRONTEND_CONFIG_PATH` at another JSON file). Set the matching user-pool authority, public client ID, Hosted UI logout domain, registered loopback callback/logout URLs, browser-reachable API URLs, and scopes. This file is public configuration: never put a client secret, token, password, or AWS credential in it.

3. Render and start the stack:

   ```sh
   docker compose config --quiet
   docker compose up --build -d --wait
   docker compose ps
   ```

   The stack includes Kafka UI at `http://localhost:8090`. The frontend is at `http://localhost:4200`; the orders API, worker API, and administration API are on ports `8080`, `8081`, and `8082` respectively. Kafka host listeners use ports `9092`–`9094`.

4. Follow startup or service errors with:

   ```sh
   docker compose logs --follow orders worker rabbit-admin
   ```

   Stop containers without deleting persistent database/broker volumes with `docker compose down`. Do not add `--volumes` unless you intentionally want to erase the local data.

The committed frontend JSON is a placeholder, so it permits static UI startup but not hosted sign-in. Protected APIs require a real, valid access token; there is no local authentication bypass. Configure the matching Cognito/OIDC application and scopes before testing login or protected API operations. Only the public ping endpoint is anonymous.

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

The Compose build runs `clean verify` for each backend image and builds the frontend image. Automated tests cover the service contracts and error paths; live Cognito authentication and AWS deployment are separate external checks.

## Cloud-only checks

A real cloud demonstration needs an available AWS/cloud lab, approved temporary access, a configured identity provider and API Gateway, and the target database/broker deployment. No cloud resources are created by this local workflow. Do not provision, modify, or publish remote infrastructure until its account, scope, and any costs have been explicitly approved.

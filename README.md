# Pedidos360

Proyecto del ramo **Desarrollo Cloud Native I (DSY1107)**, Duoc UC.

Pedidos360 es un sistema de pedidos hecho con microservicios. Cuando alguien crea un pedido, el sistema lo guarda y después avisa a otros servicios usando mensajería (RabbitMQ y Kafka). Así cada parte hace su trabajo sin bloquear a las demás.

> Todo corre **en local con Docker Compose**. Este repo no crea nada en la nube.

## ¿Qué tiene el proyecto?

| Parte | Qué hace | Puerto local |
|---|---|---|
| **Frontend** (Angular) | Pantalla para iniciar sesión, crear pedidos y ver métricas | 4200 |
| **Keycloak** (IDaaS) | Maneja los usuarios y el login | 8083 |
| **APISIX** (API Manager) | Puerta de entrada a la API; revisa el token antes de dejar pasar | 9080 |
| **orders-service** | Crea y lista pedidos | (solo por APISIX) |
| **worker-service** | Consume mensajes y calcula métricas por cliente | (solo por APISIX) |
| **rabbit-admin-service** | Administra RabbitMQ y Kafka (colas, exchanges, tópicos) | (solo por APISIX) |
| **PostgreSQL** | Base de datos | 5432 |
| **RabbitMQ** (2 nodos en clúster) | Colas de tareas | 5672 / 15672 |
| **Kafka** (3 ZooKeeper + 3 brokers) | Flujo de eventos de pedidos | 9092–9094 |
| **Kafka UI** (Kafbat) | Ver brokers, tópicos, mensajes y consumer groups | 8090 |

Estructura de carpetas:

```text
pedidos360-front/      Frontend Angular
pedidos360-backend/    Backend Spring Boot (common, orders, worker, rabbit-admin)
infra/                 Configuración de Keycloak, APISIX, Postgres y RabbitMQ
config/frontend.json   Configuración pública del frontend (sin secretos)
compose.yaml           Levanta todo (incluye los otros dos compose)
compose.rabbitmq.yaml  Clúster RabbitMQ de 2 nodos
compose.kafka.yaml     ZooKeeper, brokers, tópicos y Kafka UI
scripts/               Scripts de verificación local
```

## Cómo funciona (el camino de un pedido)

1. El usuario inicia sesión en el frontend con **Keycloak** (OpenID Connect, flujo Authorization Code + PKCE) y recibe un **JWT**.
2. El frontend llama a la API siempre a través de **APISIX**, mandando el JWT. APISIX valida el token y, si está bien, lo pasa al servicio. El backend lo vuelve a validar y revisa los permisos (scopes).
3. `orders-service` guarda el pedido en Postgres y, **en la misma transacción**, deja anotados los mensajes que hay que enviar (patrón *outbox*). Así, si algo se cae justo después, el mensaje no se pierde.
4. Cada segundo, un proceso revisa esas anotaciones y las envía:
   - a **RabbitMQ**, para tareas (notificaciones, documentos, tickets);
   - a **Kafka**, al tópico `pedidos.eventos`.
5. `worker-service` lee `pedidos.eventos`, actualiza las métricas del cliente en Postgres y publica el resultado en `pedidos.metricas`.
   El mismo servicio también consume `pedidos.metricas` (grupo `pedidos360-metrics-view`) y guarda en memoria la última métrica de cada cliente, disponible en `GET /api/metrics/view`.
6. El frontend muestra las métricas con el botón **Refresh metrics** (no se actualiza solo).

```text
Frontend → APISIX → orders-service → Postgres (pedido + outbox)
                                   ↘ RabbitMQ (colas de tareas)
                                   ↘ Kafka pedidos.eventos → worker-service → pedidos.metricas → worker-service (vista)
```

## RabbitMQ

Dos nodos (`rabbit1` y `rabbit2`) unidos en un clúster.

| Exchange | Tipo | Para qué |
|---|---|---|
| `pedidos360.orders` | topic | Eventos de pedidos (enruta por patrón) |
| `pedidos360.tasks` | direct | Tareas puntuales (tickets) |
| `pedidos360.dead` | direct | Recibe los mensajes que fallan |

| Cola | Se llena con | Su DLQ |
|---|---|---|
| `pedidos360.notifications` | `order.*` desde `pedidos360.orders` | `pedidos360.notifications.dlq` |
| `pedidos360.documents` | `order.created` desde `pedidos360.orders` | `pedidos360.documents.dlq` |
| `pedidos360.tickets` | `ticket.requested` desde `pedidos360.tasks` | `pedidos360.tickets.dlq` |

Si un mensaje no se puede procesar, el worker lo rechaza sin reencolar, pasa por `pedidos360.dead` y termina en la DLQ de su cola. El error queda en los logs.

## Kafka

- **3 nodos ZooKeeper** (quórum: aguanta que se caiga 1) y **3 brokers**.
- Los tópicos los crea el servicio `kafka-init` al levantar el compose. Todos tienen **3 particiones, 3 réplicas** y `min.insync.replicas=2`.

| Tópico | Limpieza | Retención | Para qué |
|---|---|---|---|
| `pedidos.eventos` | delete | 7 días | Eventos de pedidos creados |
| `pedidos.metricas` | compact | — (se guarda el último valor por cliente) | Métricas actuales de cada cliente |
| `pedidos.eventos.dlt` | delete | 30 días | Eventos que fallaron al procesarse |

- La **clave** de cada mensaje es el cliente, así los eventos de un mismo cliente quedan en orden.
- El productor usa `acks=all` e idempotencia: el mensaje se da por enviado cuando al menos 2 réplicas lo tienen.
- Hay dos grupos de consumidores:
  - `pedidos360-customer-metrics` lee `pedidos.eventos` con 3 hilos (uno por partición).
  - `pedidos360-metrics-view` lee `pedidos.metricas` y mantiene la última métrica de cada cliente.
- Si un evento falla, se reintenta 2 veces y luego va a `pedidos.eventos.dlt`.

## API

Todas las rutas pasan por APISIX (`http://localhost:9080`) y necesitan un JWT válido, salvo el ping.

| Método y ruta | Qué hace | Permiso (scope) |
|---|---|---|
| `GET /api/public/ping` | Comprobar que responde | ninguno |
| `GET /api/pedidos` | Listar pedidos | `pedidos/read` |
| `POST /api/pedidos` | Crear pedido (responde 201) | `pedidos/write` |
| `GET /api/results` | Resultados del procesamiento | `pedidos/read` |
| `GET /api/metrics` | Métricas por cliente (desde Postgres) | `pedidos/read` |
| `GET /api/metrics/view` | Última métrica por cliente (desde `pedidos.metricas`) | `pedidos/read` |
| `/api/rabbitmq/...` | Crear y eliminar colas, exchanges y bindings | `rabbitmq/admin` |
| `/api/kafka/...` | Ver, crear, modificar y eliminar tópicos y configuraciones; ver consumer groups | `kafka/read` o `kafka/admin` |

Los permisos de administración (`kafka/admin`, `rabbitmq/admin`) no se entregan a los usuarios del frontend. Los tiene solo el cliente `pedidos360-admin` de Keycloak, que pide su token con *client credentials* (de máquina a máquina):

```sh
curl -s --resolve id.pedidos360.test:8083:127.0.0.1 \
  -d grant_type=client_credentials -d client_id=pedidos360-admin \
  -d client_secret="$ADMIN_CLIENT_SECRET" \
  http://id.pedidos360.test:8083/realms/pedidos360-local/protocol/openid-connect/token
```

El `access_token` de la respuesta se usa como `Authorization: Bearer <token>` en las rutas `/api/rabbitmq/...` y `/api/kafka/...`.

Respuestas comunes: **401** sin token o token inválido, **403** token sin el permiso necesario, **400** datos incorrectos, **503** si una dependencia (base de datos, broker) no responde. Los tres tópicos del sistema están protegidos y no se pueden borrar desde la API.

Más detalle de la API y la mensajería en `pedidos360-backend/README.md`.

## Cómo levantarlo

Necesitas **Docker** con el plugin **Compose**.

1. Crear el archivo de variables y cambiar todos los valores de ejemplo:

   ```sh
   cp .env.example .env
   ```

   Ahí van las contraseñas de Postgres, RabbitMQ, Keycloak, el usuario `demo`, el secreto del cliente de APISIX, el secreto del cliente de administración y la cookie de Erlang de RabbitMQ. Para el secreto del gateway, el del cliente de administración y la contraseña del usuario demo usa solo letras y números. **El `.env` no se sube a Git.**

2. Agregar esta línea al archivo `/etc/hosts` (en Windows, al archivo hosts):

   ```text
   127.0.0.1 id.pedidos360.test
   ```

   Esto es para que el navegador y los contenedores vean a Keycloak con el mismo nombre (si no, los tokens no calzan).

3. Levantar todo:

   ```sh
   docker compose config --quiet
   docker compose up --build -d --wait
   docker compose ps
   ```

4. Abrir:
   - Frontend: http://localhost:4200 (entrar con el usuario `demo`)
   - Keycloak: http://id.pedidos360.test:8083
   - APISIX: http://localhost:9080
   - Kafka UI: http://localhost:8090

Ver logs si algo falla:

```sh
docker compose logs --follow orders worker rabbit-admin
```

Apagar sin perder datos:

```sh
docker compose stop
```

> **Ojo:** `docker compose down -v` borra los volúmenes, o sea, todos los datos de Postgres, RabbitMQ y Kafka.

## Pruebas

Backend (desde `pedidos360-backend/`):

```sh
./mvnw clean verify
```

Frontend (desde `pedidos360-front/`):

```sh
npm ci --ignore-scripts
npm test
npm run typecheck
npm run build
```

## Limitaciones conocidas

- Todo es local: no hay despliegue en la nube en este repo.
- La vista de `pedidos.metricas` vive en memoria: cada vez que `worker-service` arranca, vuelve a leer el tópico desde el inicio para reconstruirla. El frontend sigue mostrando las métricas desde Postgres (`GET /api/metrics`).
- No hay alertas ni monitoreo automático; el estado de Kafka se revisa en Kafka UI.

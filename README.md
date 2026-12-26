# Tomato Live — Food Delivery Dispatch & Real-Time Rider Tracking Platform

**Tomato Live** (`Tomato` branding) is a production-ready food delivery order management, asynchronous Redis Streams rider dispatch, and real-time Server-Sent Events (SSE) tracking platform designed for 50,000+ daily orders.

---

## Architecture Overview

Modular monolith built with **Java 25**, **Spring Boot 3.5.10**, **MySQL 8** (Flyway-managed schema), **Redis 7/8** (GEO, Streams, Sorted Sets, Pub/Sub), and **React + Vite**:

1. **Authentication & Security (`auth`, `security`)**: BCrypt password hashing, stateless HS256 JWT tokens, role-based access (`CUSTOMER`, `RESTAURANT`, `RIDER`, `ADMIN`), actor-bound ownership enforcement, and unified `ApiError` JSON responses.
2. **Actors (`customer`, `restaurant`, `rider`)**: Profiles, restaurant menus, and rider carrying capacities (`maxCapacity`, `activeOrderCount`).
3. **Order Management & Idempotency (`order`)**: Strict order state machine (`PLACED -> ACCEPTED -> READY -> PICKED_UP -> DELIVERED`, legal `CANCELLED` rules) and MySQL unique-constraint idempotency (`Idempotency-Key` per customer).
4. **Rider Location System (`location`)**: 5-second GPS ping ingestion stored in Redis GEO (`riders:geo`), metadata hashes (`rider:meta:{id}`), and `riders:last_seen` sorted set—avoiding per-ping MySQL inserts—with automatic 60-second `OFFLINE` detection (`RiderOfflineMonitor`).
5. **Asynchronous Dispatch Engine (`dispatch`, `offer`)**: Orders marked `READY` publish events (post-commit) to Redis Stream `dispatch:orders`. Multi-threaded consumer group workers (`dispatch-workers`) query nearest online riders via `GEOSEARCH`, lock `Order -> Rider` via `SELECT ... FOR UPDATE`, issue 30-second `RiderOffer`s protected by database unique constraints (`uk_offer_active_order`, `uk_assignment_active_order`), and handle automatic expiration re-dispatch (`OfferTimeoutWorker`).
6. **Payment Webhook Verification (`payment`)**: Raw-body HMAC-SHA256 verification (`X-Signature: t=<ts>,v1=<hex>`), timestamp replay rejection, concurrent duplicate `event_id` rejection, and amount validation prior to transitioning `PLACED -> ACCEPTED`.
7. **Real-Time Tracking & ETA (`tracking`)**: Redis Pub/Sub fan-out to distributed SSE emitters (`GET /api/orders/{id}/track`, `event: tracking`), initial snapshot on subscribe, Haversine ETA calculation, and explicit `null` ETA when rider coordinates are unavailable.
8. **AI Support & Delay Analytics (`support`)**: Deterministic tool-backed assistant (`getOrderDetails`, `getRiderLocation`, `getOrderTimeline`, `classifyDelay`) grounded strictly in live DB & Redis telemetry, plus Admin operations analytics (`GET /api/admin/analytics`).
9. **Automated Evaluation Hooks (`evaluation`)**: `POST /api/eval/actors` (gated behind `EVAL_ACTORS_ENABLED=true`) and `GET /api/riders/{id}/offers`.

---

## Prerequisites

- **Java 25** (`JAVA_HOME` pointing to JDK 25)
- **Maven 3.9+**
- **MySQL 8.0+**
- **Redis 7.0+ / 8.x** (or Memurai / Docker)
- **Node.js 20+** and **npm**
- **Docker & Docker Compose** (optional for containerized local run)

---

## Environment Variables

Copy `.env.example` to `.env` and configure values (never commit `.env`):

| Variable | Default | Description |
| --- | --- | --- |
| `DB_HOST` | `localhost` | MySQL host |
| `DB_PORT` | `3306` | MySQL port |
| `DB_NAME` | `tomato_live` | MySQL database name |
| `DB_USERNAME` | `root` | MySQL username |
| `DB_PASSWORD` | empty | MySQL password |
| `REDIS_HOST` | `localhost` | Redis host |
| `REDIS_PORT` | `6379` | Redis port |
| `JWT_SECRET` | ephemeral in local dev | Signing secret for JWT (>= 32 chars recommended) |
| `PAYMENT_WEBHOOK_SECRET` | unset | HMAC-SHA256 secret (`whsec_aiopen_r2_test` for evaluation) |
| `EVAL_ACTORS_ENABLED` | `false` | Enables `POST /api/eval/actors` when `true` |
| `DISPATCH_RADIUS_KM` | `10.0` | Nearest-rider search radius in km |
| `OFFER_TIMEOUT_SECONDS` | `30` | Rider offer expiration window |
| `VITE_API_URL` | `http://localhost:8080` | Backend base URL for React frontend |

---

## Running Locally

### Option 1: Docker Compose

```bash
docker compose up --build
```

- Frontend: `http://localhost:5173`
- Backend API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/docs`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Health: `http://localhost:8080/actuator/health`

### Option 2: Running in VS Code on Windows (Separate Backend & Frontend)

1. Ensure MySQL 8 (`MYSQL80`) and Redis are running locally.
2. Start Backend (PowerShell):
   ```powershell
   cd D:\Projects\tomato_live\backend
   $env:DB_HOST = "localhost"
   $env:DB_PORT = "3306"
   $env:DB_NAME = "tomato_live"
   $env:DB_USERNAME = "root"
   $env:DB_PASSWORD = "<your-mysql-password>"
   $env:REDIS_HOST = "localhost"
   $env:REDIS_PORT = "6379"
   $env:JWT_SECRET = "local-dev-jwt-secret-key-minimum-32-chars"
   $env:PAYMENT_WEBHOOK_SECRET = "whsec_aiopen_r2_test"
   $env:EVAL_ACTORS_ENABLED = "true"
   mvn spring-boot:run
   ```
3. Start Frontend (new terminal):
   ```powershell
   cd D:\Projects\tomato_live\frontend
   npm install
   npm run dev
   ```

---

## Running Automated Tests & Simulator

```powershell
cd D:\Projects\tomato_live\backend
mvn clean test
```

> Note: Integration tests run against Spring Boot + H2 (MySQL compatibility mode) and require a reachable Redis server at `REDIS_HOST:REDIS_PORT` (`localhost:6379`). `TestcontainersMySqlSmokeTest` additionally validates Flyway migrations against MySQL 8 when Docker is available.

### Load & Moving Rider Simulator

```powershell
python D:\Projects\tomato_live\scripts\simulator.py --base-url http://localhost:8080 --orders 200 --riders 100
```

### API End-to-End Smoke Script

```powershell
powershell -ExecutionPolicy Bypass -File D:\Projects\tomato_live\scripts\test-api.ps1
```

---

## Documentation Links

- [API Documentation](API_DOCUMENTATION.md)
- [Deployment Guide](DEPLOYMENT.md)
- Swagger UI: `/docs`
- OpenAPI 3 JSON: `/v3/api-docs`

---

## Troubleshooting

- **Flyway / MySQL connection refused**: Confirm `MYSQL80` service is running and `DB_USERNAME` / `DB_PASSWORD` have permissions on `tomato_live`.
- **Redis connection failure**: Start Redis on `localhost:6379` (`redis-server`) or verify `REDIS_HOST`/`REDIS_PORT`.
- **401 on Payment Webhook**: Ensure `PAYMENT_WEBHOOK_SECRET` matches the signing secret and the timestamp `t=<unix_seconds>` is within 300 seconds of server UTC time.
- **403 on `/api/eval/actors`**: Set `EVAL_ACTORS_ENABLED=true` in environment variables.

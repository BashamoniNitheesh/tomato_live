# Tomato Live — Deployment Guide (Railway + Managed MySQL & Redis)

Tomato Live is structured for straightforward cloud deployment on **Railway** (or any container orchestrator) with managed MySQL 8 and Redis, long-lived SSE connections, and embedded background dispatch worker threads.

---

## 1. Provision Services on Railway

1. Create a new Railway Project (`tomato-live`).
2. Add **MySQL** managed database service.
3. Add **Redis** managed database service.
4. Add **Backend Service** from GitHub repo `tomato-live-dispatch-system`:
   - Set **Root Directory** to `backend`
   - Builder: **Dockerfile** (`backend/Dockerfile`)
   - Healthcheck Path: `/actuator/health`
5. Add **Frontend Service** from the same repo:
   - Set **Root Directory** to `frontend`
   - Builder: **Dockerfile** (`frontend/Dockerfile`)
   - Build Arg / Environment Variable: `VITE_API_URL=https://<your-backend-domain>.up.railway.app`

---

## 2. Backend Environment Variables

Configure these variables on the Railway Backend service (linking Railway's `${{MySQL.*}}` and `${{Redis.*}}` variables):

```env
PORT=8080
DB_HOST=${{MySQL.MYSQLHOST}}
DB_PORT=${{MySQL.MYSQLPORT}}
DB_NAME=${{MySQL.MYSQLDATABASE}}
DB_USERNAME=${{MySQL.MYSQLUSER}}
DB_PASSWORD=${{MySQL.MYSQLPASSWORD}}

REDIS_HOST=${{Redis.REDISHOST}}
REDIS_PORT=${{Redis.REDISPORT}}
REDIS_PASSWORD=${{Redis.REDISPASSWORD}}

JWT_SECRET=<generate-a-strong-random-64-char-secret>
PAYMENT_WEBHOOK_SECRET=<set-the-secret-from-your-payment-provider>
SPRING_PROFILES_ACTIVE=prod
EVAL_ACTORS_ENABLED=false
DISPATCH_RADIUS_KM=10.0
OFFER_TIMEOUT_SECONDS=30
DISPATCH_WORKER_CONCURRENCY=4
CORS_ALLOWED_ORIGINS=https://<your-frontend-domain>.up.railway.app,http://localhost:5173
```

> **Production Security Note:** Set `EVAL_ACTORS_ENABLED=false` outside evaluation environments.

---

## 3. Verification After Deployment

1. Verify health check:
   ```bash
   curl https://<your-backend-domain>.up.railway.app/actuator/health
   ```
   Expected: `{"status":"UP"}`
2. Open Swagger UI:
   `https://<your-backend-domain>.up.railway.app/docs`
3. Verify SSE tracking headers work without proxy buffering (Railway supports long-lived HTTP/1.1 & HTTP/2 SSE streams out of the box).
4. Run end-to-end verification against your deployed backend:
   ```bash
   python scripts/simulator.py --base-url https://<your-backend-domain>.up.railway.app --orders 50 --riders 20
   ```

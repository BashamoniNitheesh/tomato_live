# Tomato Live — API Documentation

Interactive Swagger UI is available at `GET /docs` and OpenAPI 3 JSON at `GET /v3/api-docs`.

## Standard Error Format

All error responses return consistent JSON without stack traces or credentials:

```json
{
  "timestamp": "2026-12-26T05:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Idempotency-Key header is required",
  "path": "/api/orders"
}
```

---

## 1. Authentication

### Register
`POST /api/auth/register`

```json
{
  "email": "asha@tomato.live",
  "password": "Password123!",
  "role": "CUSTOMER",
  "name": "Asha Rao",
  "phone": "+919876543210",
  "address": "Banjara Hills, Hyderabad",
  "lat": 17.392,
  "lng": 78.491
}
```

Roles: `CUSTOMER`, `RESTAURANT`, `RIDER`, `ADMIN`. For `RIDER`, optional `"capacity": 2`.

### Login
`POST /api/auth/login`

```json
{
  "email": "asha@tomato.live",
  "password": "Password123!"
}
```

Include the returned `token` in subsequent requests as:
`Authorization: Bearer <token>`

---

## 2. Orders

### Create Order (Idempotent)
`POST /api/orders`  
Headers: `Authorization: Bearer <customer_token>`, `Idempotency-Key: <unique-key>`

```json
{
  "restaurantId": "<restaurant-uuid>",
  "deliveryAddress": "12 Market Road",
  "deliveryLat": 17.392,
  "deliveryLng": 78.491,
  "items": [
    { "name": "Hyderabadi Dum Biryani", "quantity": 1, "price": 250 }
  ]
}
```

Response (`201 Created`, or `200 OK` on idempotent replay):
```json
{
  "id": "c7a6b1d2-...",
  "status": "PLACED",
  "total": 250.00,
  "paymentStatus": "PENDING",
  "customerId": "...",
  "restaurantId": "...",
  "riderId": null
}
```

### Get Order
`GET /api/orders/{id}`

### Transition Order Status
`POST /api/orders/{id}/status`

```json
{
  "status": "READY",
  "reason": "Order packed"
}
```

Valid transitions:
- `PLACED -> ACCEPTED`: Only via verified `POST /api/payments/webhook`
- `ACCEPTED -> READY`: `RESTAURANT` owner or `ADMIN` (enqueues into Redis Stream `dispatch:orders`)
- `READY -> PICKED_UP`: Assigned `RIDER` or `ADMIN`
- `PICKED_UP -> DELIVERED`: Assigned `RIDER` or `ADMIN` (releases rider capacity)
- `PLACED | ACCEPTED | READY -> CANCELLED`: Owning `CUSTOMER`, owning `RESTAURANT`, or `ADMIN`

Invalid transitions return `409 Conflict`. Unauthorized role/ownership returns `403 Forbidden`.

---

## 3. Payment Webhook

`POST /api/payments/webhook`

Header: `X-Signature: t=<unix_seconds>,v1=<hex_hmac_sha256>`  
Signing string: `<t>.<exact_raw_request_body>` using `PAYMENT_WEBHOOK_SECRET`.

```json
{
  "id": "payment-event-id",
  "type": "payment.succeeded",
  "data": {
    "order_id": "order-id",
    "amount": 250
  }
}
```

Duplicate `id` values return `409 Conflict`. Amount mismatches return `400 Bad Request`. Invalid/stale signatures return `401 Unauthorized`.

---

## 4. Rider Location & Offers

### Update Location
`POST /api/riders/{id}/location`

```json
{
  "lat": 17.385,
  "lng": 78.486,
  "heading": 90,
  "speed": 25
}
```

### List Active Offers
`GET /api/riders/{id}/offers`

```json
{
  "offers": [
    {
      "offer_id": "...",
      "order_id": "...",
      "rider_id": "...",
      "expires_at": "2026-12-26T05:35:00Z",
      "status": "PENDING"
    }
  ]
}
```

### Accept / Decline Offer
- `POST /api/riders/{id}/offers/{offerId}/accept`
- `POST /api/riders/{id}/offers/{offerId}/decline`

---

## 5. Real-Time SSE Tracking

`GET /api/orders/{id}/track`  
Supports `Authorization: Bearer <token>` or `?token=<jwt>` for browser `EventSource`.

Emits `event: tracking`:
```json
{
  "orderId": "...",
  "status": "PICKED_UP",
  "riderId": "...",
  "lat": 17.385,
  "lng": 78.486,
  "etaMinutes": 8,
  "lastLocationUpdatedAt": "2026-12-26T05:32:00Z",
  "trackingStatus": "LIVE"
}
```

When rider coordinates are unavailable, `lat`, `lng`, and `etaMinutes` are `null`.

---

## 6. AI Customer Support & Delay Analytics

### Ask Support
`POST /api/support/ask`

```json
{
  "orderId": "...",
  "question": "Where is my order?"
}
```

### Operations Analytics (Admin)
`GET /api/admin/analytics`

---

## 7. Automated Evaluation Hook

`POST /api/eval/actors` (requires `EVAL_ACTORS_ENABLED=true`)

```json
{
  "riders": 100,
  "restaurants": 10,
  "customers": 100,
  "near": { "lat": 17.385, "lng": 78.486 },
  "rider_capacity": 2
}
```

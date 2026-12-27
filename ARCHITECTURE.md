# Tomato Live – System Architecture

## 1. Project Overview

Tomato Live is a food delivery order management and real-time rider tracking platform designed to support high-volume order processing.

The application uses a modular monolith architecture with asynchronous rider dispatch and real-time tracking.

## 2. Technology Stack

| Component | Technology |
|---|---|
| Frontend | React, Vite, JavaScript |
| Backend | Java 25, Spring Boot 3.5.10 |
| Database | MySQL 8 |
| Database Migration | Flyway |
| Cache and Messaging | Redis |
| Dispatch | Redis Streams |
| Location Tracking | Redis GEO |
| Real-time Updates | Server-Sent Events (SSE) |
| Authentication | JWT |
| API Documentation | OpenAPI / Swagger |
| Deployment | Render |

## 3. High-Level Architecture

The system consists of the following major components:

1. **React Frontend:** Provides customer, restaurant, and rider interfaces.
2. **Spring Boot Backend:** Handles authentication, orders, payments, dispatch, and tracking.
3. **MySQL Database:** Stores persistent application data.
4. **Redis:** Handles rider locations, asynchronous dispatch events, and real-time updates.
5. **Dispatch Workers:** Process queued orders and assign available riders.
6. **SSE Tracking:** Sends live order and rider location updates to clients.

## 4. Backend Modules

### Authentication and Security
- JWT-based authentication.
- Role-based access for customers, restaurants, riders, and administrators.
- BCrypt password hashing.
- Ownership and authorization checks.

### Order Management
- Order creation and retrieval.
- Idempotency using the `Idempotency-Key` header.
- Order lifecycle management.

Order status flow:

`PLACED → ACCEPTED → READY → PICKED_UP → DELIVERED`

Cancellation is supported according to the order state rules.

### Rider Location Management
- Receives rider GPS location updates.
- Stores location information using Redis GEO.
- Tracks rider activity.
- Marks inactive riders offline after 60 seconds.

### Asynchronous Dispatch
- READY orders are published to Redis Streams.
- Dispatch workers consume queued events.
- Nearby available riders are identified using Redis GEO.
- Rider offers expire after 30 seconds.
- Expired offers can trigger reassignment.

### Payment Processing
- Verifies payment webhook signatures using HMAC-SHA256.
- Validates timestamps and payment amounts.
- Handles duplicate webhook events safely.

### Real-Time Tracking
- Uses Server-Sent Events (SSE).
- Publishes tracking updates through Redis Pub/Sub.
- Provides rider location and estimated arrival information.

### Support and Analytics
- Retrieves order details and timelines.
- Retrieves rider location.
- Classifies delivery delays.
- Provides administrative order analytics.

## 5. Order Processing Flow

1. Customer places an order through the React frontend.
2. Backend validates the request and creates the order.
3. Payment webhook is verified.
4. Restaurant prepares the order.
5. When the order becomes READY, a dispatch event is published to Redis Streams.
6. Dispatch workers identify nearby available riders.
7. An offer is sent to an eligible rider.
8. Rider accepts the offer.
9. Rider location updates are received and stored in Redis.
10. Tracking information is streamed to the frontend using SSE.
11. Order status is updated until delivery is completed.

## 6. Data and Messaging Flow

- **MySQL:** Persistent storage for users, orders, riders, offers, and payment records.
- **Redis GEO:** Stores and searches rider locations.
- **Redis Streams:** Queues dispatch events for asynchronous processing.
- **Redis Pub/Sub:** Distributes tracking updates.
- **SSE:** Streams live updates to connected frontend clients.

## 7. Deployment Architecture

The application is deployed using Render.

- Frontend: Render Static Site.
- Backend: Render Web Service using Docker.
- Database: TiDB Cloud (MySQL-compatible).
- Redis: Upstash Redis.

The frontend communicates with the backend through HTTP APIs and SSE connections.

## 8. Scalability and Reliability

The architecture incorporates:

- Idempotent order creation.
- Asynchronous dispatch processing.
- Database transactions and locking for assignment safety.
- Redis-based location storage.
- Rider offer expiration and reassignment.
- Duplicate payment event protection.
- Real-time tracking through SSE.

These mechanisms help improve reliability and support high-volume order processing.

## 9. API Documentation

Swagger UI:

`/docs`

OpenAPI specification:

`/v3/api-docs`

For API endpoints, request formats, and setup instructions, refer to `API_DOCUMENTATION.md` and `README.md`.
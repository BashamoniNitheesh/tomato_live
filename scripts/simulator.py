#!/usr/bin/env python3
"""
Tomato Live Load & Concurrency Simulator
Generates 100 moving riders (5s GPS cadence) and 200 concurrent orders
through the full lifecycle: PLACED -> ACCEPTED (signed webhook) -> READY -> DISPATCH -> ACCEPT -> PICKED_UP -> DELIVERED.
"""
import argparse
import concurrent.futures
import hashlib
import hmac
import json
import random
import threading
import time
import urllib.error
import urllib.request
import uuid


def http_json(base_url, method, path, body=None, token=None, headers=None):
    url = f"{base_url.rstrip('/')}{path}"
    raw = json.dumps(body).encode("utf-8") if body is not None else None
    req_headers = {"Content-Type": "application/json"}
    if token:
        req_headers["Authorization"] = f"Bearer {token}"
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(url, data=raw, headers=req_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        payload = e.read().decode("utf-8", errors="ignore")
        return e.code, payload


def sign_webhook(secret, raw_body_str):
    ts = int(time.time())
    signed = f"{ts}.{raw_body_str}".encode("utf-8")
    digest = hmac.new(secret.encode("utf-8"), signed, hashlib.sha256).hexdigest()
    return f"t={ts},v1={digest}"


def main():
    parser = argparse.ArgumentParser(description="Tomato Live 200-order / 100-rider simulator")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--webhook-secret", default="whsec_aiopen_r2_test")
    parser.add_argument("--orders", type=int, default=200)
    parser.add_argument("--riders", type=int, default=100)
    parser.add_argument("--restaurants", type=int, default=10)
    parser.add_argument("--customers", type=int, default=100)
    parser.add_argument("--capacity", type=int, default=2)
    args = parser.parse_args()

    print(f"[1/4] Provisioning {args.riders} riders, {args.restaurants} restaurants, {args.customers} customers...")
    status, actors = http_json(args.base_url, "POST", "/api/eval/actors", {
        "riders": args.riders,
        "restaurants": args.restaurants,
        "customers": args.customers,
        "near": {"lat": 17.385, "lng": 78.486},
        "rider_capacity": args.capacity,
    })
    if status not in (200, 201):
        raise RuntimeError(f"Failed to provision actors ({status}): {actors}")

    riders = actors["riders"]
    restaurants = actors["restaurants"]
    customers = actors["customers"]
    rest_token_by_id = {r["id"]: r["token"] for r in restaurants}
    print(f"      Provisioned {len(riders)} riders, {len(restaurants)} restaurants, {len(customers)} customers.")

    stop_event = threading.Event()
    stats = {
        "pings": 0,
        "orders_created": 0,
        "webhooks_ok": 0,
        "ready_ok": 0,
        "offers_accepted": 0,
        "delivered": 0,
        "errors": 0,
    }
    lock = threading.Lock()
    delivered_orders = set()

    def rider_worker(idx, rider):
        lat = 17.385 + ((idx % 10) - 5) * 0.0012
        lng = 78.486 + (((idx // 10) % 10) - 5) * 0.0012
        last_ping = 0.0
        while not stop_event.is_set():
            now = time.time()
            if now - last_ping >= 5.0:
                lat += random.uniform(-0.0005, 0.0005)
                lng += random.uniform(-0.0005, 0.0005)
                st, _ = http_json(args.base_url, "POST", f"/api/riders/{rider['id']}/location", {
                    "lat": round(lat, 6),
                    "lng": round(lng, 6),
                    "heading": 90,
                    "speed": 25,
                }, token=rider["token"])
                if st == 200:
                    with lock:
                        stats["pings"] += 1
                last_ping = now

            st, offer_resp = http_json(args.base_url, "GET", f"/api/riders/{rider['id']}/offers", token=rider["token"])
            if st == 200 and isinstance(offer_resp, dict):
                for offer in offer_resp.get("offers", []):
                    ast, _ = http_json(
                        args.base_url,
                        "POST",
                        f"/api/riders/{rider['id']}/offers/{offer['offer_id']}/accept",
                        token=rider["token"],
                    )
                    if ast == 200:
                        oid = offer["order_id"]
                        with lock:
                            stats["offers_accepted"] += 1
                        http_json(args.base_url, "POST", f"/api/orders/{oid}/status", {"status": "PICKED_UP"}, token=rider["token"])
                        dst, _ = http_json(args.base_url, "POST", f"/api/orders/{oid}/status", {"status": "DELIVERED"}, token=rider["token"])
                        if dst == 200:
                            with lock:
                                stats["delivered"] += 1
                                delivered_orders.add(oid)
            time.sleep(0.35)

    print("[2/4] Starting 100 moving rider threads (5s GPS cadence + offer consumer)...")
    rider_pool = concurrent.futures.ThreadPoolExecutor(max_workers=len(riders))
    rider_futures = [rider_pool.submit(rider_worker, i, r) for i, r in enumerate(riders)]

    def create_pay_ready(order_idx):
        customer = customers[order_idx % len(customers)]
        restaurant = restaurants[order_idx % len(restaurants)]
        rest_token = rest_token_by_id[restaurant["id"]]

        st, order = http_json(
            args.base_url,
            "POST",
            "/api/orders",
            {
                "restaurantId": restaurant["id"],
                "deliveryAddress": f"Sector {order_idx}, Hyderabad",
                "deliveryLat": 17.390 + (order_idx % 7) * 0.002,
                "deliveryLng": 78.490 + (order_idx % 7) * 0.002,
                "items": [{"name": "Tomato Biryani", "quantity": 1, "price": 250}],
            },
            token=customer["token"],
            headers={"Idempotency-Key": f"sim-{uuid.uuid4()}"},
        )
        if st not in (200, 201):
            with lock:
                stats["errors"] += 1
            return None
        with lock:
            stats["orders_created"] += 1

        order_id = order["id"]
        webhook_body = json.dumps({
            "id": f"evt-sim-{order_id}",
            "type": "payment.succeeded",
            "data": {"order_id": order_id, "amount": 250},
        })
        sig = sign_webhook(args.webhook_secret, webhook_body)
        req = urllib.request.Request(
            f"{args.base_url.rstrip('/')}/api/payments/webhook",
            data=webhook_body.encode("utf-8"),
            headers={"Content-Type": "application/json", "X-Signature": sig},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=20) as resp:
                if resp.status == 200:
                    with lock:
                        stats["webhooks_ok"] += 1
        except Exception:
            with lock:
                stats["errors"] += 1
            return None

        rst, _ = http_json(args.base_url, "POST", f"/api/orders/{order_id}/status", {"status": "READY"}, token=rest_token)
        if rst == 200:
            with lock:
                stats["ready_ok"] += 1
        else:
            with lock:
                stats["errors"] += 1
        return order_id

    print(f"[3/4] Dispatching {args.orders} concurrent orders...")
    t0 = time.time()
    with concurrent.futures.ThreadPoolExecutor(max_workers=24) as order_pool:
        order_ids = list(order_pool.map(create_pay_ready, range(args.orders)))

    print("[4/4] Waiting for riders to accept and deliver all dispatched orders...")
    deadline = time.time() + 90
    while time.time() < deadline:
        with lock:
            done_count = len(delivered_orders)
        if done_count >= stats["ready_ok"] and stats["ready_ok"] > 0:
            break
        time.sleep(1.0)

    elapsed = time.time() - t0
    stop_event.set()
    rider_pool.shutdown(wait=True, cancel_futures=True)

    print("\n=== TOMATO LIVE SIMULATION SUMMARY ===")
    print(f"Elapsed seconds : {elapsed:.2f}")
    for k, v in stats.items():
        print(f"{k:16s}: {v}")
    print(f"Delivered unique: {len(delivered_orders)} / {args.orders}")


if __name__ == "__main__":
    main()

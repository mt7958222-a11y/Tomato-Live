#!/usr/bin/env python3
"""Mock payment provider. Usage: python3 pay.py <order_id> <amount in paise>"""
import hashlib, hmac, json, sys, time, urllib.request
order, amount = int(sys.argv[1]), int(sys.argv[2])
body = json.dumps({"id": f"evt_{time.time_ns()}", "type": "payment.succeeded", "data": {"order_id": order, "amount": amount}}).encode()
t = str(int(time.time()))
sig = hmac.new(b"whsec_aiopen_r2_test", t.encode() + b"." + body, hashlib.sha256).hexdigest()
req = urllib.request.Request("http://localhost:8080/api/payments/webhook", body,
    {"Content-Type": "application/json", "X-Signature": f"t={t},v1={sig}"})
print(urllib.request.urlopen(req).read().decode())

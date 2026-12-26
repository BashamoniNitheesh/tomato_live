param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$WebhookSecret = "whsec_aiopen_r2_test"
)

$ErrorActionPreference = "Stop"

function Sign-Webhook {
    param([string]$Secret, [string]$RawBody)
    $ts = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $signed = "$ts.$RawBody"
    $hmac = New-Object System.Security.Cryptography.HMACSHA256
    $hmac.Key = [System.Text.Encoding]::UTF8.GetBytes($Secret)
    $hashBytes = $hmac.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($signed))
    $hex = ($hashBytes | ForEach-Object { $_.ToString("x2") }) -join ""
    return "t=$ts,v1=$hex"
}

Write-Host "1. Checking Health..."
$health = Invoke-RestMethod -Uri "$BaseUrl/actuator/health" -Method Get
Write-Host "Health: $($health | ConvertTo-Json -Compress)"

Write-Host "2. Provisioning eval actors..."
$actors = Invoke-RestMethod -Uri "$BaseUrl/api/eval/actors" -Method Post -ContentType "application/json" -Body '{"riders":3,"restaurants":1,"customers":1,"near":{"lat":17.385,"lng":78.486},"rider_capacity":2}'
$customerToken = $actors.customers[0].token
$restaurantId = $actors.restaurants[0].id
$restaurantToken = $actors.restaurants[0].token

Write-Host "3. Creating order with Idempotency-Key..."
$idemKey = [guid]::NewGuid().ToString()
$orderBody = @{
    restaurantId = $restaurantId
    deliveryAddress = "12 Tomato Street"
    deliveryLat = 17.392
    deliveryLng = 78.491
    items = @(@{ name = "Tomato Biryani"; quantity = 1; price = 250 })
} | ConvertTo-Json -Compress

$order = Invoke-RestMethod -Uri "$BaseUrl/api/orders" -Method Post -ContentType "application/json" -Headers @{
    "Authorization" = "Bearer $customerToken"
    "Idempotency-Key" = $idemKey
} -Body $orderBody
Write-Host "Created Order: $($order.id) status=$($order.status) total=$($order.total)"

Write-Host "4. Testing signed payment webhook..."
$rawWebhook = "{`"id`":`"evt-$([guid]::NewGuid())`",`"type`":`"payment.succeeded`",`"data`":{`"order_id`":`"$($order.id)`",`"amount`":250}}"
$sig = Sign-Webhook -Secret $WebhookSecret -RawBody $rawWebhook
$paid = Invoke-RestMethod -Uri "$BaseUrl/api/payments/webhook" -Method Post -ContentType "application/json" -Headers @{ "X-Signature" = $sig } -Body $rawWebhook
Write-Host "Webhook Result: $($paid | ConvertTo-Json -Compress)"

Write-Host "5. Marking order READY..."
$ready = Invoke-RestMethod -Uri "$BaseUrl/api/orders/$($order.id)/status" -Method Post -ContentType "application/json" -Headers @{ "Authorization" = "Bearer $restaurantToken" } -Body '{"status":"READY"}'
Write-Host "Order Status: $($ready.status)"

Start-Sleep -Seconds 2
Write-Host "6. Polling rider offers & accepting..."
$accepted = $false
foreach ($rider in $actors.riders) {
    $offers = Invoke-RestMethod -Uri "$BaseUrl/api/riders/$($rider.id)/offers" -Method Get -Headers @{ "Authorization" = "Bearer $($rider.token)" }
    if ($offers.offers.Count -gt 0) {
        $offerId = $offers.offers[0].offer_id
        $acc = Invoke-RestMethod -Uri "$BaseUrl/api/riders/$($rider.id)/offers/$offerId/accept" -Method Post -Headers @{ "Authorization" = "Bearer $($rider.token)" }
        Write-Host "Accepted Offer: $($acc | ConvertTo-Json -Compress)"

        $picked = Invoke-RestMethod -Uri "$BaseUrl/api/orders/$($order.id)/status" -Method Post -ContentType "application/json" -Headers @{ "Authorization" = "Bearer $($rider.token)" } -Body '{"status":"PICKED_UP"}'
        Write-Host "Picked Up: $($picked.status)"

        $support = Invoke-RestMethod -Uri "$BaseUrl/api/support/ask" -Method Post -ContentType "application/json" -Headers @{ "Authorization" = "Bearer $customerToken" } -Body "{`"orderId`":`"$($order.id)`",`"question`":`"Where is my order?`"}"
        Write-Host "Support Answer: $($support.answer)"

        $deliv = Invoke-RestMethod -Uri "$BaseUrl/api/orders/$($order.id)/status" -Method Post -ContentType "application/json" -Headers @{ "Authorization" = "Bearer $($rider.token)" } -Body '{"status":"DELIVERED"}'
        Write-Host "Delivered: $($deliv.status)"
        $accepted = $true
        break
    }
}
if (-not $accepted) {
    throw "No rider received an offer within timeout!"
}
Write-Host "ALL SMOKE CHECKS PASSED!"

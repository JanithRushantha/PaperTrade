# Edge cases

[Back to README](../README.md)

## Network and market prices

- Lost connection or silent socket: the app marks prices stale and disables order confirmation. A 15-second watchdog restarts a silent stream. Retries use randomized exponential backoff, capped at 30 seconds.
- Old or duplicate market events: trade IDs and exchange timestamps are checked. A quote must be at most 10 seconds old at confirmation, including time since receipt. A badly set device clock can cause this check to fail.
- Rate limiting: HTTP 429 and 418 use Binance's `Retry-After` header to delay new REST requests and WebSocket handshakes. The fallback waits are 60 and 300 seconds respectively. Manual refresh has a five-second cooldown.
- Failed chart request: REST history retries independently of the live streams. Requests time out after 20 seconds, and incoming payload sizes, prices and candle timestamps are checked.

## Orders and persistence

- Price changes while entering an order: the estimate updates with the live feed. The final quantity and balance are checked again at confirmation using the captured price and latest committed wallet.
- Insufficient balance: Buy and Sell have separate affordability checks. Max buy rounds down to eight decimal places; Max sell uses the available BTC. Invalid quantities cannot be submitted.
- Rapid taps: overlapping submissions are blocked. The Room transaction also protects against concurrent updates and overspending.
- Database failure: a partially completed order is rolled back. Successful orders have a saved ledger ID, which helps identify a fill if the app closes before its confirmation is shown.
- App restart offline: balances, history and the last saved price are restored, but no order can use the cached price. The order sheet remains read-only with respect to trading until a fresh quote arrives.

## Trade-offs

The rate-limit cooldown is kept in memory. Chart history and order drafts are not stored across process death. The ledger supports checking the result of an interrupted order, but there is no automatic order retry or persistent request-ID deduplication. Large-ledger pagination and extended performance profiling would be useful future improvements.

[Binance market-data documentation](https://developers.binance.com/docs/binance-spot-api-docs/rest-api/market-data-endpoints)

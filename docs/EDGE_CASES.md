# Production edge cases

PaperTrade is a local, no-fee simulator. There are no authenticated exchange orders or real funds.

## Market-data resilience

- HTTP 429 and 418: honor Binance's `Retry-After` in seconds. Use a conservative fallback of 60 seconds (429) or 300 seconds (418) when missing or invalid. An application-scoped monotonic gate delays new REST calls and WebSocket handshakes; a shorter response cannot shorten an existing wait. Already-open streams can continue delivering valid data. The gate is process-local, not persisted across process death; requests already in flight cannot be withdrawn retroactively.
- Retry policy: randomized exponential backoff (1–30 seconds); backoff resets only after a socket has remained active with accepted data for at least 30 seconds. Manual reconnect is limited to once per five seconds and cannot bypass the server cooldown.
- Historical data: a single conflated backfill worker retries independently of the live chart stream, preserving accepted live snapshots during a slow REST call. The worker is cancelled when the visible market session stops.
- REST: 20-second total call timeout, 256 KiB decompressed body ceiling, at most 100 one-minute candles, aligned timestamps, no far-future candles relative to the server Date header (or the device wall clock when absent).
- WebSockets: reject malformed or oversized text events, unexpected symbols/intervals, implausible candle timestamps and nonpositive, oversized or exponent-notation prices. Price parsing is bounded before BigDecimal creation. The text limit is applied after OkHttp receives the frame; it is not a transport-level message-size cap.
- Clock disagreement: stale or far-future trade timestamps are rejected, and a specific diagnostic is displayed if the feed cannot provide a fresh quote. No attempt is made to silently correct the user's device clock.

Reference: https://developers.binance.com/en/docs/products/spot/rest-api (rate limits and public market data).

## Orders and local state

- Buy and sell affordability are assessed independently for immediate feedback. The existing authoritative validation inside the Room transaction remains unchanged and rechecks funds at the captured tap-time quote. A Max buy amount is rounded **down** to whole satoshis; Max sell uses existing BTC. An estimate may become unaffordable before tap because price changes.
- Decimal input accepts a single locale-specific decimal separator or a dot, normalizing to the existing exact decimal format. Thousands/group separators, exponent notation and more than eight BTC decimal places remain unsupported. In decimal-comma locales a single comma is interpreted as decimal, not grouping; the normalized value is visible in the field.
- Filled orders expose the existing persisted ledger ID, both in order feedback and Activity. The last filled order is visible after a restart to help reconcile an interrupted confirmation. No automatic trade retries or exactly-once cross-process request-id mechanism is introduced.
- No database schema migration or runtime dependency additions in this patch. Existing wallet, quote and ledger persistence are retained.

## Verification

Run on the development machine:

```sh
./gradlew assembleDebug testDebugUnitTest
./gradlew connectedDebugAndroidTest
./gradlew lintDebug
```

New tests exercise cooldown extension/cancellation, randomized backoff, independent history retries, malformed and oversized data, a simulated rate-limited WebSocket handshake, maximum affordable quantity, price jumps, locale input, UI affordability, and 5,000 deterministic mixed orders with wallet/ledger conservation checks. MockWebServer is a test-only dependency pinned to the existing OkHttp version. All transport tests use localhost fixtures, not the live exchange.

### Manual acceptance checks

1. Upgrade the existing app without clearing data. Confirm balances, history and offline valuation survive.
2. Enter an unaffordable BTC amount. Buy is disabled with a reason; Sell is independently enabled or disabled based on holdings. Test Max buy and Max sell with a live price; a fast price rise can invalidate a max-buy estimate.
3. Make a small valid order. Verify its reference appears in confirmation and Activity. Force-stop, reopen and verify the last filled reference remains visible. Do not retry an uncertain order until checking Activity.
4. Enable airplane mode, restart, then reconnect. Check cached valuation, disabled trading while stale and fresh chart/price recovery. Rapidly tap manual refresh; the control should temporarily disable.
5. Temporarily select a decimal-comma locale and enter `0,01`; confirm it normalizes to `0.01`. Restore the normal locale afterward.
6. Check incorrect device date/time produces a timestamp diagnostic when the exchange delivers events but they fail freshness checks. Restore automatic date/time and verify recovery. A wrong clock may also prevent TLS connection, in which case no exchange timestamp is available to diagnose.
7. Rotate, background, lock/unlock and switch between Wi-Fi/mobile data. Check no unexpected balance or ledger changes. Try larger font sizes, TalkBack and a small-screen emulator.

The local assertion harness is not a substitute for Gradle, MockWebServer, Room or device tests. Full Android instrumentation, long-running performance profiling, large-ledger pagination, dependency audit and release APK smoke testing remain separate final QA tasks. Historical chart data is not stored across process death.

## Chart-first trading interface (06.2)

- The Trade tab puts live market data first, with expandable OHLC information and persistent Buy/Sell entry points above the bottom navigation. Those entry points only open a review sheet; they never execute an order.
- The order sheet is side-specific: it exposes the correct balance, Max shortcut, estimated cost or proceeds, and one explicit confirmation action. Live price, quantity validity and affordability remain reactive while the sheet is open. A disconnected user can open the sheet to inspect the draft and see why confirmation is unavailable, but cannot trade.
- Closing the sheet does not submit anything. During an in-flight order, confirmation, editing and explicit dismissal are locked; the existing transaction, freshness and overlap protections still apply. No automatic submission or retry on recreation. The saved sheet side may survive recreation, but the draft is held in the ViewModel and is not persisted after process death. The last filled ledger reference remains available for reconciliation.
- Visual direction feedback samples the live price at most twice per second; displayed numerical values and the authoritative captured quote are not sampled or animated. Allocation animation affects the visual bar only. Haptics occur on explicit candle taps and new successful order feedback, not on incoming prices.
- The Activity screen uses compact chronological rows but retains the order reference, quantity, exact execution price, total and timestamp. Portfolio and history continue to consume the same ViewModel and Room flows.
- Native Compose sheet animations and scrollable content support keyboard and small-screen use. Check the sheet with large fonts, landscape, system back, rotation and TalkBack. The UI tests cover opening without execution, side-specific confirmation, blocked confirmation on stale/invalid/unaffordable input, in-flight locking, success feedback and OHLC expansion.

# Architecture and design decisions

[Back to README](../README.md)

## 1. Project structure

All Kotlin code is under `app/src/main/java/com/next/papertrade/`. There is one Android application module.

| Package / class | Responsibility |
| --- | --- |
| `MainActivity`, `PaperTradeApplication`, `di/AppContainer` | Activity lifecycle, Compose entry point and process-scoped object construction. |
| `ui/trading/MarketViewModel`, `MarketUiState` | Market session, wallet and ledger observation, price freshness, order actions and observable screen state. |
| `ui/trading/MarketScreen`, `OrderPanel`, `PortfolioPanels`, `TradingComponents` | Three-tab UI, order entry, valuation, activity and UI feedback. |
| `ui/trading/CandlestickChart`, `ChartGeometry` | Native chart drawing, viewing windows, OHLC selection and time/price coordinate mapping. |
| `ui/trading/PortfolioMetrics`, `TradePresentation` | Presentation calculations, formatting and history filters. |
| `ui/theme` | Material theme, typography and palette. |
| `domain/TradingEngine`, `domain/model` | Immutable financial data, quantity validation, deterministic buy/sell calculations and wallet valuation. |
| `domain/MarketFreshness`, `CandleSeries` | Quote freshness rules and bounded chronological candle merging. |
| `data/remote/BinanceMarketParser`, `MarketRetryPolicy`, `MarketRequestGate` | Validate market payloads; calculate retry delays and share server-request cooldowns. |
| `data/repository/MarketRepository` | Public REST calls and cold WebSocket flows over OkHttp. |
| `data/repository/WalletRepository`, `TradingRepository`, `MarketPriceRepository` | Initialize and observe wallets, execute transactions and cache market prices. |
| `data/local` | Room entities, DAOs, schema and migration. |

The single-module structure deliberately avoids unnecessary framework dependencies and build complexity. Repositories are concrete classes in this version; the pure domain layer is directly testable without Android. Repository endpoints, client, and clock/gate inputs can be injected for localhost transport tests. Full ViewModel integration tests with fake sources would be a useful future extension.

## 2. Remote data and lifecycle

| Operation | Endpoint | Purpose |
| --- | --- | --- |
| Historical candles | `https://data-api.binance.vision/api/v3/klines?symbol=BTCUSDT&interval=1m&limit=100` | Initial chart and history backfill on reconnect. |
| Live trades | `wss://data-stream.binance.vision:443/ws/btcusdt@trade` | Latest accepted executable quote and valuation. |
| Live klines | `wss://data-stream.binance.vision:443/ws/btcusdt@kline_1m` | Real exchange OHLC updates for the chart. |

`MarketRepository` adapts OkHttp callbacks to cancellable suspending REST calls and `callbackFlow` WebSocket streams. The trade stream is conflated because the latest accepted price is what the UI and order submission need; the chart stream uses a buffered channel and reconnects rather than silently dropping updates if the buffer is full.

`MainActivity.onStart()` starts the market session. `onStop()` cancels it. `awaitClose` cancels each socket when collection ends. `MarketViewModel` guards against starting multiple active sessions, and the Activity collects `StateFlow` using `collectAsStateWithLifecycle`. Wallet and ledger observation are independent of the network session.

Chart data is retained in memory for at most 100 one-minute slots. REST backfills missed minutes, while the merge logic retains appropriate live updates that arrived during the request. Missing minutes are not fabricated. The chart renders the latest candle close separately from the trade-price stream.

### Freshness and recovery

- Accepted trade ticks are ordered by exchange timestamp and trade ID; duplicate and out-of-order ticks are rejected.
- Exchange events over 10 seconds old, or over 30 seconds ahead of the device clock, are rejected. Modest future clock skew is tolerated.
- Monotonic elapsed time since receipt plus the accepted exchange age determines whether the quote is still eligible for execution (10-second maximum age).
- The ViewModel checks freshness again at the moment of submission even if the UI has not yet updated its connection label.
- Both streams have 15-second silent-data watchdogs and randomized exponential backoff (1–30 seconds). Backoff resets after at least 30 seconds of accepted-data session activity, not after a single message.
- HTTP 429/418 responses extend a shared monotonic request gate using `Retry-After` seconds (fallback 60/300 seconds). It gates new REST calls and WebSocket handshakes; a five-second manual-refresh cooldown also prevents repeated reconnect taps. Existing connections may remain active.
- A single conflated backfill worker retries failed REST history independently of the kline socket; history requests have a 20-second total timeout and a 256 KiB decompressed body ceiling.
- Market payloads are checked for valid bounded decimal prices, expected symbols and intervals, timestamp alignment and plausible OHLC relationships.
- The cache writer coalesces pending ticks, delays two seconds between writes, and never overwrites a newer persisted quote with an older one.

Network availability is represented by the state of actual market data, rather than merely assuming a Wi-Fi or mobile connection means that Binance is reachable.

## 3. Trade execution

```mermaid
sequenceDiagram
    actor User
    participant UI as Compose
    participant VM as MarketViewModel
    participant Repo as TradingRepository
    participant DB as Room
    participant Engine as TradingEngine
    User->>UI: Open Buy or Sell review sheet
    UI-->>User: Show balance, live quote and estimate
    User->>UI: Confirm order
    UI->>VM: submitOrder(side)
    VM->>VM: Capture quantity and fresh tick; guard overlapping orders
    alt No fresh price or invalid input
        VM-->>UI: Reject without a trade
    else Eligible order
        VM->>Repo: execute(side, quantity, captured tick, time)
        Repo->>DB: Begin transaction; read current wallet
        Repo->>Engine: Validate and calculate against current balances
        alt Insufficient funds / invalid order
            Engine-->>Repo: Rejected
            Repo-->>VM: Rejected
        else Filled
            Engine-->>Repo: Updated wallet and trade
            Repo->>DB: Update wallet and insert ledger
            Repo->>DB: Save quote if newer
            Note over Repo,DB: Commit together, or roll back if a write fails
            Repo-->>VM: Filled result
            DB-->>VM: Wallet and ledger Flow updates via repositories
        end
        VM-->>UI: StateFlow updates and order feedback
    end
```

The immutable `MarketTick` is captured synchronously at explicit confirmation, not when opening the sheet. The database transaction does not make an HTTP request or fetch a newer quote. The review sheet shows independent buy/sell affordability and Max shortcuts; Max buy rounds down to whole satoshis. During submission, the sheet locks edits and confirmation. The UI submission guard prevents overlapping orders from that ViewModel, while the transaction reads the latest committed wallet to prevent concurrent overspending.

For BTC quantity `q` and captured price `p`, the exact notional is `q * p`.

| Order | USD after | BTC after | Validation |
| --- | --- | --- | --- |
| Buy | USD - notional | BTC + q | USD >= notional |
| Sell | USD + notional | BTC - q | BTC >= q |

For example, buying 0.01 BTC at $60,000.25 from the initial wallet costs exactly $600.0025, leaving $9,399.9975 and 0.01000000 BTC. At the same price, portfolio value is still $10,000 because there are no fees or slippage.

Amounts are `BigDecimal` values constructed from decimal strings. Only chart geometry and display allocation ratios use floating point. The UI rounds USD values for display, and tiny positive trade amounts below one cent are labeled accordingly. Invalid, negative, zero and over-precision quantities are rejected; BTC is limited to eight fractional digits.

## 4. Database and portfolio valuation

| Table | Purpose |
| --- | --- |
| `wallet` | Singleton row (ID 1) with exact USD and BTC balance strings. |
| `trades` | Auto-generated ID, side, quantity, captured execution price, total USD and execution timestamp. Indexed by execution time. |
| `market_price` | Singleton last-known quote, its exchange trade timestamp and trade ID. |

The initial wallet is inserted with `OnConflictStrategy.IGNORE`, so initialization is idempotent and never resets existing balances. The explicit migration from version 1 to 2 adds only `market_price`. Both exported schema JSON files are versioned in `app/schemas/`.

The ledger is ordered by execution timestamp descending, then ID descending for stable ordering at equal timestamps. The wallet and ledger are observed separately through Room flows, so their UI notifications may arrive at different instants; the underlying committed database transaction is atomic. The filled order ID appears in the sheet and Activity, and the last filled order remains available after restart for reconciliation.

Portfolio value is derived from the wallet and one market quote snapshot:

`portfolio = USD balance + BTC balance * quote price`

When no quote is available, a cash-only wallet can still be valued; a wallet containing BTC reports the total as unavailable rather than treating BTC as worthless. A persisted quote is valid for an estimated offline valuation but never for order execution. The latest accepted live quote is preferred when available. A new process restores the balances, ledger and last-known quote, but requires a fresh live quote before trading.

## 5. Deliberate trade-offs / future work

- No background market streaming: sessions follow Activity visibility to conserve resources. Prices and candles may change while the app is backgrounded; reconnection reloads history.
- No full order-book simulation, trading fees, realized cost basis, or advanced order types; these are outside the assignment's local market-order model.
- No persistent historical candle database. Offline chart history survives only while held in memory.
- No custom production signing or store deployment. The submission artifact is an installable debug build.
- Localhost MockWebServer tests cover selected REST and WebSocket failures; full ViewModel integration, real network recovery and lifecycle behavior still require additional testing.
- Server cooldowns do not survive process death. An interrupted confirmation can be reconciled through the ledger, but there is no persistent request-ID deduplication across process restarts. The order draft is not persisted after process death.
- The chart-first UI uses native sheet motion, optional system haptics and sampled price-direction color feedback. Displayed numeric prices and the execution quote remain immediate; the allocation animation is presentation only.
- The app relies on a reasonably synchronized device clock. Severe skew intentionally causes fresh-price validation to fail closed.
- Wallet/ledger queries are suitable for this small simulator; pagination and retention policies would be appropriate for a much larger ledger.

See [production edge cases](EDGE_CASES.md) for detailed recovery rules and verification scenarios.

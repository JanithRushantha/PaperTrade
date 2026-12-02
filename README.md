# PaperTrade

A native Android paper-trading simulator for Bitcoin, built for the NEXT Ventures mobile developer technical assessment. It combines public Binance market data with a completely local order engine, persistent wallets, and an interactive candlestick chart.

**No real money, authenticated trading endpoints, API keys, or account registration.**

## Run the app

### Install the assessment APK

The assessment APK is generated at [`dist/PaperTrade.apk`](dist/PaperTrade.apk) by the packaging script below. Install it on Android 8.0 (API 26) or newer, using a device or emulator that supports APK sideloading. An internet connection and automatic device date/time are recommended for live market data. The local wallet and trade history remain accessible offline.

With ADB connected:

```bash
adb install -r dist/PaperTrade.apk
```

The distributed build is a debug-signed assessment APK, not a production-signed store release. No signing credentials are needed to build it.

### Build from source

Prerequisites:

- Android Studio with support for the project's Android Gradle Plugin and Android SDK 37.
- Android SDK 37 installed through SDK Manager, with the SDK configured through Android Studio (`local.properties`) or `ANDROID_HOME`.
- JDK 25 for the pinned Gradle 9.6.0 daemon toolchain (see `gradle/gradle-daemon-jvm.properties`).
- Internet access for initial dependency/toolchain downloads.

Clone this repository (access is required if it is private), open the repository root in Android Studio, let Gradle sync, and run the `app` configuration on an Android device or emulator.

Or, from the repository root on macOS/Linux:

```bash
./gradlew :app:assembleDebug
```

On Windows, use `gradlew.bat :app:assembleDebug` in place of `./gradlew`.

Build output: `app/build/outputs/apk/debug/app-debug.apk`.

To run unit tests and prepare the submission APK on macOS/Linux:

```bash
bash scripts/build-apk.sh
```

On Windows, run `gradlew.bat :app:testDebugUnitTest :app:assembleDebug`, then copy the generated APK to `dist/PaperTrade.apk` after a successful build.

## What it does

- **Trade:** initial historical BTCUSDT candles via REST, live trade prices and one-minute candle updates over independent WebSocket streams, 30/60/100-minute viewing windows, expandable OHLC inspection, and persistent Buy/Sell actions that open a side-specific order review sheet. A trade executes only when the user confirms.
- **Portfolio:** USD and BTC balances, current or last-known portfolio valuation, change relative to the initial $10,000, and asset allocation.
- **Activity:** locally persisted orders, newest first, with side, quantity, execution price, notional, execution time and persisted order reference; filter by all, buys or sells.
- **Offline behavior:** wallet, trade history and last persisted price survive process restart. Cached prices are explicitly marked as non-live and cannot authorize new orders.

On first launch, the wallet contains **$10,000 USD and 0 BTC**. Binance's BTCUSDT quote is displayed as USD as specified in the assessment. Orders are simulated locally; they never call a remote trade endpoint.

## Architecture

A single Gradle module uses MVVM, unidirectional UI state and repositories, with manual application-scoped dependency injection. The pure Kotlin trading engine is independent of Android, networking and persistence.

```mermaid
flowchart TD
    UI["Compose: Trade / Portfolio / Activity"]
    VM["MarketViewModel / StateFlow"]
    MR["MarketRepository"]
    WR["WalletRepository"]
    TR["TradingRepository"]
    QR["MarketPriceRepository"]
    API["Binance REST + WebSockets"]
    DB[("Room / SQLite")]
    ENG["Pure Kotlin TradingEngine"]
    UI -->|"User actions"| VM
    VM -->|"UI state"| UI
    MR -->|"Candles and ticks"| VM
    MR <-->|"Public market data"| API
    VM --> WR
    VM --> TR
    VM --> QR
    WR <--> DB
    TR <-->|"Atomic transaction"| DB
    TR -->|"Validate and calculate"| ENG
    QR <--> DB
```

See [architecture and trade execution](docs/ARCHITECTURE.md) for detailed data flow, persistence, reliability decisions and limitations.

### Key engineering decisions

| Decision | Rationale |
| --- | --- |
| `BigDecimal` and decimal strings in SQLite | Preserve exact price and quantity arithmetic; round only for display. |
| Capture a fresh WebSocket tick at explicit confirmation | Execute using a single immutable price snapshot, not a later or cached quote. |
| `RoomDatabase.withTransaction` | Read the current wallet, validate, update balances, insert the ledger entry and persist the execution quote together. |
| `Flow` / `StateFlow` and lifecycle-aware collection | Local and remote data feed observable screen state; sockets stop when the Activity is no longer visible. |
| Native Compose Canvas | No external chart library; timestamp-aware scaling and accessible OHLC inspection controls. |
| Separate chart and trade sockets | Chart and trade recovery run independently; a shared request gate honors exchange rate limits. |
| Defensive network and input handling | Bound REST payloads, validate market events, retry failed history independently and respect server cooldowns. |
| Reactive order review | Show live affordability, estimated cost/proceeds and Max shortcuts; validate again against the committed wallet. |
| Persist valuation inputs | Recompute portfolio value from balances and last-known price, avoiding a redundant independently mutable total. |

### Technology stack

Kotlin, Jetpack Compose, Material 3, Android ViewModel, Coroutines/Flow, OkHttp, Kotlinx Serialization JSON, Room/KSP, JUnit 4, test-only MockWebServer and Compose UI tests. The exact dependency versions are pinned in [`gradle/libs.versions.toml`](gradle/libs.versions.toml).

## Testing

```bash
# JVM unit tests (financial logic, parser, mock transport, chart and UI state)
./gradlew :app:testDebugUnitTest

# Room persistence, migration, rollback, concurrent orders and Compose UI tests
# Requires a connected device or running emulator.
./gradlew :app:connectedDebugAndroidTest

# Android static analysis
./gradlew :app:lintDebug
```

The project includes 77 JVM test methods and 20 Android instrumentation test methods (including the Android Studio template smoke tests). The suite includes a deterministic 5,000-order conservation test and localhost HTTP/WebSocket failure fixtures. See [QA and assessment coverage](docs/QA.md) and [production edge cases](docs/EDGE_CASES.md) for reproducible checks and safeguards. A test count describes the included suite, not a claim that all device tests have been executed on every configuration.

## Scope and limitations

- Simulated market orders only, using BTC quantities up to eight decimal places; no fees, slippage, leverage, limit orders, deposits or withdrawals.
- Trading requires a fresh WebSocket quote, but executing an order itself is entirely local.
- Historical candles are fetched again after process restart; the database persists the last quote, wallet and trade ledger, not chart history.
- Portfolio change is total mark-to-market change from starting capital, not realized P&L.
- The latest candle close can differ from the live trade price because the streams have different update cadences.
- Server cooldowns are process-local. Persisted order references help reconcile interrupted confirmations, but are not a cross-process idempotency mechanism.
- Large-ledger pagination and long-running resource profiling are outside the current implementation.
- Binance connectivity depends on network availability and regional access. A badly misconfigured device clock can prevent a quote from being treated as fresh.

## Market data references

- [Binance Spot REST market data](https://developers.binance.com/docs/binance-spot-api-docs/rest-api/market-data-endpoints)
- [Binance Spot WebSocket streams](https://developers.binance.com/docs/binance-spot-api-docs/web-socket-streams)

This is an assessment simulator and does not provide investment advice or execute real trades.

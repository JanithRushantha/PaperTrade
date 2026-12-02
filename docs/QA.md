# Assessment coverage and final QA

[Back to README](../README.md)

## Requirement traceability

| Assessment requirement | Implementation | Verification |
| --- | --- | --- |
| Load historical BTC/USD market data | `MarketRepository.loadCandles`, `BinanceMarketParser.candles` | Parser and MockWebServer tests; first online launch. |
| Display a K-line/candlestick chart | `CandleSeries`, `ChartGeometry`, `CandlestickChart` | Geometry/merge tests; inspect chart and OHLC values. |
| Stream live market prices | Trade WebSocket, `MarketViewModel`, `MarketFreshness` | Freshness, parser and mock handshake tests; live device test. |
| Initial $10,000 USD and 0 BTC | `WalletEntity`, `WalletRepository` | Wallet tests; fresh install. |
| Execute local buys and sells at captured live price | `MarketViewModel.submitOrder`, `TradingEngine`, `TradingRepository.execute` | Financial invariant, local execution, concurrent order and order-sheet tests. |
| Persist both balances and trade ledger | Room transaction, wallet and trade DAOs | Reopen, rollback, and migration instrumentation tests. |
| Calculate and preserve portfolio valuation | `Wallet.portfolioValue`, `PortfolioMetrics`, `MarketPriceRepository` | Valuation tests and offline restart. |
| Handle production edge cases | Freshness, watchdogs, server cooldowns, independent history retries, input validation and UI states | Unit tests, instrumentation tests and manual regression. |
| Source, README, and installable APK | Repository, README, `scripts/build-apk.sh` | Verify build from source and install generated `dist/PaperTrade.apk`. |

## Automated tests

From the project root:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:lintDebug
```

The second command requires an Android device or emulator. Review Gradle's test reports for the actual pass/fail results (normally under `app/build/reports/tests/` and `app/build/reports/androidTests/`). Do not infer an instrumentation pass from a successful debug build.

| Suite | Test methods | Coverage |
| --- | ---: | --- |
| Binance parser | 12 | Exact decimal parsing, timestamps, symbol/interval validation and malformed prices. |
| Retry policy | 6 | Shared cooldown, jitter, cancellation and independent retry. |
| Mock market repository | 5 | Localhost REST/WebSocket transport and rate-limit behavior. |
| Trading engine | 9 | Buy/sell, balance limits, malformed input, tiny quantities and financial precision. |
| Trading hardening | 5 | Maximum quantities, locale input, price jumps and 5,000-order conservation stress. |
| Wallet model | 5 | Value calculation and nonnegative wallet invariant. |
| Candle series | 9 | Rollover, merging, gaps, stale updates and bounded history. |
| Market freshness | 5 | Exchange age, ordering and monotonic time. |
| Market UI state | 7 | Executable vs cached prices, stale and disconnected states. |
| Chart geometry | 5 | Scaling, gaps and selection. |
| Portfolio/presentation | 8 | Allocation, gain/loss, filtering and formatting. |
| Template JVM smoke test | 1 | Basic test runner sanity. |
| Wallet database | 2 | Initialization and persistence. |
| Trading database | 5 | Atomicity, rollback, concurrent orders and persistence. |
| Market price database | 2 | Quote ordering and migration from v1. |
| Compose navigation | 10 | Tabs, filters, two-step order review, blocked confirmations, in-flight locking, feedback and OHLC expansion. |
| Template Android smoke test | 1 | Application package. |
| **Total** | **97** | 77 JVM and 20 Android test methods, including template smoke tests. |

## Manual acceptance checklist

Use a fresh emulator for the clean-install case. Do not clear the data of an existing installation that you intend to preserve.

- [ ] Fresh install opens without an account; wallet starts at $10,000 USD and 0 BTC.
- [ ] Historical candles load; live trade price updates and active candle changes.
- [ ] A new candle appears at a minute boundary; 30m/60m/100m windows and candle inspection work.
- [ ] Open Buy/Sell sheets and dismiss without confirmation: no order or balance change.
- [ ] Confirm a buy of 0.01 BTC and a sell of 0.005 BTC when affordable. Verify execution quote, ledger ID, notional and both balances.
- [ ] Try Max buy and Max sell. Check the quantity and affordability feedback as the quote changes; confirm only if valid.
- [ ] Oversized buy and sell orders are rejected without changing wallet or ledger.
- [ ] Zero, negative, nonnumeric and over-eight-decimal quantities cannot be submitted.
- [ ] Rapidly tap the confirmation button. No unintended overlapping fill is created.
- [ ] Portfolio totals, allocation and change reflect the current price and holdings; history filters preserve newest-first order.
- [ ] Open an order sheet, enable airplane mode and wait for freshness to expire. Orders are blocked, and any available valuation is marked as not live.
- [ ] With BTC held and a quote cached, force-stop and reopen offline. Wallet, ledger and estimated valuation survive; trading stays disabled.
- [ ] Disable airplane mode. Prices recover and the chart backfills; orders become available only after a fresh trade quote.
- [ ] Tap reconnect repeatedly; check manual cooldown. Switch Wi-Fi/mobile data and test first launch offline.
- [ ] Confirm locale decimal input and restore automatic device date/time after testing wrong-clock behavior.
- [ ] Rotate the screen and background/resume the Activity; check for crashes and unexpected duplicate orders or connections.
- [ ] If upgrading an existing v1 installation, install without clearing data and verify wallet/history preservation.
- [ ] Check navigation, chart controls, order sheet, keyboard, system Back, large fonts, landscape and TalkBack.
- [ ] Review last order reference after force-stop and reopen; verify it matches Activity.
- [ ] Run the full Gradle unit and connected instrumentation suites and lint; inspect reports and resolve blocking failures.
- [ ] Generate the final APK, install it on a clean device/emulator and repeat the primary happy path.

## Release checklist

1. Complete the tests above on the final source revision.
2. Run `bash scripts/build-apk.sh` to generate `dist/PaperTrade.apk` after unit tests and build succeed.
3. Confirm the APK is installable, and commit it alongside the documentation and source.
4. Ensure the repository includes the Gradle wrapper, pinned dependency catalog, both Room schemas and all source/test files. Exclude local SDK settings, caches and private credentials.
5. Optionally add current device screenshots of Trade, Portfolio, Activity and the order sheet (do not use earlier layouts).
6. Confirm the reviewer can access the repository before sending the link.

This checklist is intentionally not pre-marked as passed. It records the expected final verification procedure rather than fabricated test evidence.

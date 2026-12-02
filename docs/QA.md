# Testing notes

[Back to README](../README.md)

## Automated checks

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:lintDebug
```

The unit tests cover decimal calculations, insufficient balances, volatile prices (including a 5,000-order stress test), market-data parsing, freshness, candle merging and mock HTTP/WebSocket failures. The Android tests cover Room persistence, migration, rollback, concurrent orders and Compose interactions. Run the connected tests with a device or emulator attached.

## Manual checks

- Fresh install: the wallet starts at $10,000 and 0 BTC. Historical candles and live prices load when connected.
- Buy and sell a small BTC quantity. Check the execution price, order reference, wallet balances and history. Opening or dismissing the order sheet should not create an order.
- Try Max buy/sell, invalid quantities and amounts above the available balance. Tap confirm repeatedly and check for duplicate fills.
- Enable airplane mode with an order sheet open. After the quote expires, confirmation should be disabled. Restart offline and check that holdings, history and the estimated portfolio value remain available if a quote was cached.
- Reconnect, switch networks, rotate the screen and background the app. Check that the price and chart recover without losing wallet data.
- Check candle inspection, history filters, decimal-comma input, large font sizes and system Back navigation.
- Install the submitted `dist/PaperTrade.apk` on a fresh device or emulator and repeat the main trading flow.

Test results can be found in the Gradle reports under `app/build/reports/` after the respective tasks complete.

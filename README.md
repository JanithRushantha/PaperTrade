# PaperTrade

An Android app for practising Bitcoin trading with simulated money. Built in Kotlin and Jetpack Compose for the NEXT Ventures mobile developer assessment.

## Run the app

Download [PaperTrade.apk](dist/PaperTrade.apk) and install it on a device running Android 8.0 or later. Internet access is needed for live market prices. No account or API key is required.

## Screenshots

<p>
  <img src="docs/screenshots/trade.jpg" width="220" alt="Trade dashboard" />
  <img src="docs/screenshots/buy_sell_sheet.jpg" width="220" alt="Order sheet" />
  <img src="docs/screenshots/portfolio.jpg" width="220" alt="Portfolio" />
  <img src="docs/screenshots/transaction_history.jpg" width="220" alt="Trade history" />
</p>


## Build from source

1. Clone this repository and open it in Android Studio.
2. Install Android SDK 37 and use a version of Android Studio that supports the project's Android Gradle Plugin. The Gradle daemon uses JDK 25 (configured in `gradle/gradle-daemon-jvm.properties`).
3. Sync the project, select an Android device or emulator, and run the `app` configuration.

Alternatively, from the project root on macOS or Linux:

```bash
./gradlew :app:assembleDebug
```

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. Use `gradlew.bat` instead of `./gradlew` on Windows.

To run the unit tests and copy a fresh debug APK to `dist/PaperTrade.apk`:

```bash
bash scripts/build-apk.sh
```

On Windows, run `gradlew.bat :app:testDebugUnitTest :app:assembleDebug` and copy the APK to `dist/PaperTrade.apk` after the build succeeds. The included APK is debug-signed for this assessment.

## Using PaperTrade

The wallet starts with $10,000 and 0 BTC. The Trade tab shows a live Bitcoin price and a one-minute candlestick chart. Choose Buy or Sell, enter a BTC quantity and confirm the order. Portfolio shows your balances and their current value; Activity shows past trades.

Market data comes from Binance's public BTCUSDT endpoints and is displayed in USD as requested. Orders are simulated locally using the live price when you confirm. There are no actual exchange orders, fees or slippage.

Balances and trade history are stored on the device. When the connection drops, you can still view your holdings and an estimated portfolio value using the last saved quote. New orders require a fresh live price.

## Implementation

- Compose and Material 3 for the UI, with a custom Canvas candlestick chart.
- ViewModel and StateFlow for screen state; OkHttp for REST and WebSockets.
- Room for the wallet, trade history and last market quote.
- A pure Kotlin trading engine using `BigDecimal` so order amounts are not rounded during calculations.

The wallet update and trade record are saved in a single database transaction. This keeps balances and history consistent even if a write fails. There are also checks for stale prices, insufficient funds, invalid quantities and repeated submissions.

See [Architecture](docs/ARCHITECTURE.md) for the data flow and [Edge cases](docs/EDGE_CASES.md) for connection recovery and order handling.

## Dependencies

| Library | Version | Usage |
|---|---|---|
| Kotlin | 2.2.10 | Application development |
| Compose BOM | 2026.02.01 | UI and Material 3 |
| OkHttp | 4.12.0 | REST and WebSocket connections |
| Room | 2.8.5 | Local database |
| Coroutines | 1.10.2 | Asynchronous operations |
| Kotlinx Serialization | 1.9.0 | JSON parsing |
| KSP | 2.3.6 | Room code generation |
| JUnit | 4.13.2 | Unit testing |
| MockWebServer | 4.12.0 | Network testing |

Dependency versions are managed in `gradle/libs.versions.toml`.

## Testing

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:lintDebug
```

The connected tests need a device or emulator. Tests cover order calculations, market-data parsing, connection failures, database transactions and UI behavior. See [QA notes](docs/QA.md) for a short manual test checklist.

## Limitations

The app stores the last quote, not historical candles; chart history is fetched again on restart. Portfolio change is measured against the starting balance, not realized profit. Market streaming runs only while the app is visible. Trading depends on Binance being reachable and the device clock being reasonably accurate.

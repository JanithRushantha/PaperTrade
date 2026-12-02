# Architecture

[Back to README](../README.md)

The app uses a single Android module. The code is split into three main packages:

- `ui`: Compose screens, chart rendering and `MarketViewModel`.
- `domain`: market and wallet models, price freshness, candle merging and the trading engine.
- `data`: Binance API access, repositories and the Room database.

`AppContainer` creates and shares the repositories and database, without a dependency injection library.

```mermaid
flowchart TD
    UI[Compose screens] <-->|State and actions| VM[MarketViewModel]
    VM --> MR[MarketRepository]
    MR <--> API[Binance REST and WebSockets]
    VM --> WR[Wallet and price repositories]
    VM --> TR[TradingRepository]
    TR --> TE[TradingEngine]
    WR <--> DB[(Room)]
    TR <--> DB
```

## Market data

On startup, `MarketRepository` loads 100 one-minute candles from Binance's public REST API. Separate WebSocket streams provide live trades and candle updates. The chart keeps up to 100 candles in memory, merging REST history with live updates without inventing missing candles.

The ViewModel exposes market data, wallet and order state through `StateFlow`. Market sessions start and stop with Activity visibility, while local wallet and history observation do not depend on the network. Reconnecting also reloads chart history.

## How an order is executed

1. Opening an order sheet only shows the estimate; it does not place an order.
2. On confirmation, `MarketViewModel` checks freshness and captures the current WebSocket trade price and quantity.
3. `TradingRepository` reads the latest wallet inside a Room transaction. `TradingEngine` validates the order and calculates the new balances using that captured price.
4. If valid, the updated wallet, trade record and execution quote (if newer) are committed together. A failed write rolls back the transaction.

All financial calculations use `BigDecimal`. For a quantity `q` and price `p`, a buy subtracts `q * p` from USD and adds `q` to BTC; a sell does the opposite. Amounts are stored as decimal strings and rounded only for display.

Keeping the trading engine independent of Android and networking makes it possible to test price changes and balance calculations without a device or live exchange.

## Local storage and valuation

Room stores three tables: `wallet`, `trades` and `market_price`. The wallet is initialized only if missing. The migration from version 1 to version 2 adds the market-price table without resetting existing data. Both schema versions are in `app/schemas/`.

Portfolio value is calculated as `USD balance + BTC balance * market price`. Instead of saving a second total that could become inconsistent, the app stores the inputs and recalculates the value as the price changes. A saved quote can be used for an estimated value offline, but never for an order.

History is ordered newest first. Wallet and history flows may notify the UI separately, although the database writes are atomic.

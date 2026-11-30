package com.next.papertrade

import android.app.Application
import com.next.papertrade.di.AppContainer

class PaperTradeApplication : Application() {
    internal val container by lazy { AppContainer(this) }
}

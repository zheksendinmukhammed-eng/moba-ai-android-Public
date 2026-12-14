package eng.zheksendin.casino

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient

class BankActivity : Activity() {

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webViewClient = WebViewClient()
        web.addJavascriptInterface(Bridge(), "CasinoBridge")
        setContentView(web)
        web.loadUrl("file:///android_asset/casino-bank/index.html")
    }

    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    private inner class Bridge {
        @JavascriptInterface
        fun getCasinoBalance(): Long = Bank.balance(this@BankActivity)

        @JavascriptInterface
        fun casinoToBank(amount: Long): Boolean {
            if (amount <= 0 || Bank.balance(this@BankActivity) < amount) return false
            Bank.add(this@BankActivity, -amount)
            return true
        }

        @JavascriptInterface
        fun bankToCasino(amount: Long) {
            if (amount > 0) Bank.add(this@BankActivity, amount)
        }

        @JavascriptInterface
        fun openCasino() {
            runOnUiThread { finish() }
        }
    }
}

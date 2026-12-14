package eng.zheksendin.chessbot

import android.content.Intent

object CaptureResultHolder {
    var resultCode: Int = Int.MIN_VALUE
        private set
    var data: Intent? = null
        private set

    fun save(code: Int, intent: Intent) {
        resultCode = code
        data = intent
    }

    val isReady: Boolean get() = data != null
}

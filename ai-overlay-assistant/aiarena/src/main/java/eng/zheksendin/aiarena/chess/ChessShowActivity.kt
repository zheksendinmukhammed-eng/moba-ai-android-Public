package eng.zheksendin.aiarena.chess

import android.app.Activity
import android.os.Bundle

class ChessShowActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ChessShowView(this))
    }
}

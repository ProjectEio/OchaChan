package dev.ocha

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Color
import dev.ocha.core.OchaStore
import dev.ocha.ui.OchaApp
import dev.ocha.ui.OchaPickers

class MainActivity : ComponentActivity() {
    companion object {
        init {
            System.loadLibrary("ocha")
            System.loadLibrary("ocha_import")
            System.loadLibrary("ocha_jni")
        }

        /** Bound directly to Java_dev_ocha_MainActivity_nativeSetSurface inside libocha.so. */
        @JvmStatic
        external fun nativeSetSurface(sessionId: Long, surface: Surface?, width: Int, height: Int)
    }

    private var pendingCallback: ((Uri) -> Unit)? = null
    private var pendingPlayerCallback: ((Result<Unit>) -> Unit)? = null
    private val players = PlayerRegistry()

    private val openDocLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val cb = pendingCallback
        pendingCallback = null
        if (uri != null && cb != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            cb(uri)
        }
    }

    private val playerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val cb = pendingPlayerCallback
        pendingPlayerCallback = null
        if (cb == null) return@registerForActivityResult
        if (result.resultCode == RESULT_OK) {
            cb(Result.success(Unit))
        } else {
            val detail = result.data?.getStringExtra("error") ?: "游戏中断，请检查资源和容器日志"
            cb(Result.failure(IllegalStateException(detail)))
        }
    }

    fun launchPlayer(game: String, engine: String, entry: String, onFinished: (Result<Unit>) -> Unit) {
        if (pendingPlayerCallback != null) {
            onFinished(Result.failure(IllegalStateException("已有游戏在运行")))
            return
        }
        try {
            val receiver = android.os.ResultReceiver(android.os.Handler(mainLooper))
            val intent = players.launch(this, game, engine, entry, receiver)
            pendingPlayerCallback = onFinished
            playerLauncher.launch(intent)
        } catch (e: Exception) {
            pendingPlayerCallback = null
            onFinished(Result.failure(e))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val store = OchaStore(applicationContext)
        val pickers = OchaPickers(
            pickGame = { cb ->
                pendingCallback = cb
                openDocLauncher.launch(arrayOf("*/*"))
            },
            pickPlugin = { cb ->
                pendingCallback = cb
                openDocLauncher.launch(arrayOf("*/*"))
            },
            pickCover = { cb ->
                pendingCallback = cb
                openDocLauncher.launch(arrayOf("image/png", "image/jpeg", "image/webp"))
            },
            pickBackground = { cb ->
                pendingCallback = cb
                openDocLauncher.launch(arrayOf("image/*", "video/mp4", "video/quicktime", "video/webm"))
            },
        )

        setContent {
            OchaApp(store = store, pickers = pickers)
        }
    }
}

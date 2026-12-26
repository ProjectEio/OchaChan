package dev.ocha

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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
    private var pendingPlayerCallback: ((Result<Unit>, String?) -> Unit)? = null
    private var pendingPlayerGameId: String? = null
    private val players = PlayerRegistry()
    var inRuntimeOrientation: Boolean = false

    fun restoreLauncherOrientation() {
        val isPhone = resources.configuration.smallestScreenWidthDp < 600
        requestedOrientation = if (isPhone) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        window.attributes = window.attributes.apply {
            rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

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
        inRuntimeOrientation = false
        restoreLauncherOrientation()
        val cb = pendingPlayerCallback
        val gameId = pendingPlayerGameId
        pendingPlayerCallback = null
        pendingPlayerGameId = null
        if (cb == null) return@registerForActivityResult
        var profileJson = result.data?.getStringExtra("profile_json")
        if (gameId != null) {
            val backup = java.io.File(filesDir, "player-profile-$gameId.json")
            if (backup.isFile) {
                if (profileJson.isNullOrEmpty()) {
                    profileJson = runCatching { backup.readText(Charsets.UTF_8) }.getOrNull()
                }
                runCatching { backup.delete() }
            }
        }
        if (result.resultCode == RESULT_OK) {
            cb(Result.success(Unit), profileJson)
        } else {
            val detail = result.data?.getStringExtra("error") ?: "游戏中断，请检查资源和容器日志"
            cb(Result.failure(IllegalStateException(detail)), profileJson)
        }
    }

    fun hasPlayerDelegate(engine: String): Boolean = players.hasDelegate(this, engine)

    fun launchPlayer(
        game: String,
        engine: String,
        entry: String,
        profileJson: String? = null,
        accentId: String? = null,
        glassEnabled: Boolean = true,
        onFinished: (Result<Unit>, String?) -> Unit,
    ) {
        if (pendingPlayerCallback != null) {
            onFinished(Result.failure(IllegalStateException("已有游戏在运行")), null)
            return
        }
        try {
            val receiver = android.os.ResultReceiver(android.os.Handler(mainLooper))
            val intent = players.launch(this, game, engine, entry, receiver).apply {
                if (profileJson != null) putExtra("profile_json", profileJson)
                if (accentId != null) putExtra("accent_id", accentId)
                putExtra("glass_enabled", glassEnabled)
            }
            pendingPlayerCallback = onFinished
            pendingPlayerGameId = game
            playerLauncher.launch(intent)
        } catch (e: Exception) {
            pendingPlayerCallback = null
            pendingPlayerGameId = null
            onFinished(Result.failure(e), null)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!inRuntimeOrientation) {
            restoreLauncherOrientation()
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
            rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
        }
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        restoreLauncherOrientation()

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

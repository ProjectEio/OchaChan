package dev.ocha;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.view.Surface;
import android.view.WindowManager;
import io.flutter.embedding.android.FlutterActivity;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;
import io.flutter.view.TextureRegistry;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Hosts the external texture and the optional offline document surface. */
public final class MainActivity extends FlutterActivity {
    static { System.loadLibrary("ocha"); }

    private static native void nativeSetSurface(long sessionId, Surface surface, int width, int height);

    private TextureRegistry textures;
    private static final int PLAYER_REQUEST = 0x5344;
    private MethodChannel player;
    private final PlayerRegistry players = new PlayerRegistry();
    private MethodChannel.Result running;
    private final Map<Long, TextureRegistry.SurfaceProducer> producers = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(lp);
    }

    @Override
    public void configureFlutterEngine(FlutterEngine engine) {
        super.configureFlutterEngine(engine);
        engine.getPlatformViewsController().getRegistry().registerViewFactory(
            "dev.ocha/local-web", new LocalGameView.Factory(engine.getDartExecutor().getBinaryMessenger()));
        textures = engine.getRenderer();
        player = new MethodChannel(engine.getDartExecutor().getBinaryMessenger(), "dev.ocha/player");
        player.setMethodCallHandler(this::startPlayer);
        new MethodChannel(engine.getDartExecutor().getBinaryMessenger(), "dev.ocha/update")
            .setMethodCallHandler(new AppUpdate(this));
        new MethodChannel(engine.getDartExecutor().getBinaryMessenger(), "dev.ocha/surface")
            .setMethodCallHandler(this::handleSurface);
    }

    private void startPlayer(MethodCall call, MethodChannel.Result result) {
        if (!"run".equals(call.method)) {
            result.notImplemented();
            return;
        }
        if (running != null) {
            result.error("busy", "已有游戏在运行", null);
            return;
        }
        try {
            ResultReceiver receiver = new ResultReceiver(new Handler(Looper.getMainLooper())) {
                @Override protected void onReceiveResult(int code, Bundle data) {
                    if (running == result) player.invokeMethod("firstFrame", null);
                }
            };
            String engineId = call.argument("engine");
            String game = call.argument("game");
            String entry = call.argument("entry");
            Intent intent = players.launch(this, game, engineId, entry, receiver);
            running = result;
            startActivityForResult(intent, PLAYER_REQUEST);
        } catch (IOException | RuntimeException e) {
            running = null;
            result.error("player", e.getMessage(), null);
        }
    }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        if (request != PLAYER_REQUEST) {
            super.onActivityResult(request, code, data);
            return;
        }
        MethodChannel.Result callback = running;
        running = null;
        if (callback == null) return;
        if (code == RESULT_OK) callback.success(null);
        else {
            String detail = data == null ? null : data.getStringExtra("error");
            callback.error("player", detail == null ? "运行中断，请检查游戏资源和容器中的日志" : detail, null);
        }
    }

    private void handleSurface(MethodCall call, MethodChannel.Result result) {
        Number rawId = call.argument("session");
        if (rawId == null || rawId.longValue() <= 0) {
            result.error("args", "invalid session", null);
            return;
        }
        long sessionId = rawId.longValue();
        switch (call.method) {
        case "attach" -> {
            Number wArg = call.argument("width");
            Number hArg = call.argument("height");
            if (wArg == null || hArg == null || wArg.intValue() <= 0 || hArg.intValue() <= 0) {
                result.error("args", "invalid surface size", null);
                return;
            }
            int width = wArg.intValue(), height = hArg.intValue();
            detach(sessionId);
            TextureRegistry.SurfaceProducer producer = textures.createSurfaceProducer();
            producer.setSize(width, height);
            producer.setCallback(new TextureRegistry.SurfaceProducer.Callback() {
                @Override
                public void onSurfaceAvailable() {
                    Surface s = producer.getSurface();
                    if (s != null && s.isValid())
                        nativeSetSurface(sessionId, s, producer.getWidth(), producer.getHeight());
                }
                @Override
                public void onSurfaceCleanup() {
                    nativeSetSurface(sessionId, null, 0, 0);
                }
            });
            producers.put(sessionId, producer);
            Surface surface = producer.getSurface();
            if (surface != null && surface.isValid())
                nativeSetSurface(sessionId, surface, width, height);
            result.success(producer.id());
        }
        case "detach" -> {
            detach(sessionId);
            result.success(null);
        }
        default -> result.notImplemented();
        }
    }

    private void detach(long sessionId) {
        TextureRegistry.SurfaceProducer producer = producers.remove(sessionId);
        if (producer != null) {
            nativeSetSurface(sessionId, null, 0, 0);
            producer.release();
        }
    }

    @Override
    protected void onDestroy() {
        for (Long id : producers.keySet().toArray(new Long[0]))
            detach(id);
        super.onDestroy();
    }
}

package dev.ocha;

import android.content.Context;
import android.content.Intent;
import android.os.ResultReceiver;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Routes player launches to built-in adapters or a plugin's Android delegate. */
final class PlayerRegistry {
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]{0,59}");

    interface Launcher {
        Intent launch(Context context, String game, String engine, String entry,
                      ResultReceiver frame) throws IOException;
    }

    private final Map<String, Launcher> launchers = new HashMap<>();

    PlayerRegistry() {
    }

    void register(String engine, Launcher launcher) {
        if (launchers.putIfAbsent(engine, launcher) != null)
            throw new IllegalArgumentException("重复注册播放器 " + engine);
    }

    Intent launch(Context context, String game, String engine, String entry,
                  ResultReceiver frame) throws IOException {
        Launcher launcher = launchers.get(engine);
        if (launcher != null) return launcher.launch(context, game, engine, entry, frame);
        if (context != null && engine != null && ID.matcher(engine).matches()) {
            File home = context.getFilesDir().getCanonicalFile();
            File descriptor = new File(home, "code/plugins/" + engine + "/android/player.properties");
            if (descriptor.isFile() && descriptor.equals(descriptor.getCanonicalFile())) {
                return new Intent().setClassName(context, "dev.ocha.PluginHostActivity")
                        .putExtra("game", game)
                        .putExtra("engine", engine)
                        .putExtra("entry", entry)
                        .putExtra("frame", frame);
            }
        }
        throw new IOException("当前应用没有对应的播放器");
    }
}

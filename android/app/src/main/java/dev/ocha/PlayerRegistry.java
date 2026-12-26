package dev.ocha;

import android.content.Context;
import android.content.Intent;
import android.os.ResultReceiver;
import java.io.File;
import java.io.IOException;
import java.util.regex.Pattern;

/** Routes player launches to a plugin's isolated Android delegate. */
final class PlayerRegistry {
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]{0,59}");

    boolean hasDelegate(Context context, String engine) {
        if (context == null || engine == null || !ID.matcher(engine).matches()) return false;
        try {
            File home = context.getFilesDir().getCanonicalFile();
            File descriptor = new File(home, "code/plugins/" + engine + "/android/player.properties");
            return descriptor.isFile() && descriptor.equals(descriptor.getCanonicalFile());
        } catch (IOException ignored) {
            return false;
        }
    }

    Intent launch(Context context, String game, String engine, String entry,
                  ResultReceiver frame) throws IOException {
        if (hasDelegate(context, engine)) {
            return new Intent().setClassName(context, "dev.ocha.PluginHostActivity")
                    .putExtra("game", game)
                    .putExtra("engine", engine)
                    .putExtra("entry", entry)
                    .putExtra("frame", frame);
        }
        throw new IOException("当前应用没有对应的播放器");
    }
}

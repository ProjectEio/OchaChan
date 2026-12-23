package dev.ocha;
import java.io.File;

/** Debug-only target using files staged in the disposable Ocha installation. */
public final class FusionSceneTest extends FusionActivity {
    @Override protected File playerRoot() {
        return new File(getFilesDir(), "fusion-dev");
    }
}

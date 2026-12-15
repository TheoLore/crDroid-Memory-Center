package android.os;

/**
 * Compile-only stub for AOSP hidden {@code android.os.SystemProperties}.
 * In crDroid Soong builds ({@code platform_apis: true}), the real framework implementation is linked.
 */
public final class SystemProperties {
    private SystemProperties() {}

    public static String get(String key) {
        throw new RuntimeException("Stub!");
    }

    public static String get(String key, String def) {
        throw new RuntimeException("Stub!");
    }

    public static int getInt(String key, int def) {
        throw new RuntimeException("Stub!");
    }

    public static boolean getBoolean(String key, boolean def) {
        throw new RuntimeException("Stub!");
    }
}

package android.provider;

/**
 * Compile-only stub for AOSP {@code android.provider.DeviceConfig} hidden APIs.
 * In crDroid Soong builds ({@code platform_apis: true}), the real framework implementation is linked.
 */
public final class DeviceConfig {
    public static final String NAMESPACE_ACTIVITY_MANAGER = "activity_manager";
    public static final String NAMESPACE_ACTIVITY_MANAGER_NATIVE_BOOT = "activity_manager_native_boot";

    private DeviceConfig() {}

    public static String getProperty(String namespace, String name) {
        throw new RuntimeException("Stub!");
    }

    public static boolean getBoolean(String namespace, String name, boolean defaultValue) {
        throw new RuntimeException("Stub!");
    }

    public static int getInt(String namespace, String name, int defaultValue) {
        throw new RuntimeException("Stub!");
    }

    public static long getLong(String namespace, String name, long defaultValue) {
        throw new RuntimeException("Stub!");
    }

    public static boolean setProperty(
            String namespace,
            String name,
            String value,
            boolean makeDefault
    ) {
        throw new RuntimeException("Stub!");
    }
}

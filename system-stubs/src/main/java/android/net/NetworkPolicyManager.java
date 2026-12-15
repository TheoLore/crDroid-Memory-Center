package android.net;

import android.content.Context;

/**
 * Compile-only stub for AOSP {@code android.net.NetworkPolicyManager} system APIs.
 * In crDroid Soong builds ({@code platform_apis: true}), the real framework implementation is linked.
 */
public class NetworkPolicyManager {
    public static final int POLICY_NONE = 0x0;
    public static final int POLICY_REJECT_METERED_BACKGROUND = 0x1;

    public static NetworkPolicyManager from(Context context) {
        throw new RuntimeException("Stub!");
    }

    public int getUidPolicy(int uid) {
        throw new RuntimeException("Stub!");
    }

    public void setUidPolicy(int uid, int policy) {
        throw new RuntimeException("Stub!");
    }
}

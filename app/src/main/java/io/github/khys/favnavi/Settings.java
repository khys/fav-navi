package io.github.khys.favnavi;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Phone-side switches for the real-car verification build: which geo:
 * URI shape the car-side tap hands to the navigation app, and how the
 * update-probe screen changes its list. Kept in the same preferences
 * file as the places so export/import can carry them along.
 */
public final class Settings {
    private static final String PREFS = "favnavi";
    private static final String KEY_HANDOFF = "car_handoff_method_v2";
    private static final String KEY_PROBE_MODE = "probe_mode";

    /** Yahoo!カーナビ URL scheme direct (default since v0.15). */
    public static final String HANDOFF_Y = "Y";
    /** geo:lat,lng?q=lat,lng(name) — official handoff, Google Maps took it. */
    public static final String HANDOFF_A = "A";
    /** geo:lat,lng — coordinates only. */
    public static final String HANDOFF_B = "B";
    /** geo:0,0?q=lat,lng(name) — query carries the destination. */
    public static final String HANDOFF_C = "C";
    /** geo:0,0?q=name — name search only. */
    public static final String HANDOFF_D = "D";
    public static final String[] HANDOFF_METHODS = {
            HANDOFF_Y, HANDOFF_A, HANDOFF_B, HANDOFF_C, HANDOFF_D};

    /** Probe: only the distance text changes each tick. */
    public static final String PROBE_DISTANCE = "distance";
    /** Probe: the head row drops off and the rest roll up each tick. */
    public static final String PROBE_ROLLUP = "rollup";

    private Settings() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isHandoffMethod(String method) {
        for (String m : HANDOFF_METHODS) {
            if (m.equals(method)) {
                return true;
            }
        }
        return false;
    }

    public static String handoffLabel(String method) {
        switch (method == null ? "" : method) {
            case HANDOFF_B:
                return "B 座標のみ geo:lat,lng";
            case HANDOFF_C:
                return "C クエリ座標 geo:0,0?q=lat,lng(名前)";
            case HANDOFF_D:
                return "D 名前検索 geo:0,0?q=名前";
            case HANDOFF_A:
                return "A 公式連携 geo:lat,lng?q=lat,lng(名前)";
            case HANDOFF_Y:
            default:
                return "Y Yahoo!カーナビ直接起動（既定）";
        }
    }

    public static String handoffMethod(Context context) {
        String method = prefs(context).getString(KEY_HANDOFF, HANDOFF_Y);
        return isHandoffMethod(method) ? method : HANDOFF_Y;
    }

    public static void setHandoffMethod(Context context, String method) {
        if (isHandoffMethod(method)) {
            prefs(context).edit().putString(KEY_HANDOFF, method).apply();
        }
    }

    public static boolean isProbeMode(String mode) {
        return PROBE_DISTANCE.equals(mode) || PROBE_ROLLUP.equals(mode);
    }

    public static String probeModeLabel(String mode) {
        return PROBE_ROLLUP.equals(mode)
                ? "行の繰り上げ（先頭が消えて次が上がる）"
                : "距離表示だけ変化";
    }

    public static String probeMode(Context context) {
        String mode = prefs(context).getString(KEY_PROBE_MODE, PROBE_DISTANCE);
        return isProbeMode(mode) ? mode : PROBE_DISTANCE;
    }

    public static void setProbeMode(Context context, String mode) {
        if (isProbeMode(mode)) {
            prefs(context).edit().putString(KEY_PROBE_MODE, mode).apply();
        }
    }

    /** One-line summary for the diagnostic log. */
    public static String summary(Context context) {
        return "handoffMethod=" + handoffMethod(context)
                + " probeMode=" + probeMode(context);
    }
}

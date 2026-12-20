package io.github.khys.favnavi;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.car.app.CarContext;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Hands a destination to a navigation app.
 *
 * Phone taps use Yahoo!カーナビ's official URL scheme
 * (yjcarnavi://navi/select?lat=..&lon=..&name=..), which opens its
 * route-selection screen on the phone.
 *
 * Car-screen taps use the official Android for Cars handoff:
 * CarContext.startCarApp(ACTION_NAVIGATE, geo:lat,lng?q=lat,lng(name)).
 * The receiving app cannot be specified; the host delivers it to the
 * most recently launched navigation app on the car screen. (Firing the
 * URL scheme from the car side was verified not to reach Yahoo!カーナビ
 * while Android Auto is connected.)
 */
public final class NaviLauncher {
    private NaviLauncher() {
    }

    public static String buildUrl(FavPlace place) {
        String name;
        try {
            name = URLEncoder.encode(place.name, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            name = place.name;
        }
        return String.format(Locale.US,
                "yjcarnavi://navi/select?lat=%f&lon=%f&name=%s",
                place.lat, place.lon, name);
    }

    private static String encodeName(FavPlace place) {
        try {
            return URLEncoder.encode(place.name, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return place.name;
        }
    }

    /** geo: URI for the official car-side navigation handoff (method A). */
    public static String buildGeoUri(FavPlace place) {
        return buildGeoUri(place, Settings.HANDOFF_A);
    }

    /**
     * geo: URI shape selected on the phone (Settings.HANDOFF_*), so a
     * failed handoff can be retried in another shape in the same parked
     * session instead of needing another trip to the car.
     */
    public static String buildGeoUri(FavPlace place, String method) {
        String name = encodeName(place);
        switch (method == null ? "" : method) {
            case Settings.HANDOFF_B:
                return String.format(Locale.US, "geo:%f,%f",
                        place.lat, place.lon);
            case Settings.HANDOFF_C:
                return String.format(Locale.US, "geo:0,0?q=%f,%f(%s)",
                        place.lat, place.lon, name);
            case Settings.HANDOFF_D:
                return "geo:0,0?q=" + name;
            case Settings.HANDOFF_A:
            default:
                return String.format(Locale.US, "geo:%f,%f?q=%f,%f(%s)",
                        place.lat, place.lon, place.lat, place.lon, name);
        }
    }

    /**
     * Car-screen tap: official startCarApp(ACTION_NAVIGATE) handoff.
     * Returns null on success, or a short error message.
     */
    public static String launchCar(CarContext context, FavPlace place) {
        String method = Settings.handoffMethod(context);
        String geo = buildGeoUri(place, method);
        Intent intent = new Intent(CarContext.ACTION_NAVIGATE, Uri.parse(geo));
        String time = new SimpleDateFormat("MM/dd HH:mm:ss", Locale.JAPAN)
                .format(new Date());
        DiagLog.log(context, "navi", "launch attempt source=車載"
                + " method=startCarApp/ACTION_NAVIGATE handoff=" + method
                + " name=" + place.name + " geo=" + geo);
        try {
            context.startCarApp(intent);
            DiagLog.log(context, "navi", "launch OK source=車載"
                    + " method=startCarApp/ACTION_NAVIGATE handoff=" + method
                    + " name=" + place.name);
            PlaceStore.recordLaunchLog(context,
                    time + " 車載「" + place.name + "」→ ナビ起動要求OK（公式連携・方式"
                            + method + "）");
            return null;
        } catch (RuntimeException e) {
            DiagLog.log(context, "navi", "launch FAILED source=車載"
                    + " method=startCarApp/ACTION_NAVIGATE handoff=" + method
                    + " name=" + place.name
                    + " exception=" + e.getClass().getName()
                    + " message=" + e.getMessage());
            PlaceStore.recordLaunchLog(context,
                    time + " 車載「" + place.name + "」→ 失敗: "
                            + e.getClass().getSimpleName());
            return "ナビの起動に失敗しました（" + e.getClass().getSimpleName() + "）";
        }
    }

    /**
     * Phone tap: fires the Yahoo!カーナビ URL scheme.
     * Returns null on success, or a short error
     * message. Every attempt is logged so the phone screen can show what
     * happened on the last car-side tap.
     */
    public static String launch(Context context, FavPlace place, String source) {
        String url = buildUrl(place);
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        String time = new SimpleDateFormat("MM/dd HH:mm:ss", Locale.JAPAN)
                .format(new Date());
        DiagLog.log(context, "navi", "launch attempt source=" + source
                + " method=yjcarnavi-url-scheme name=" + place.name);
        try {
            context.startActivity(intent);
            DiagLog.log(context, "navi", "launch OK source=" + source
                    + " method=yjcarnavi-url-scheme name=" + place.name);
            PlaceStore.recordLaunchLog(context,
                    time + " " + source + "「" + place.name + "」→ 起動要求OK");
            return null;
        } catch (ActivityNotFoundException e) {
            DiagLog.log(context, "navi", "launch FAILED source=" + source
                    + " method=yjcarnavi-url-scheme name=" + place.name
                    + " exception=ActivityNotFoundException"
                    + " message=" + e.getMessage());
            PlaceStore.recordLaunchLog(context,
                    time + " " + source + "「" + place.name
                            + "」→ Yahoo!カーナビが見つかりません");
            return "Yahoo!カーナビが見つかりません";
        } catch (RuntimeException e) {
            DiagLog.log(context, "navi", "launch FAILED source=" + source
                    + " method=yjcarnavi-url-scheme name=" + place.name
                    + " exception="
                    + e.getClass().getName() + " message=" + e.getMessage());
            PlaceStore.recordLaunchLog(context,
                    time + " " + source + "「" + place.name + "」→ 失敗: "
                            + e.getClass().getSimpleName());
            return "起動に失敗しました（" + e.getClass().getSimpleName() + "）";
        }
    }
}

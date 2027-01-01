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
 * Car-screen taps default (method Y, v0.15) to firing the Yahoo URL
 * scheme directly from the car session. The official handoff
 * (startCarApp ACTION_NAVIGATE geo:) was measured 2026-12-26 to be
 * received by Google Maps, which treats coords+name as a search
 * string, so Yahoo never got the destination. Methods A-D keep the
 * official handoff shapes for comparison; Y falls back to A on error.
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
     * Car-screen tap. Method Y (default): Yahoo URL scheme direct.
     * Methods A-D: official startCarApp(ACTION_NAVIGATE) handoff.
     * Returns null on success, or a short error message.
     */
    public static String launchCar(CarContext context, FavPlace place) {
        String method = Settings.handoffMethod(context);
        if (Settings.HANDOFF_Y.equals(method)) {
            String err = launchYahooFromCar(context, place);
            if (err == null) {
                return null;
            }
            DiagLog.log(context, "navi",
                    "launch fallback source=車載 from=Y to=A name=" + place.name);
        }
        return launchOfficial(context, place,
                Settings.HANDOFF_Y.equals(method) ? Settings.HANDOFF_A : method);
    }

    /**
     * How long the double-tap guard stays on after a successful
     * launch request (v0.22). We no longer finish our car session:
     * on DHU 2026-12-27 the user observed Yahoo come to the front
     * full-screen and then the launcher open over it, i.e. our
     * finishCarApp() (v0.20/v0.21, 1.5s after handoff) was
     * interrupting the host's foreground switch. Before that
     * (v0.19) Yahoo stayed open on the left. So v0.22 only fires
     * the foregrounding requests and stays alive in the
     * background like a normal POI app; the guard just prevents
     * an accidental second tap re-firing the handoff.
     */
    public static final long LAUNCH_GUARD_RELEASE_DELAY_MS = 1000L;

    /**
     * Foregrounding mode since v0.22: pinned + unpinned
     * ACTION_NAVIGATE (coords-only since v0.21, which made the
     * tested places reach Yahoo's route-selection screen) plus
     * the phone-side yjcarnavi:// route, with no
     * finishCarApp() afterwards.
     */
    public static final String FOREGROUND_MODE =
            "navigate-pinned+unpinned-no-finish";

    /** Never close our session after handoff (v0.22). */
    public static boolean shouldCloseAfterLaunch(String launchError) {
        return false;
    }

    /** Route identifiers for method Y, in attempt order. */
    public static final String ROUTE_START_ACTIVITY = "startActivity/yjcarnavi";
    public static final String ROUTE_START_CAR_APP =
            "startCarApp/ACTION_NAVIGATE/geo-q-coords-only/yahoo-pinned";
    public static final String ROUTE_START_CAR_APP_UNPINNED =
            "startCarApp/ACTION_NAVIGATE/geo-q-coords-only/unpinned";

    /**
     * geo: URI for the car-side ACTION_NAVIGATE routes in method Y.
     * Coordinates only, no place name (v0.21): on DHU 2026-12-27 the
     * coords+name search shape (geo:0,0?q=lat,lng(name)) produced a
     * candidate card for one place but nothing for another, as if
     * Yahoo's POI search did not match it. Dropping the name should
     * make Yahoo drop a pin at the coordinates instead. The phone
     * route (yjcarnavi://, name included, proven) is unchanged.
     */
    public static String buildCarNavigateGeoUri(FavPlace place) {
        return String.format(Locale.US, "geo:0,0?q=%f,%f",
                place.lat, place.lon);
    }

    /** Yahoo!カーナビ package, for explicit navigate delivery. */
    public static final String YAHOO_PACKAGE =
            "jp.co.yahoo.android.apps.navi";

    /**
     * Method Y attempt order. Plain startActivity first: it is the
     * route proven on the phone, and if Yahoo foregrounds there its
     * car session can take the car display. The car-session route
     * (startCarApp ACTION_VIEW) was measured 2026-12-26 on DHU to be
     * stopped by a Permission Denial for the car virtual display
     * (launchDisplayId) while returning normally (START result 0), so
     * a normal return from either route does NOT prove Yahoo came to
     * the front. Both routes are therefore always attempted; firing
     * the same yjcarnavi://navi/select destination twice just
     * re-selects the same destination, so there is no double-entry
     * side effect to avoid. Only if both throw does Y fall back to
     * the official handoff (method A).
     */
    public static String[] yahooRouteOrder() {
        return new String[]{ROUTE_START_ACTIVITY, ROUTE_START_CAR_APP,
                ROUTE_START_CAR_APP_UNPINNED};
    }

    private static String launchYahooFromCar(CarContext context, FavPlace place) {
        String url = buildUrl(place);
        String time = new SimpleDateFormat("MM/dd HH:mm:ss", Locale.JAPAN)
                .format(new Date());
        DiagLog.log(context, "navi", "launch attempt source=車載"
                + " method=yjcarnavi-url-scheme handoff=Y name=" + place.name
                + " routes=startActivity,startCarApp-navigate-pinned,unpinned");
        int returned = 0;
        RuntimeException lastError = null;
        for (String route : yahooRouteOrder()) {
            DiagLog.log(context, "navi", "launch route attempt source=車載"
                    + " method=" + route + " handoff=Y name=" + place.name);
            try {
                if (ROUTE_START_ACTIVITY.equals(route)) {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                } else {
                    // Documented foregrounding route: startCarApp
                    // supports ACTION_NAVIGATE. Pinned first so the
                    // destination certainly reaches Yahoo; unpinned
                    // second (v0.20) because the pinned request did
                    // not foreground Yahoo on DHU ("No corresponding
                    // nav client source"), while an unpinned request
                    // asks the host to foreground its chosen nav app.
                    // FavScreen does not finish afterwards (v0.22):
                    // finishing interrupted the foreground switch.
                    String geo = buildCarNavigateGeoUri(place);
                    boolean pinned = ROUTE_START_CAR_APP.equals(route);
                    Intent nav = new Intent(CarContext.ACTION_NAVIGATE,
                            Uri.parse(geo));
                    if (pinned) {
                        nav.setPackage(YAHOO_PACKAGE);
                    }
                    DiagLog.log(context, "navi",
                            "launch foreground attempt source=車載"
                                    + " method=" + route
                                    + " package="
                                    + (pinned ? YAHOO_PACKAGE : "unpinned")
                                    + " geo=" + geo + " geoShape=coords-only"
                                    + " name=" + place.name
                                    + " atMs=" + System.currentTimeMillis());
                    context.startCarApp(nav);
                }
                returned++;
                // Normal return is not proof of foregrounding (see
                // yahooRouteOrder), so log it as unverified and still
                // attempt the next route.
                DiagLog.log(context, "navi", "launch route returned source=車載"
                        + " method=" + route + " handoff=Y name=" + place.name
                        + " foreground=unverified");
            } catch (RuntimeException e) {
                lastError = e;
                DiagLog.log(context, "navi", "launch route FAILED source=車載"
                        + " method=" + route + " handoff=Y name=" + place.name
                        + " exception=" + e.getClass().getName()
                        + " message=" + e.getMessage());
            }
        }
        DiagLog.log(context, "navi", "launch routes done source=車載"
                + " handoff=Y name=" + place.name
                + " returned=" + returned + "/" + yahooRouteOrder().length);
        if (returned > 0) {
            PlaceStore.recordLaunchLog(context, time + " 車載「" + place.name
                    + "」→ Yahoo!カーナビ直接起動要求（方式Y・"
                    + returned + "/" + yahooRouteOrder().length + "経路）");
            return null;
        }
        return "Yahoo!カーナビ直接起動に失敗（"
                + (lastError == null ? "不明"
                        : lastError.getClass().getSimpleName()) + "）";
    }

    private static String launchOfficial(CarContext context, FavPlace place,
            String method) {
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

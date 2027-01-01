import io.github.khys.favnavi.CarPaging;
import io.github.khys.favnavi.CoordParser;
import io.github.khys.favnavi.FavPlace;
import io.github.khys.favnavi.NaviLauncher;
import io.github.khys.favnavi.PlaceJson;
import io.github.khys.favnavi.PlaceSearch;
import io.github.khys.favnavi.ReportSender;
import io.github.khys.favnavi.Settings;
import io.github.khys.favnavi.ShortUrlResolver;

import java.util.Arrays;

/** Plain-main logic tests: bash tests/run-tests.sh */
public final class FavNaviLogicTest {
    private static int failures = 0;

    private static void check(String label, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + label);
        if (!ok) {
            failures++;
        }
    }

    private static boolean close(double[] actual, double lat, double lon) {
        return actual != null
                && Math.abs(actual[0] - lat) < 1e-9
                && Math.abs(actual[1] - lon) < 1e-9;
    }

    public static void main(String[] args) {
        check("maps @lat,lon", close(CoordParser.parse(
                "https://www.google.com/maps/place/X/@35.6815038,139.766874,17z"),
                35.6815038, 139.766874));
        check("maps q=lat,lon", close(CoordParser.parse(
                "https://maps.google.com/?q=34.392789,132.452495"),
                34.392789, 132.452495));
        check("plain pair", close(CoordParser.parse("35.6815, 139.7669"),
                35.6815, 139.7669));
        check("geo uri", close(CoordParser.parse("geo:35.6815,139.7669"),
                35.6815, 139.7669));
        check("short link has no coords", CoordParser.parse(
                "https://maps.app.goo.gl/abc123") == null);
        check("out of range rejected", CoordParser.parse("123.45, 678.90") == null);
        check("null safe", CoordParser.parse(null) == null);
        check("guess name from share", "ヨドバシカメラ マルチメディアAkiba".equals(
                CoordParser.guessName(
                        "ヨドバシカメラ マルチメディアAkiba\nhttps://maps.app.goo.gl/x")));
        check("guess name skips url-only", "".equals(
                CoordParser.guessName("https://maps.app.goo.gl/x")));

        String url = NaviLauncher.buildUrl(
                new FavPlace("東京 駅", "", 35.6815038, 139.766874));
        check("yjcarnavi url: " + url, url.startsWith(
                "yjcarnavi://navi/select?lat=35.681504&lon=139.766874&name=")
                && url.contains("%E6%9D%B1%E4%BA%AC%20%E9%A7%85"));

        String geo = NaviLauncher.buildGeoUri(
                new FavPlace("東京 駅", "", 35.6815038, 139.766874));
        check("geo uri: " + geo, geo.equals(
                "geo:35.681504,139.766874?q=35.681504,139.766874"
                        + "(%E6%9D%B1%E4%BA%AC%20%E9%A7%85)"));
        String geoParen = NaviLauncher.buildGeoUri(
                new FavPlace("店(本店)", "", 35.0, 139.0));
        check("geo uri name parens encoded: " + geoParen,
                geoParen.startsWith("geo:35.000000,139.000000?q=35.000000,139.000000(")
                        && geoParen.endsWith(")")
                        && geoParen.indexOf('(') == geoParen.lastIndexOf('('));

        java.util.Map<String, Integer> cats = io.github.khys.favnavi.PlaceStore.categories(
                java.util.Arrays.asList(
                        new FavPlace("a", "", "", 35.0, 139.0),
                        new FavPlace("b", "", "飲食", 35.0, 139.0),
                        new FavPlace("c", "", "買い物", 35.0, 139.0),
                        new FavPlace("d", "", "飲食", 35.0, 139.0)));
        check("categories order+counts, 未分類 last: " + cats,
                cats.toString().equals("{飲食=2, 買い物=1, 未分類=1}"));
        check("blank category displays 未分類",
                "未分類".equals(new FavPlace("x", "", "  ", 0, 0).displayCategory()));

        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            big.append("line-").append(i).append('\n');
        }
        String trimmed = io.github.khys.favnavi.DiagLog.trimToLimit(big.toString(), 100);
        check("diag log trim keeps tail at line boundary",
                trimmed.length() <= 100 && trimmed.endsWith("line-99\n")
                        && trimmed.startsWith("line-"));
        check("diag log trim no-op when small",
                "a\nb\n".equals(io.github.khys.favnavi.DiagLog.trimToLimit("a\nb\n", 100)));

        // Handoff method variants (car-side geo: shapes A-D).
        FavPlace tokyo = new FavPlace("東京 駅", "", 35.6815038, 139.766874);
        check("geo A explicit", NaviLauncher.buildGeoUri(tokyo, Settings.HANDOFF_A)
                .equals(NaviLauncher.buildGeoUri(tokyo)));
        check("geo B coords only: " + NaviLauncher.buildGeoUri(tokyo, Settings.HANDOFF_B),
                NaviLauncher.buildGeoUri(tokyo, Settings.HANDOFF_B)
                        .equals("geo:35.681504,139.766874"));
        check("geo C query coords: " + NaviLauncher.buildGeoUri(tokyo, Settings.HANDOFF_C),
                NaviLauncher.buildGeoUri(tokyo, Settings.HANDOFF_C).equals(
                        "geo:0,0?q=35.681504,139.766874(%E6%9D%B1%E4%BA%AC%20%E9%A7%85)"));
        check("geo D name only: " + NaviLauncher.buildGeoUri(tokyo, Settings.HANDOFF_D),
                NaviLauncher.buildGeoUri(tokyo, Settings.HANDOFF_D)
                        .equals("geo:0,0?q=%E6%9D%B1%E4%BA%AC%20%E9%A7%85"));
        check("geo unknown method falls back to A",
                NaviLauncher.buildGeoUri(tokyo, "Z")
                        .equals(NaviLauncher.buildGeoUri(tokyo)));
        check("settings validation",
                Settings.isHandoffMethod("C") && !Settings.isHandoffMethod("x")
                        && Settings.isProbeMode(Settings.PROBE_ROLLUP)
                        && !Settings.isProbeMode("x"));

        // Export/import round trip, incl. quotes, newline, long names.
        java.util.List<FavPlace> original = Arrays.asList(
                new FavPlace("店\"本店\"", "住所\n2行目", "飲食", 35.6815038, 139.766874),
                new FavPlace("検証ロングネーム：とても長い店名のサンプル", "", "", -33.86, 151.21));
        String exported = PlaceJson.export(original, "C", Settings.PROBE_ROLLUP);
        PlaceJson.ImportResult roundTrip = PlaceJson.parse(exported);
        check("export/import round trip places",
                roundTrip.places.size() == 2 && roundTrip.skipped == 0
                        && roundTrip.places.get(0).name.equals("店\"本店\"")
                        && roundTrip.places.get(0).address.equals("住所\n2行目")
                        && Math.abs(roundTrip.places.get(0).lat - 35.6815038) < 1e-9
                        && roundTrip.places.get(1).category.isEmpty());
        check("export/import carries settings",
                "C".equals(roundTrip.handoffMethod)
                        && Settings.PROBE_ROLLUP.equals(roundTrip.probeMode));
        PlaceJson.ImportResult bare = PlaceJson.parse(
                "[{\"name\":\"a\",\"lat\":35.0,\"lon\":139.0},"
                        + "{\"name\":\"\",\"lat\":35.0,\"lon\":139.0},"
                        + "{\"name\":\"bad\",\"lat\":999,\"lon\":139.0},"
                        + "\"not an object\"]");
        check("bare array accepted, invalid entries skipped",
                bare.places.size() == 1 && bare.skipped == 3
                        && bare.handoffMethod == null);
        boolean threw = false;
        try {
            PlaceJson.parse("{not json");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check("broken JSON rejected", threw);
        check("empty export parses", PlaceJson.parse(
                PlaceJson.export(Arrays.<FavPlace>asList(), null, null))
                .places.isEmpty());

        // Short-URL resolution helpers (v0.6 registration fixes).
        String canonical = "https://www.google.com/maps/place/"
                + "%E6%9D%B1%E4%BA%AC%E9%A7%85"
                + "/@35.6820000,139.7670000,17z/data=!3m1!4b1!4m6!3m5"
                + "!1s0x0:0x0!8m2!3d35.6815038!4d139.766874";
        double[] placeCoords = CoordParser.parse(canonical);
        check("canonical URL prefers !3d/!4d over viewport",
                placeCoords != null
                        && Math.abs(placeCoords[0] - 35.6815038) < 1e-9
                        && Math.abs(placeCoords[1] - 139.766874) < 1e-9);
        check("place name from canonical URL",
                CoordParser.placeNameFromUrl(canonical).equals("東京駅"));
        check("extract short url from shared text",
                "https://maps.app.goo.gl/abc123".equals(CoordParser.extractUrl(
                        "店名\nhttps://maps.app.goo.gl/abc123")));
        check("short url detection",
                ShortUrlResolver.isShortMapsUrl("https://maps.app.goo.gl/abc123")
                        && !ShortUrlResolver.isShortMapsUrl(canonical)
                        && !ShortUrlResolver.isShortMapsUrl(null));

        // Real resolved short-URL shape (captured 2026-12-24): the
        // redirect target has NO coordinates, only /place/〒postal
        // address name. Registration must split name from address and
        // search by address+name instead of stuffing both into the
        // display name.
        String resolved = "https://www.google.com/maps/place/"
                + "%E3%80%92100-0000+%E6%9D%B1%E4%BA%AC%E9%83%BD%E3%82%B5%E3%83%B3"
                + "%E3%83%97%E3%83%AB%E5%8C%BA%E4%B8%AD%E5%A4%AE%EF%BC%91%E4%B8%81"
                + "%E7%9B%AE%EF%BC%92%EF%BC%93%E2%88%92%EF%BC%92%EF%BC%95+"
                + "%E3%82%B9%E3%83%BC%E3%83%91%E3%83%BC%E3%83%9E%E3%83%BC"
                + "%E3%82%B1%E3%83%83%E3%83%88%E3%82%B5%E3%83%B3%E3%83%97%E3%83%AB"
                + "%E4%B8%AD%E5%A4%AE%E5%BA%97"
                + "/data=!4m2!3m1!1s0x0000000000000000:0x0000000000000000!18m1!1e1";
        check("resolved short url has no coords",
                CoordParser.parse(resolved) == null);
        String[] parts = CoordParser.splitPlaceSegment(
                CoordParser.placeSegmentFromUrl(resolved));
        check("resolved segment name split: " + parts[0],
                parts[0].equals("スーパーマーケットサンプル中央店"));
        check("resolved segment address split: " + parts[1],
                parts[1].contains("東京都サンプル区中央"));
        check("resolved segment query keeps address+name",
                parts[2].contains("東京都サンプル区中央")
                        && parts[2].contains("スーパーマーケットサンプル中央店"));
        check("place name from resolved url is shop only",
                CoordParser.placeNameFromUrl(resolved)
                        .equals("スーパーマーケットサンプル中央店"));
        check("plain place segment", CoordParser.splitPlaceSegment("東京駅")[0]
                .equals("東京駅"));
        check("extract url trims trailing bracket",
                "https://maps.app.goo.gl/abc123".equals(CoordParser.extractUrl(
                        "店名（https://maps.app.goo.gl/abc123）")));
        check("guess name from maps share with address line",
                "スーパーマーケットサンプル中央店".equals(CoordParser.guessName(
                        "スーパーマーケットサンプル中央店\n"
                                + "〒100-0000 東京都サンプル区中央1丁目23−25\n"
                                + "https://maps.app.goo.gl/example123")));

        // Report payload: typed fields, escaping, expiry, body cap.
        String payload = ReportSender.buildPayload(
                "io.github.khys.favnavi", "よく行く店ナビ", "0.9", 9,
                "manual", "uid123", "line1\n\"quoted\"", 0L);
        check("report payload app", payload.contains(
                "\"app\":{\"stringValue\":\"io.github.khys.favnavi\"}"));
        check("report payload versionCode", payload.contains(
                "\"versionCode\":{\"integerValue\":\"9\"}"));
        check("report payload createdAt server time", payload.contains(
                "\"fieldPath\":\"createdAt\",\"setToServerValue\":\"REQUEST_TIME\""));
        check("report payload expireAt +30d", payload.contains(
                "\"expireAt\":{\"timestampValue\":\"1970-01-31T00:00:00.000Z\"}"));
        check("report payload body escaped", payload.contains(
                "line1\\n\\\"quoted\\\""));
        check("report jsonString", "abc".equals(ReportSender.jsonString(
                "{\"idToken\":\"abc\",\"localId\":\"u1\"}", "idToken")));
        check("report trimBody cap",
                ReportSender.trimBody("x".repeat(700000)).length() <= 600000);
        check("report configured", ReportSender.configured());

        // Car paging: action strip allows one custom-title action, so
        // paging rows must fit inside the host row limit.
        check("paging max custom-title actions is 1",
                CarPaging.MAX_CUSTOM_TITLE_ACTIONS == 1);
        CarPaging single = CarPaging.plan(5, 6, 0);
        check("paging single page", single.pageCount == 1
                && !single.hasPrev && !single.hasNext
                && single.rowCount() == 5);
        CarPaging first = CarPaging.plan(19, 6, 0);
        check("paging first page reserves rows", first.pageSize == 4
                && first.pageCount == 5 && !first.hasPrev && first.hasNext
                && first.rowCount() <= 6);
        CarPaging mid = CarPaging.plan(19, 6, 2);
        check("paging middle page rows within limit", mid.hasPrev
                && mid.hasNext && mid.rowCount() <= 6
                && mid.from == 8 && mid.to == 12);
        CarPaging last = CarPaging.plan(19, 6, 99);
        check("paging clamps to last page", last.safePage == 4
                && last.hasPrev && !last.hasNext && last.to == 19
                && last.rowCount() <= 6);
        CarPaging exact = CarPaging.plan(6, 6, 0);
        check("paging exact fit no paging rows", exact.pageCount == 1
                && exact.rowCount() == 6);
        CarPaging over = CarPaging.plan(7, 6, 1);
        check("paging just over limit", over.pageCount == 2
                && over.rowCount() <= 6 && over.to == 7);


        // Nominatim fallback parsing (response shape as measured
        // 2026-12-26, values replaced with dummies) and duplicate
        // detection.
        String nominatim = "[{\"place_id\":123456789,\"lat\":\"35.6802000\","
                + "\"lon\":\"139.7603000\",\"name\":\"サンプルモール\","
                + "\"display_name\":\"サンプルモール, 中央通り, 中央三丁目, "
                + "中央, サンプル区, 東京, 100-0000, 日本\"}]";
        java.util.List<PlaceSearch.Candidate> osm =
                PlaceSearch.parseNominatim(nominatim);
        check("nominatim parse count", osm.size() == 1);
        check("nominatim parse name", "サンプルモール".equals(osm.get(0).name));
        check("nominatim parse coords",
                Math.abs(osm.get(0).lat - 35.6802000) < 1e-9
                        && Math.abs(osm.get(0).lon - 139.7603000) < 1e-9);
        check("nominatim parse empty",
                PlaceSearch.parseNominatim("[]").isEmpty());
        check("distance near zero", PlaceSearch.distanceMeters(
                35.680000, 139.760000, 35.680200, 139.760300) < 100.0);
        check("distance far", PlaceSearch.distanceMeters(
                35.680000, 139.760000, 34.693700, 135.502300) > 10000.0);
        java.util.List<FavPlace> existing = java.util.Collections.singletonList(
                new FavPlace("サンプルモール中央", "", 35.680000, 139.760000));
        check("duplicate same name", PlaceSearch.findDuplicate(
                existing, "サンプルモール中央", 35.0, 139.0) != null);
        check("duplicate near coords", PlaceSearch.findDuplicate(
                existing, "サンプルモール", 35.680200, 139.760300) != null);
        check("no duplicate far", PlaceSearch.findDuplicate(
                existing, "東京駅", 35.6815038, 139.766874) == null);

        check("handoff Y is valid and first (default)",
                Settings.isHandoffMethod(Settings.HANDOFF_Y)
                        && Settings.HANDOFF_Y.equals(Settings.HANDOFF_METHODS[0]));
        check("handoff Y label mentions Yahoo direct",
                Settings.handoffLabel(Settings.HANDOFF_Y).contains("Yahoo"));
        check("handoff unknown falls back label Y",
                Settings.handoffLabel("Z").contains("Yahoo"));
        check("geo fallback A unchanged",
                NaviLauncher.buildGeoUri(tokyo, Settings.HANDOFF_A)
                        .startsWith("geo:35.681504,139.766874?q="));
        String[] routes = NaviLauncher.yahooRouteOrder();
        check("Y routes: startActivity, pinned, then unpinned navigate",
                routes.length == 3
                        && NaviLauncher.ROUTE_START_ACTIVITY.equals(routes[0])
                        && NaviLauncher.ROUTE_START_CAR_APP.equals(routes[1])
                        && NaviLauncher.ROUTE_START_CAR_APP_UNPINNED
                                .equals(routes[2]));

        check("never close after successful navigate (v0.22 no-finish)",
                !NaviLauncher.shouldCloseAfterLaunch(null));
        check("keep screens open after failed launch",
                !NaviLauncher.shouldCloseAfterLaunch("error"));
        check("foreground mode is navigate without finish",
                "navigate-pinned+unpinned-no-finish".equals(
                        NaviLauncher.FOREGROUND_MODE));
        check("Y foreground route is ACTION_NAVIGATE geo-q coords-only",
                NaviLauncher.ROUTE_START_CAR_APP.contains("ACTION_NAVIGATE")
                        && NaviLauncher.ROUTE_START_CAR_APP
                                .contains("geo-q-coords-only")
                        && NaviLauncher.ROUTE_START_CAR_APP_UNPINNED
                                .contains("geo-q-coords-only")
                        && NaviLauncher.buildCarNavigateGeoUri(tokyo)
                                .equals("geo:0,0?q=35.681504,139.766874"));
        check("Yahoo package pinned for navigate delivery",
                "jp.co.yahoo.android.apps.navi".equals(
                        NaviLauncher.YAHOO_PACKAGE));
        check("launch guard delay is short but non-zero",
                NaviLauncher.LAUNCH_GUARD_RELEASE_DELAY_MS >= 500
                        && NaviLauncher.LAUNCH_GUARD_RELEASE_DELAY_MS <= 2000);

        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILURES");
        if (failures > 0) {
            System.exit(1);
        }
        Arrays.hashCode(args);
    }
}

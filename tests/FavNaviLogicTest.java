import io.github.khys.favnavi.CoordParser;
import io.github.khys.favnavi.FavPlace;
import io.github.khys.favnavi.NaviLauncher;
import io.github.khys.favnavi.PlaceJson;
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

        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILURES");
        if (failures > 0) {
            System.exit(1);
        }
        Arrays.hashCode(args);
    }
}

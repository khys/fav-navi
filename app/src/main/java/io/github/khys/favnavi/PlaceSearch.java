package io.github.khys.favnavi;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Shop-name search fallback via OpenStreetMap Nominatim, used only when
 * Android's Geocoder (address-oriented) finds nothing for a shop name.
 * Usage policy: identifying User-Agent, at most one request per user
 * search action, results attributed to OpenStreetMap contributors.
 */
public final class PlaceSearch {
    public static final String ATTRIBUTION = "© OpenStreetMap contributors";
    private static final String USER_AGENT =
            "FavNavi/0.14 (io.github.khys.favnavi; personal use)";

    private PlaceSearch() {
    }

    /** One search candidate, regardless of which backend found it. */
    public static final class Candidate {
        public final String name;
        public final String address;
        public final double lat;
        public final double lon;
        public final boolean fromOsm;

        public Candidate(String name, String address,
                         double lat, double lon, boolean fromOsm) {
            this.name = name == null ? "" : name;
            this.address = address == null ? "" : address;
            this.lat = lat;
            this.lon = lon;
            this.fromOsm = fromOsm;
        }
    }

    /** Blocking; call from a background thread. Empty on any failure. */
    public static List<Candidate> searchNominatim(String query) {
        try {
            String url = "https://nominatim.openstreetmap.org/search"
                    + "?format=jsonv2&limit=8&accept-language=ja&q="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8.name());
            HttpURLConnection conn =
                    (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            if (conn.getResponseCode() != 200) {
                return new ArrayList<>();
            }
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(),
                            StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    body.append(line);
                }
            }
            return parseNominatim(body.toString());
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /**
     * Minimal extraction of name/display_name/lat/lon from Nominatim
     * jsonv2 output (flat objects; no JSON library on the test JVM).
     */
    public static List<Candidate> parseNominatim(String json) {
        List<Candidate> out = new ArrayList<>();
        if (json == null) {
            return out;
        }
        int pos = 0;
        while (true) {
            int start = json.indexOf("\"lat\"", pos);
            if (start < 0) {
                break;
            }
            int objStart = json.lastIndexOf('{', start);
            int objEnd = json.indexOf('}', start);
            if (objStart < 0 || objEnd < 0) {
                break;
            }
            String obj = json.substring(objStart, objEnd);
            pos = objEnd + 1;
            String lat = stringField(obj, "lat");
            String lon = stringField(obj, "lon");
            if (lat == null || lon == null) {
                continue;
            }
            try {
                double la = Double.parseDouble(lat);
                double lo = Double.parseDouble(lon);
                String name = stringField(obj, "name");
                String display = stringField(obj, "display_name");
                out.add(new Candidate(name != null ? name : "",
                        display != null ? display : "", la, lo, true));
            } catch (NumberFormatException ignored) {
                // Skip malformed entries.
            }
        }
        return out;
    }

    private static String stringField(String obj, String key) {
        String needle = "\"" + key + "\":\"";
        int i = obj.indexOf(needle);
        if (i < 0) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int j = i + needle.length(); j < obj.length(); j++) {
            char c = obj.charAt(j);
            if (c == '\\' && j + 1 < obj.length()) {
                char next = obj.charAt(++j);
                if (next == 'u' && j + 4 < obj.length()) {
                    sb.append((char) Integer.parseInt(
                            obj.substring(j + 1, j + 5), 16));
                    j += 4;
                } else {
                    sb.append(next);
                }
            } else if (c == '"') {
                return sb.toString();
            } else {
                sb.append(c);
            }
        }
        return null;
    }

    /** Great-circle distance in metres. */
    public static double distanceMeters(double lat1, double lon1,
                                        double lat2, double lon2) {
        double earth = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return earth * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /**
     * Existing place that looks like the same shop: same name, or within
     * 100 m. Null when there is none.
     */
    public static FavPlace findDuplicate(List<FavPlace> places, String name,
                                         double lat, double lon) {
        String trimmed = name == null ? "" : name.trim();
        for (FavPlace place : places) {
            if (!trimmed.isEmpty() && place.name.equals(trimmed)) {
                return place;
            }
            if (distanceMeters(place.lat, place.lon, lat, lon) <= 100.0) {
                return place;
            }
        }
        return null;
    }
}

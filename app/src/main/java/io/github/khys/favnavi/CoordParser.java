package io.github.khys.favnavi;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pulls latitude/longitude out of pasted text: Google Maps URLs
 * ({@code @lat,lon}, {@code q=lat,lon}, {@code ll=}, {@code center=}),
 * {@code geo:lat,lon}, or a plain {@code lat, lon} pair.
 * Shortened share links (maps.app.goo.gl) carry no coordinates and
 * return null; resolve them first with {@link ShortUrlResolver}.
 */
public final class CoordParser {
    private static final Pattern PAIR =
            Pattern.compile("(-?\\d{1,3}\\.\\d+)\\s*,\\s*(-?\\d{1,3}\\.\\d+)");
    // Canonical Maps place URL: !3d<lat>!4d<lon> is the place itself,
    // while @lat,lon is only the map viewport centre.
    private static final Pattern PLACE_PAIR =
            Pattern.compile("!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)");
    private static final Pattern URL =
            Pattern.compile("https?://[^\\s]+");

    private CoordParser() {
    }

    /** Returns {lat, lon} or null when no plausible pair is present. */
    public static double[] parse(String text) {
        if (text == null) {
            return null;
        }
        Matcher place = PLACE_PAIR.matcher(text);
        if (place.find()) {
            double lat = Double.parseDouble(place.group(1));
            double lon = Double.parseDouble(place.group(2));
            if (lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180) {
                return new double[]{lat, lon};
            }
        }
        Matcher m = PAIR.matcher(text);
        while (m.find()) {
            double lat = Double.parseDouble(m.group(1));
            double lon = Double.parseDouble(m.group(2));
            if (lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180
                    && !(lat == 0 && lon == 0)) {
                return new double[]{lat, lon};
            }
        }
        return null;
    }

    /**
     * Best-effort place name from shared text (e.g. a Google Maps share):
     * the first non-URL line. Returns "" when nothing usable is there.
     */
    public static String guessName(String text) {
        if (text == null) {
            return "";
        }
        for (String line : text.split("\\R")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("http://") || t.startsWith("https://")) {
                continue;
            }
            // Drop a trailing URL on the same line.
            int urlAt = t.indexOf("http");
            if (urlAt > 0) {
                t = t.substring(0, urlAt).trim();
            }
            if (!t.isEmpty()) {
                return t;
            }
        }
        return "";
    }

    /** First http(s) URL in the text, or null. */
    public static String extractUrl(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = URL.matcher(text);
        return m.find() ? m.group() : null;
    }

    /**
     * Place name from a canonical Maps URL: the /place/<name>/ segment,
     * or a non-coordinate q= parameter. Returns "" when absent.
     */
    public static String placeNameFromUrl(String url) {
        if (url == null) {
            return "";
        }
        int at = url.indexOf("/place/");
        if (at >= 0) {
            String rest = url.substring(at + "/place/".length());
            int end = rest.length();
            for (char c : new char[]{'/', '?', '@'}) {
                int i = rest.indexOf(c);
                if (i >= 0 && i < end) {
                    end = i;
                }
            }
            String name = decode(rest.substring(0, end)).trim();
            if (!name.isEmpty() && parse(name) == null) {
                return name;
            }
        }
        int q = url.indexOf("q=");
        if (q >= 0) {
            String rest = url.substring(q + 2);
            int amp = rest.indexOf('&');
            if (amp >= 0) {
                rest = rest.substring(0, amp);
            }
            String name = decode(rest).trim();
            if (!name.isEmpty() && parse(name) == null) {
                return name;
            }
        }
        return "";
    }

    private static String decode(String s) {
        try {
            return java.net.URLDecoder.decode(s.replace("+", "%20"), "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}

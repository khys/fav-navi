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
        if (!m.find()) {
            return null;
        }
        // Shared text often wraps the URL in brackets / punctuation.
        return m.group().replaceAll("[)\\]）】」、。,.]+$", "");
    }

    /**
     * Decoded /place/<segment>/ of a Maps URL, or "". A resolved
     * maps.app.goo.gl link lands on /place/〒100-0000+東京都…+店名/
     * with NO coordinates anywhere in the URL (verified 2026-12-24:
     * no @lat,lon, no !3d/!4d), so the segment is all we get: postal
     * code + address + place name, space separated.
     */
    public static String placeSegmentFromUrl(String url) {
        if (url == null) {
            return "";
        }
        int at = url.indexOf("/place/");
        if (at < 0) {
            return "";
        }
        String rest = url.substring(at + "/place/".length());
        int end = rest.length();
        for (char c : new char[]{'/', '?', '@'}) {
            int i = rest.indexOf(c);
            if (i >= 0 && i < end) {
                end = i;
            }
        }
        return decode(rest.substring(0, end)).trim();
    }

    /**
     * Splits a /place/ segment into {name, address, searchQuery}.
     * "〒100-0000 東京都サンプル区中央１丁目２３−２５ スーパーマーケットサンプル中央店"
     * -> name=スーパーマーケットサンプル中央店,
     * address=東京都サンプル区中央１丁目２３−２５,
     * query=address + name (geocodes to the place). A plain segment
     * like "東京駅" -> name=query=東京駅, address="".
     */
    public static String[] splitPlaceSegment(String segment) {
        if (segment == null || segment.trim().isEmpty()) {
            return new String[]{"", "", ""};
        }
        String s = segment.trim().replaceAll("\\s+", " ");
        String[] tokens = s.split(" ");
        int i = 0;
        if (tokens[0].startsWith("〒")) {
            i = 1;
        }
        // Address tokens carry prefecture/city/丁目/番地 markers or are
        // mostly digits; the place name is whatever follows them.
        int addrEnd = i;
        while (addrEnd < tokens.length && looksLikeAddress(tokens[addrEnd])) {
            addrEnd++;
        }
        if (addrEnd == i || addrEnd == tokens.length) {
            // No address prefix, or everything looked like an address:
            // treat the whole segment (minus postal code) as the query,
            // and the last token as the best name guess when there is one.
            String query = join(tokens, i, tokens.length);
            String name = addrEnd == tokens.length && tokens.length - i > 1
                    ? tokens[tokens.length - 1] : query;
            return new String[]{name, "", query};
        }
        String address = join(tokens, i, addrEnd);
        String name = join(tokens, addrEnd, tokens.length);
        return new String[]{name, address, address + " " + name};
    }

    private static boolean looksLikeAddress(String token) {
        if (token.matches("[0-9０-９\\-−ー]+")) {
            return true;
        }
        return token.matches(".*(都|道|府|県|市|区|町|村|丁目|番地|号).*")
                && token.matches(".*[0-9０-９].*|.*(都|道|府|県).*");
    }

    private static String join(String[] tokens, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(tokens[i]);
        }
        return sb.toString();
    }

    /**
     * Place name from a canonical Maps URL: the /place/<name>/ segment,
     * or a non-coordinate q= parameter. Returns "" when absent.
     */
    public static String placeNameFromUrl(String url) {
        if (url == null) {
            return "";
        }
        String segment = placeSegmentFromUrl(url);
        if (!segment.isEmpty() && parse(segment) == null) {
            return splitPlaceSegment(segment)[0];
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

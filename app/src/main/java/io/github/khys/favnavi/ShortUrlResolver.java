package io.github.khys.favnavi;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Resolves shortened Google Maps links (maps.app.goo.gl / goo.gl/maps)
 * by following redirects manually and returning the final URL, which
 * carries the place name and coordinates. Network work: call off the
 * UI thread. Only the redirect chain is followed; no page body is read.
 */
public final class ShortUrlResolver {
    private static final int MAX_REDIRECTS = 8;

    private ShortUrlResolver() {
    }

    public static boolean isShortMapsUrl(String url) {
        if (url == null) {
            return false;
        }
        String u = url.trim().toLowerCase(java.util.Locale.ROOT);
        return u.contains("maps.app.goo.gl/") || u.contains("goo.gl/maps/");
    }

    /** Returns the final URL after redirects. Throws on network failure. */
    public static String resolve(String url) throws IOException {
        String current = url.trim();
        for (int i = 0; i < MAX_REDIRECTS; i++) {
            HttpURLConnection conn =
                    (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestMethod("GET");
            // A browser-like UA makes Maps answer with the canonical
            // place URL instead of an app-install interstitial.
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36");
            int code = conn.getResponseCode();
            String location = conn.getHeaderField("Location");
            conn.disconnect();
            if (code >= 300 && code < 400 && location != null) {
                current = new URL(new URL(current), location).toString();
                continue;
            }
            return current;
        }
        return current;
    }
}

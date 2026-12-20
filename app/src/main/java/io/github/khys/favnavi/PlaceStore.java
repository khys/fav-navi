package io.github.khys.favnavi;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Registered places, kept in SharedPreferences as a JSON array. */
public final class PlaceStore {
    private static final String PREFS = "favnavi";
    private static final String KEY_PLACES = "places";
    private static final String KEY_SEEDED = "seeded";
    public static final String KEY_LAST_LOG = "last_launch_log";

    private PlaceStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<FavPlace> load(Context context) {
        SharedPreferences p = prefs(context);
        if (!p.getBoolean(KEY_SEEDED, false)) {
            // One sample so the car-side handoff can be tested before
            // registering anything. Coordinates are Yahoo!カーナビ's own
            // published URL-scheme sample (Tokyo Station). Deletable.
            List<FavPlace> seed = new ArrayList<>();
            seed.add(new FavPlace("東京駅（サンプル）", "東京都千代田区丸の内1-9-1",
                    35.6815038, 139.766874));
            save(context, seed);
            p.edit().putBoolean(KEY_SEEDED, true).apply();
            return seed;
        }
        List<FavPlace> places = new ArrayList<>();
        String json = p.getString(KEY_PLACES, "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                places.add(new FavPlace(o.optString("name"), o.optString("address"),
                        o.optString("category"),
                        o.getDouble("lat"), o.getDouble("lon")));
            }
        } catch (JSONException ignored) {
            // Corrupt data reads as an empty list rather than crashing in the car.
        }
        return places;
    }

    public static void save(Context context, List<FavPlace> places) {
        JSONArray arr = new JSONArray();
        for (FavPlace place : places) {
            JSONObject o = new JSONObject();
            try {
                o.put("name", place.name);
                o.put("address", place.address);
                o.put("category", place.category);
                o.put("lat", place.lat);
                o.put("lon", place.lon);
            } catch (JSONException ignored) {
            }
            arr.put(o);
        }
        prefs(context).edit().putString(KEY_PLACES, arr.toString()).apply();
    }

    /**
     * Display categories with counts, in first-appearance order,
     * with 未分類 moved to the end.
     */
    public static Map<String, Integer> categories(List<FavPlace> places) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (FavPlace place : places) {
            String cat = place.displayCategory();
            counts.put(cat, counts.containsKey(cat) ? counts.get(cat) + 1 : 1);
        }
        Integer uncategorized = counts.remove(FavPlace.UNCATEGORIZED);
        if (uncategorized != null) {
            counts.put(FavPlace.UNCATEGORIZED, uncategorized);
        }
        return counts;
    }

    public static void recordLaunchLog(Context context, String log) {
        prefs(context).edit().putString(KEY_LAST_LOG, log).apply();
    }

    public static String lastLaunchLog(Context context) {
        return prefs(context).getString(KEY_LAST_LOG, "");
    }
}

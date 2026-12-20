package io.github.khys.favnavi;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.text.SpannableStringBuilder;
import android.text.Spanned;

import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.constraints.ConstraintManager;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.CarLocation;
import androidx.car.app.model.Distance;
import androidx.car.app.model.DistanceSpan;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.MessageTemplate;
import androidx.car.app.model.Metadata;
import androidx.car.app.model.Place;
import androidx.car.app.model.PlaceListMapTemplate;
import androidx.car.app.model.PlaceMarker;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;

import java.util.List;

/**
 * Car-side list of registered places. One tap hands the destination to
 * the most recently launched navigation app via the official
 * startCarApp(ACTION_NAVIGATE) handoff.
 *
 * With location permission this is a PlaceListMapTemplate (host map +
 * list, real distances). Without it, rows cannot carry the distance span
 * that template requires, so it falls back to a plain ListTemplate.
 */
public final class FavScreen extends Screen {
    private final int page;
    /** Display category to filter by, or null for all places. */
    private final String category;
    private final boolean fromCategories;

    public FavScreen(CarContext carContext, int page) {
        this(carContext, page, null, false);
    }

    public FavScreen(CarContext carContext, int page, String category,
                     boolean fromCategories) {
        super(carContext);
        this.page = page;
        this.category = category;
        this.fromCategories = fromCategories;
        DiagLog.observeScreen(this, "FavScreen(page=" + page
                + ", category=" + category + ")");
    }

    @Override
    public Template onGetTemplate() {
        CarContext context = getCarContext();
        List<FavPlace> all = PlaceStore.load(context);
        List<FavPlace> places = new java.util.ArrayList<>();
        for (FavPlace place : all) {
            if (category == null || category.equals(place.displayCategory())) {
                places.add(place);
            }
        }
        if (places.isEmpty()) {
            DiagLog.log(context, "car", "FavScreen template=MessageTemplate"
                    + " places=0 category=" + category);
            return new MessageTemplate.Builder(
                    "スマホの「よく行く店ナビ」で店を登録してください")
                    .setTitle("よく行く店")
                    .setHeaderAction(Action.APP_ICON)
                    .build();
        }

        Location here = lastKnownLocation(context);
        boolean mapMode = here != null;
        int limit = contentLimit(context, mapMode);
        int pageCount = (places.size() + limit - 1) / limit;
        int safePage = Math.min(page, pageCount - 1);
        int from = safePage * limit;
        int to = Math.min(from + limit, places.size());

        ItemList.Builder list = new ItemList.Builder();
        for (int i = from; i < to; i++) {
            FavPlace place = places.get(i);
            Row.Builder row = new Row.Builder()
                    .setTitle(place.name)
                    .setOnClickListener(() -> openInYahooNavi(place));
            if (mapMode) {
                float[] dist = new float[1];
                Location.distanceBetween(here.getLatitude(), here.getLongitude(),
                        place.lat, place.lon, dist);
                SpannableStringBuilder text = new SpannableStringBuilder();
                text.append(" ", DistanceSpan.create(distanceOf(dist[0])),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (!place.address.isEmpty()) {
                    text.append(" · ").append(place.address);
                }
                row.addText(text);
                row.setMetadata(new Metadata.Builder()
                        .setPlace(new Place.Builder(
                                CarLocation.create(place.lat, place.lon))
                                .setMarker(new PlaceMarker.Builder()
                                        .setLabel(String.valueOf(i - from + 1))
                                        .build())
                                .build())
                        .build());
            } else if (!place.address.isEmpty()) {
                row.addText(place.address);
            }
            list.addItem(row.build());
        }

        String baseTitle = category != null ? category : "よく行く店";
        String title = pageCount > 1
                ? baseTitle + "（" + (safePage + 1) + "/" + pageCount + "）"
                : baseTitle;
        Action headerAction = fromCategories ? Action.BACK : Action.APP_ICON;
        ActionStrip strip = pagingStrip(safePage, pageCount, mapMode);
        DiagLog.log(context, "car", "FavScreen template="
                + (mapMode ? "PlaceListMapTemplate" : "ListTemplate")
                + " rows=" + (to - from) + "/" + places.size()
                + " page=" + (safePage + 1) + "/" + pageCount
                + " limit=" + limit + " mapMode=" + mapMode
                + " category=" + category + " location=" + locationText(here));

        if (mapMode) {
            PlaceListMapTemplate.Builder builder = new PlaceListMapTemplate.Builder()
                    .setTitle(title)
                    .setHeaderAction(headerAction)
                    .setItemList(list.build())
                    .setCurrentLocationEnabled(context.checkSelfPermission(
                            Manifest.permission.ACCESS_FINE_LOCATION)
                            == PackageManager.PERMISSION_GRANTED)
                    .setAnchor(new Place.Builder(
                            CarLocation.create(here.getLatitude(), here.getLongitude()))
                            .build())
                    .setOnContentRefreshListener(() -> {
                        DiagLog.log(context, "car",
                                "FavScreen onContentRefresh page=" + page);
                        invalidate();
                    });
            if (strip != null) {
                builder.setActionStrip(strip);
            }
            return builder.build();
        }
        ListTemplate.Builder builder = new ListTemplate.Builder()
                .setTitle(title)
                .setHeaderAction(headerAction)
                .setSingleList(list.build());
        if (strip != null) {
            builder.setActionStrip(strip);
        }
        return builder.build();
    }

    private void openInYahooNavi(FavPlace place) {
        CarContext context = getCarContext();
        DiagLog.log(context, "car", "FavScreen row tap name=" + place.name
                + " category=" + place.displayCategory() + " page=" + page);
        String error = NaviLauncher.launchCar(context, place);
        if (error != null) {
            CarToast.makeText(context, error, CarToast.LENGTH_LONG).show();
        } else {
            CarToast.makeText(context, "ナビを開きます: " + place.name,
                    CarToast.LENGTH_SHORT).show();
        }
    }

    private ActionStrip pagingStrip(int safePage, int pageCount, boolean mapMode) {
        ActionStrip.Builder strip = new ActionStrip.Builder();
        int buttons = 0;
        if (safePage > 0) {
            strip.addAction(new Action.Builder()
                    .setTitle("前へ")
                    .setOnClickListener(() -> {
                        DiagLog.log(getCarContext(), "car",
                                "FavScreen paging 前へ from page=" + safePage);
                        getScreenManager().pop();
                    })
                    .build());
            buttons++;
        }
        if (safePage + 1 < pageCount) {
            strip.addAction(new Action.Builder()
                    .setTitle("次へ")
                    .setOnClickListener(() -> {
                        DiagLog.log(getCarContext(), "car",
                                "FavScreen paging 次へ from page=" + safePage);
                        getScreenManager().push(new FavScreen(getCarContext(),
                                safePage + 1, category, fromCategories));
                    })
                    .build());
            buttons++;
        }
        if (buttons < 2) {
            strip.addAction(new Action.Builder()
                    .setTitle("更新テスト")
                    .setOnClickListener(() -> {
                        DiagLog.log(getCarContext(), "car",
                                "FavScreen open ProbeScreen page=" + safePage);
                        getScreenManager().push(new ProbeScreen(getCarContext()));
                    })
                    .build());
            buttons++;
        }
        if (buttons < 2) {
            int limitType = mapMode
                    ? ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST
                    : ConstraintManager.CONTENT_LIMIT_TYPE_LIST;
            strip.addAction(new Action.Builder()
                    .setTitle("記録")
                    .setOnClickListener(() -> CarToast.makeText(getCarContext(),
                            DiagLog.recordMarker(getCarContext(),
                                    "FavScreen(page=" + safePage + ")", limitType),
                            CarToast.LENGTH_LONG).show())
                    .build());
        }
        return strip.build();
    }

    /** Provider / age / accuracy only; coordinates stay out of the log. */
    private static String locationText(Location here) {
        if (here == null) {
            return "none";
        }
        long ageSec = Math.max(0, (System.currentTimeMillis() - here.getTime()) / 1000);
        return "provider=" + here.getProvider() + " ageSec=" + ageSec
                + " accuracyM=" + (here.hasAccuracy()
                ? String.valueOf(Math.round(here.getAccuracy())) : "?");
    }

    private int contentLimit(CarContext context, boolean mapMode) {
        try {
            int limit = context.getCarService(ConstraintManager.class)
                    .getContentLimit(mapMode
                            ? ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST
                            : ConstraintManager.CONTENT_LIMIT_TYPE_LIST);
            if (limit > 0) {
                return limit;
            }
        } catch (RuntimeException ignored) {
        }
        return 6;
    }

    private static Distance distanceOf(float meters) {
        if (meters < 1000f) {
            return Distance.create(Math.round(meters / 10f) * 10.0,
                    Distance.UNIT_METERS);
        }
        return Distance.create(meters / 1000.0, Distance.UNIT_KILOMETERS_P1);
    }

    private static Location lastKnownLocation(Context context) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
                && context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        LocationManager lm =
                (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            return null;
        }
        Location best = null;
        for (String provider : new String[]{
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location loc = lm.getLastKnownLocation(provider);
                if (loc != null && (best == null || loc.getTime() > best.getTime())) {
                    best = loc;
                }
            } catch (RuntimeException ignored) {
            }
        }
        return best;
    }
}

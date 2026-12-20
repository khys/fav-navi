package io.github.khys.favnavi;

import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.constraints.ConstraintManager;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.MessageTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Car-side entry point when places span more than one category:
 * pick a category first, then the place, instead of paging through
 * every registered place. With a single category the session goes
 * straight to the place list, keeping it one tap.
 */
public final class CategoryScreen extends Screen {
    private final int page;

    public CategoryScreen(CarContext carContext, int page) {
        super(carContext);
        this.page = page;
        DiagLog.observeScreen(this, "CategoryScreen(page=" + page + ")");
    }

    @Override
    public Template onGetTemplate() {
        CarContext context = getCarContext();
        List<FavPlace> places = PlaceStore.load(context);
        if (places.isEmpty()) {
            DiagLog.log(context, "car",
                    "CategoryScreen template=MessageTemplate places=0");
            return new MessageTemplate.Builder(
                    "スマホの「よく行く店ナビ」で店を登録してください")
                    .setTitle("よく行く店")
                    .setHeaderAction(Action.APP_ICON)
                    .build();
        }
        Map<String, Integer> categories = PlaceStore.categories(places);
        if (categories.size() <= 1) {
            DiagLog.log(context, "car", "CategoryScreen single category -> FavScreen");
            return new FavScreen(context, 0).onGetTemplate();
        }

        // Rows: すべて first, then each category with its count.
        List<String> labels = new ArrayList<>();
        List<String> filters = new ArrayList<>(); // null = all
        labels.add("すべて（" + places.size() + "件）");
        filters.add(null);
        for (Map.Entry<String, Integer> e : categories.entrySet()) {
            labels.add(e.getKey() + "（" + e.getValue() + "件）");
            filters.add(e.getKey());
        }

        int limit = contentLimit(context);
        int pageCount = (labels.size() + limit - 1) / limit;
        int safePage = Math.min(page, pageCount - 1);
        int from = safePage * limit;
        int to = Math.min(from + limit, labels.size());

        ItemList.Builder list = new ItemList.Builder();
        for (int i = from; i < to; i++) {
            String filter = filters.get(i);
            String label = labels.get(i);
            list.addItem(new Row.Builder()
                    .setTitle(label)
                    .setBrowsable(true)
                    .setOnClickListener(() -> {
                        DiagLog.log(context, "car",
                                "CategoryScreen select label=" + label
                                        + " filter=" + filter);
                        getScreenManager().push(
                                new FavScreen(context, 0, filter, true));
                    })
                    .build());
        }

        String title = pageCount > 1
                ? "よく行く店（" + (safePage + 1) + "/" + pageCount + "）"
                : "よく行く店";
        DiagLog.log(context, "car", "CategoryScreen template=ListTemplate"
                + " rows=" + (to - from) + "/" + labels.size()
                + " page=" + (safePage + 1) + "/" + pageCount
                + " limit=" + limit + " categories=" + categories.keySet());
        ListTemplate.Builder builder = new ListTemplate.Builder()
                .setTitle(title)
                .setHeaderAction(Action.APP_ICON)
                .setSingleList(list.build());
        ActionStrip.Builder strip = new ActionStrip.Builder();
        int buttons = 0;
        if (safePage > 0) {
            strip.addAction(new Action.Builder()
                    .setTitle("前へ")
                    .setOnClickListener(() -> {
                        DiagLog.log(context, "car",
                                "CategoryScreen paging 前へ from page=" + safePage);
                        getScreenManager().pop();
                    })
                    .build());
            buttons++;
        }
        if (safePage + 1 < pageCount) {
            strip.addAction(new Action.Builder()
                    .setTitle("次へ")
                    .setOnClickListener(() -> {
                        DiagLog.log(context, "car",
                                "CategoryScreen paging 次へ from page=" + safePage);
                        getScreenManager().push(
                                new CategoryScreen(context, safePage + 1));
                    })
                    .build());
            buttons++;
        }
        if (buttons < 2) {
            strip.addAction(new Action.Builder()
                    .setTitle("更新テスト")
                    .setOnClickListener(() -> {
                        DiagLog.log(context, "car",
                                "CategoryScreen open ProbeScreen");
                        getScreenManager().push(new ProbeScreen(context));
                    })
                    .build());
            buttons++;
        }
        if (buttons < 2) {
            strip.addAction(new Action.Builder()
                    .setTitle("記録")
                    .setOnClickListener(() -> CarToast.makeText(context,
                            DiagLog.recordMarker(context,
                                    "CategoryScreen(page=" + safePage + ")",
                                    ConstraintManager.CONTENT_LIMIT_TYPE_LIST),
                            CarToast.LENGTH_LONG).show())
                    .build());
        }
        builder.setActionStrip(strip.build());
        return builder.build();
    }

    private int contentLimit(CarContext context) {
        try {
            int limit = context.getCarService(ConstraintManager.class)
                    .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST);
            if (limit > 0) {
                return limit;
            }
        } catch (RuntimeException ignored) {
        }
        return 6;
    }
}

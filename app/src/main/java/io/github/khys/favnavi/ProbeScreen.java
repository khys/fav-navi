package io.github.khys.favnavi;

import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;

import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.constraints.ConstraintManager;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.Distance;
import androidx.car.app.model.DistanceSpan;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;

import java.util.Locale;

/**
 * Update / step-limit probe for the highway-assist design: refreshes
 * itself every 10 seconds via invalidate() and logs every tick, so one
 * parked session shows how many refreshes the host tolerates.
 *
 * Mode (switched on the phone, read at entry):
 * - distance: same rows, only the distance span shrinks.
 * - rollup:   the head row drops off each tick and the rest roll up,
 *             like passed SAs/JCTs leaving the list.
 * The refresh count is in the template title and the log; exceptions
 * from invalidate() and template builds are logged, not swallowed.
 */
public final class ProbeScreen extends Screen {
    private static final long INTERVAL_MS = 10_000;
    private static final int ROLLUP_POOL = 60;

    private final String mode;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int count;
    private boolean running;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            count++;
            CarContext context = getCarContext();
            try {
                invalidate();
                DiagLog.log(context, "probe", "tick count=" + count
                        + " mode=" + mode + " invalidate() returned");
            } catch (RuntimeException e) {
                DiagLog.log(context, "probe", "tick count=" + count
                        + " mode=" + mode + " invalidate() FAILED exception="
                        + e.getClass().getName() + " message=" + e.getMessage());
            }
            if (running) {
                handler.postDelayed(this, INTERVAL_MS);
            }
        }
    };

    public ProbeScreen(CarContext carContext) {
        super(carContext);
        this.mode = Settings.probeMode(carContext);
        DiagLog.observeScreen(this, "ProbeScreen(mode=" + mode + ")");
        DiagLog.log(carContext, "probe", "entered mode=" + mode
                + " intervalSec=10 limits=" + DiagLog.limitsText(carContext)
                + " appDrivenRefresh=" + DiagLog.appDrivenRefresh(carContext));
        getLifecycle().addObserver((LifecycleEventObserver) (owner, event) -> {
            if (event == Lifecycle.Event.ON_RESUME) {
                start();
            } else if (event == Lifecycle.Event.ON_PAUSE
                    || event == Lifecycle.Event.ON_DESTROY) {
                stop(event.name());
            }
        });
    }

    private void start() {
        if (running) {
            return;
        }
        running = true;
        DiagLog.log(getCarContext(), "probe",
                "timer start count=" + count + " mode=" + mode);
        handler.postDelayed(tick, INTERVAL_MS);
    }

    private void stop(String reason) {
        if (!running) {
            return;
        }
        running = false;
        handler.removeCallbacks(tick);
        DiagLog.log(getCarContext(), "probe",
                "timer stop reason=" + reason + " count=" + count
                        + " mode=" + mode);
    }

    @Override
    public Template onGetTemplate() {
        CarContext context = getCarContext();
        int limit = contentLimit(context);
        ItemList.Builder list = new ItemList.Builder();
        if (Settings.PROBE_ROLLUP.equals(mode)) {
            for (int i = 0; i < limit; i++) {
                int n = count + i + 1;
                list.addItem(new Row.Builder()
                        .setTitle(String.format(Locale.US, "検証繰り上げ-%02d", n))
                        .addText("先頭から順に消えます（全" + ROLLUP_POOL + "件想定）")
                        .build());
            }
        } else {
            double km = Math.max(0.1, 12.0 - count * 0.3);
            for (int i = 0; i < limit; i++) {
                SpannableStringBuilder text = new SpannableStringBuilder();
                text.append(" ", DistanceSpan.create(
                                Distance.create(km + i, Distance.UNIT_KILOMETERS_P1)),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.append(" · 距離だけが変わります");
                list.addItem(new Row.Builder()
                        .setTitle(String.format(Locale.US, "検証距離-%02d", i + 1))
                        .addText(text)
                        .build());
            }
        }
        String title = "更新テスト（"
                + (Settings.PROBE_ROLLUP.equals(mode) ? "繰り上げ" : "距離のみ")
                + "・" + count + "回目）";
        DiagLog.log(context, "probe", "template build count=" + count
                + " mode=" + mode + " rows=" + limit + " limit=" + limit);
        return new ListTemplate.Builder()
                .setTitle(title)
                .setHeaderAction(Action.BACK)
                .setSingleList(list.build())
                .setActionStrip(new ActionStrip.Builder()
                        .addAction(new Action.Builder()
                                .setTitle("記録")
                                .setOnClickListener(() -> CarToast.makeText(context,
                                        DiagLog.recordMarker(context,
                                                "ProbeScreen(mode=" + mode
                                                        + ", count=" + count + ")",
                                                ConstraintManager
                                                        .CONTENT_LIMIT_TYPE_LIST),
                                        CarToast.LENGTH_LONG).show())
                                .build())
                        .build())
                .build();
    }

    private int contentLimit(CarContext context) {
        try {
            int limit = context.getCarService(ConstraintManager.class)
                    .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST);
            if (limit > 0) {
                return limit;
            }
        } catch (RuntimeException e) {
            DiagLog.log(context, "probe", "contentLimit failed exception="
                    + e.getClass().getSimpleName());
        }
        return 6;
    }
}

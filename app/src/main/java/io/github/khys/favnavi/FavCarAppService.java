package io.github.khys.favnavi;

import android.content.Intent;
import android.content.res.Configuration;

import androidx.car.app.CarAppService;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.car.app.SessionInfo;
import androidx.car.app.validation.HostValidator;

/** Android Auto entry point (POI category). */
public final class FavCarAppService extends CarAppService {
    @Override
    public void onCreate() {
        super.onCreate();
        // Earliest marker we can write: if this line is missing after a
        // car launch, the host never bound to the service at all.
        DiagLog.log(this, "car", "FavCarAppService onCreate");
        // The library reads car-app-api.level from the APK during the
        // getAppInfo handshake; log whether it is readable this time.
        try (java.io.InputStream in = getClass().getClassLoader()
                .getResourceAsStream("car-app-api.level")) {
            DiagLog.log(this, "car", "car-app-api.level="
                    + (in == null ? "MISSING"
                            : new String(in.readAllBytes()).trim()));
        } catch (Exception e) {
            DiagLog.log(this, "car", "car-app-api.level read failed: " + e);
        }
        // Main-looper heartbeat: if these markers stop, the main thread
        // is blocked before the host handshake reaches createHostValidator.
        android.os.Handler main = new android.os.Handler(
                android.os.Looper.getMainLooper());
        for (long delay : new long[]{1000, 5000, 15000}) {
            main.postDelayed(() -> DiagLog.log(this, "car",
                    "main looper alive +" + delay + "ms"), delay);
        }
    }

    @Override
    public HostValidator createHostValidator() {
        DiagLog.log(this, "car", "createHostValidator");
        // Personal internal-test app: accept the Android Auto host as-is.
        return new HostValidator.Builder(this)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build();
    }

    @Override
    public Session onCreateSession(SessionInfo sessionInfo) {
        DiagLog.log(this, "car", "onCreateSession info=" + sessionInfo);
        Session session = new Session() {
            @Override
            public Screen onCreateScreen(Intent intent) {
                DiagLog.log(getCarContext(), "car", "Session onCreateScreen intent="
                        + describe(intent));
                // One category (or none): straight to the places, one tap.
                // Several: category list first, so finding a place does not
                // mean paging through everything.
                boolean multiCategory = PlaceStore.categories(
                        PlaceStore.load(getCarContext())).size() > 1;
                DiagLog.log(getCarContext(), "car",
                        "entry screen=" + (multiCategory ? "CategoryScreen" : "FavScreen"));
                Screen screen = multiCategory
                        ? new CategoryScreen(getCarContext(), 0)
                        : new FavScreen(getCarContext(), 0);
                // Environment snapshot + host queries (PackageManager and
                // ConstraintManager binder calls) run after the first
                // template is on its way, never on the session-start path:
                // v0.5 did them synchronously here and the car session
                // hung with an ANR before any log line was written.
                android.content.Context app = getApplicationContext();
                androidx.car.app.CarContext car = getCarContext();
                new Thread(() -> {
                    DiagLog.snapshot(app, "car session");
                    DiagLog.logCarHost(car);
                }, "car-env-snapshot").start();
                return screen;
            }

            @Override
            public void onNewIntent(Intent intent) {
                super.onNewIntent(intent);
                DiagLog.log(getCarContext(), "car",
                        "Session onNewIntent intent=" + describe(intent));
            }

            @Override
            public void onCarConfigurationChanged(Configuration configuration) {
                super.onCarConfigurationChanged(configuration);
                DiagLog.log(getCarContext(), "car",
                        "Session onCarConfigurationChanged uiMode=0x"
                                + Integer.toHexString(configuration.uiMode)
                                + " darkMode=" + getCarContext().isDarkMode());
            }
        };
        DiagLog.observeSession(session);
        return session;
    }

    private static String describe(Intent intent) {
        if (intent == null) {
            return "null";
        }
        return "action=" + intent.getAction() + " data=" + intent.getData();
    }
}

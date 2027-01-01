package io.github.khys.favnavi;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Phone side: register places once, then pick them on the car display.
 * Registration paths, in order of least typing:
 * 1. Share a place from Google Maps to this app, pick from search candidates.
 * 2. Type a shop name / address, pick from search candidates.
 * 3. Paste a Google Maps URL or "lat, lon" coordinates.
 */
public final class MainActivity extends Activity {
    private static final int REQ_LOCATION = 1;
    private static final int REQ_EXPORT = 2;
    private static final int REQ_IMPORT = 3;
    private static final int NAVY = 0xFF232F3E;
    private static final int BORDER = 0xFFD9DEE5;
    private static final int MUTED = 0xFF5B6774;

    private LinearLayout root;
    private EditText nameInput;
    private EditText searchInput;
    private EditText pasteInput;
    private AutoCompleteTextView categoryInput;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        handleShareIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShareIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    // ------------------------------------------------------------------ UI

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);
        // targetSdk 35+ では edge-to-edge が強制され、コンテンツが
        // ステータスバー／ナビゲーションバーの下に潜るため inset 分を空ける。
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                    insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(scroll);
        refresh();
    }

    private void refresh() {
        // Keep whatever is being typed across rebuilds (onResume, deletes…).
        String keepName = nameInput != null ? nameInput.getText().toString() : "";
        String keepSearch = searchInput != null ? searchInput.getText().toString() : "";
        String keepPaste = pasteInput != null ? pasteInput.getText().toString() : "";
        String keepCategory = categoryInput != null
                ? categoryInput.getText().toString() : "";
        root.removeAllViews();

        TextView title = text("よく行く店ナビ", 22, NAVY, true);
        root.addView(title);
        root.addView(text("よく行く店をここで登録しておくと、Android Autoの車載画面で"
                + "選ぶだけでYahoo!カーナビがその店を目的地に開きます。", 14, MUTED, false));

        if (!hasLocationPermission()) {
            LinearLayout card = card();
            card.addView(text("位置情報の許可", 16, NAVY, true));
            card.addView(text("車載画面に現在地と各店までの距離を表示するために使います。"
                    + "許可しなくても一覧と起動は使えます。", 14, MUTED, false));
            Button grant = button("位置情報を許可する");
            grant.setOnClickListener(v -> requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION));
            card.addView(grant);
            root.addView(card);
        }

        root.addView(sectionLabel("登録済みの店"));
        List<FavPlace> places = PlaceStore.load(this);
        if (places.isEmpty()) {
            root.addView(text("まだ登録がありません。下から追加してください。",
                    14, MUTED, false));
        }
        java.util.Map<String, Integer> categories = PlaceStore.categories(places);
        boolean grouped = categories.size() > 1;
        if (!grouped) {
            for (int i = 0; i < places.size(); i++) {
                root.addView(placeCard(places, i));
            }
        } else {
            for (String category : categories.keySet()) {
                root.addView(sectionLabel(category + "（"
                        + categories.get(category) + "件）"));
                for (int i = 0; i < places.size(); i++) {
                    if (category.equals(places.get(i).displayCategory())) {
                        root.addView(placeCard(places, i));
                    }
                }
            }
        }

        root.addView(sectionLabel("店を追加"));
        LinearLayout add = card();
        add.addView(text("おすすめ: Googleマップから共有", 16, NAVY, true));
        add.addView(text("Googleマップで店を開いて「共有」→「よく行く店ナビ」を選ぶだけ。"
                + "店名と場所が自動で入り、確認して登録できます。"
                + "短縮URL（maps.app.goo.gl）の貼り付けにも対応しています。",
                14, MUTED, false));
        nameInput = input("表示名（例: いつものスーパー）");
        nameInput.setText(keepName);
        searchInput = input("店名・住所で検索（例: ヨドバシカメラ 秋葉原）");
        searchInput.setText(keepSearch);
        pasteInput = input("またはGoogleマップのURL・座標を貼り付け");
        pasteInput.setText(keepPaste);
        categoryInput = new AutoCompleteTextView(this);
        categoryInput.setHint("カテゴリ（任意。例: 飲食、買い物、駐車場）");
        categoryInput.setTextSize(15);
        categoryInput.setSingleLine(true);
        categoryInput.setThreshold(0);
        categoryInput.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line,
                new ArrayList<>(PlaceStore.categories(PlaceStore.load(this))
                        .keySet())));
        categoryInput.setText(keepCategory);
        LinearLayout.LayoutParams catLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        catLp.bottomMargin = dp(8);
        categoryInput.setLayoutParams(catLp);
        add.addView(nameInput);
        add.addView(categoryInput);
        add.addView(searchInput);
        Button search = button("検索して候補から登録");
        search.setOnClickListener(v -> searchCandidates());
        add.addView(search);
        add.addView(pasteInput);
        Button paste = button("貼り付けたURL・座標から登録");
        paste.setOnClickListener(v -> registerFromPaste());
        add.addView(paste);
        root.addView(add);

        String log = PlaceStore.lastLaunchLog(this);
        if (!log.isEmpty()) {
            LinearLayout logCard = card();
            logCard.addView(text("直近の起動", 16, NAVY, true));
            logCard.addView(text(log, 14, MUTED, false));
            root.addView(logCard);
        }

        root.addView(settingsCard());
        root.addView(backupCard());
        root.addView(diagCard());

        LinearLayout setup = card();
        setup.addView(text("Android Autoへの表示（初回のみ）", 16, NAVY, true));
        setup.addView(text(
                "1. スマホでAndroid Autoの設定を開く\n"
                        + "2. 一番下の「バージョン」を10回タップして開発者モードを有効化\n"
                        + "3. 右上メニュー「開発者向け設定」→「不明なソース」をオン\n"
                        + "4. 車に接続し、アプリ一覧から「よく行く店ナビ」を開く",
                14, MUTED, false));
        root.addView(setup);
    }

    // ------------------------------------------- verification settings

    private View settingsCard() {
        LinearLayout card = card();
        card.addView(text("実車検証の設定", 16, NAVY, true));
        card.addView(text("車載画面で店をタップしたときの受け渡し方式です。"
                + "目的地が入らなかったら、ここで方式を変えてその場で再試行できます。"
                + "スマホ側タップ（Yahoo!カーナビ直接起動）は変わりません。",
                14, MUTED, false));
        String current = Settings.handoffMethod(this);
        for (String method : Settings.HANDOFF_METHODS) {
            Button b = button((method.equals(current) ? "● " : "○ ")
                    + Settings.handoffLabel(method));
            b.setOnClickListener(v -> {
                Settings.setHandoffMethod(this, method);
                DiagLog.log(this, "phone", "handoff method set=" + method);
                Toast.makeText(this, "受け渡し方式を" + method + "にしました",
                        Toast.LENGTH_SHORT).show();
                refresh();
            });
            card.addView(b);
        }
        card.addView(text("車載画面「更新テスト」の変化のさせ方（10秒ごとに自動更新）:",
                14, MUTED, false));
        String probe = Settings.probeMode(this);
        for (String mode : new String[]{
                Settings.PROBE_DISTANCE, Settings.PROBE_ROLLUP}) {
            Button b = button((mode.equals(probe) ? "● " : "○ ")
                    + Settings.probeModeLabel(mode));
            b.setOnClickListener(v -> {
                Settings.setProbeMode(this, mode);
                DiagLog.log(this, "phone", "probe mode set=" + mode);
                Toast.makeText(this, "更新テスト: "
                        + Settings.probeModeLabel(mode), Toast.LENGTH_SHORT).show();
                refresh();
            });
            card.addView(b);
        }
        return card;
    }

    // ------------------------------------------------------- backup (SAF)

    private View backupCard() {
        LinearLayout card = card();
        card.addView(text("店データのバックアップ", 16, NAVY, true));
        card.addView(text("登録済みの店と検証設定をJSONファイルに書き出します。"
                + "アプリを入れ直す前に書き出しておくと、読み込みで戻せます。",
                14, MUTED, false));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button export = button("JSONに書き出す");
        export.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "favnavi-places.json");
            startActivityForResult(intent, REQ_EXPORT);
        });
        row.addView(export, weightParams());
        Button importButton = button("JSONから読み込む");
        importButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "application/json", "text/plain", "application/octet-stream"});
            startActivityForResult(intent, REQ_IMPORT);
        });
        row.addView(importButton, weightParams());
        card.addView(row);
        return card;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT) {
            exportPlaces(uri);
        } else if (requestCode == REQ_IMPORT) {
            importPlaces(uri);
        }
    }

    private void exportPlaces(Uri uri) {
        List<FavPlace> places = PlaceStore.load(this);
        String json = PlaceJson.export(places, Settings.handoffMethod(this),
                Settings.probeMode(this));
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) {
                throw new IOException("openOutputStream returned null");
            }
            out.write(json.getBytes(StandardCharsets.UTF_8));
            DiagLog.log(this, "phone", "export OK places=" + places.size()
                    + " " + Settings.summary(this));
            Toast.makeText(this, places.size() + "件を書き出しました",
                    Toast.LENGTH_SHORT).show();
        } catch (IOException | RuntimeException e) {
            DiagLog.log(this, "phone", "export FAILED exception="
                    + e.getClass().getSimpleName());
            Toast.makeText(this, "書き出しに失敗しました（"
                    + e.getClass().getSimpleName() + "）", Toast.LENGTH_LONG).show();
        }
        refresh();
    }

    private void importPlaces(Uri uri) {
        String text;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("openInputStream returned null");
            }
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
                if (buf.size() > 4 * 1024 * 1024) {
                    throw new IOException("file too large");
                }
            }
            text = buf.toString(StandardCharsets.UTF_8.name());
        } catch (IOException | RuntimeException e) {
            DiagLog.log(this, "phone", "import read FAILED exception="
                    + e.getClass().getSimpleName());
            Toast.makeText(this, "ファイルを読めませんでした（"
                    + e.getClass().getSimpleName() + "）", Toast.LENGTH_LONG).show();
            return;
        }
        PlaceJson.ImportResult result;
        try {
            result = PlaceJson.parse(text);
        } catch (IllegalArgumentException e) {
            DiagLog.log(this, "phone", "import parse FAILED " + e.getMessage());
            Toast.makeText(this, "読み込めません: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            return;
        }
        String message = result.places.size() + "件の店が入っています"
                + (result.skipped > 0
                        ? "（使えない" + result.skipped + "件は除きます）" : "")
                + "。どうしますか？";
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton("追加（同名は除く）",
                        (d, w) -> applyImport(result, false))
                .setNeutralButton("置き換え", (d, w) -> applyImport(result, true))
                .setNegativeButton("キャンセル", null)
                .show();
    }

    private void applyImport(PlaceJson.ImportResult result, boolean replace) {
        List<FavPlace> places = replace
                ? new ArrayList<>() : new ArrayList<>(PlaceStore.load(this));
        java.util.Set<String> names = new java.util.HashSet<>();
        for (FavPlace place : places) {
            names.add(place.name);
        }
        int added = 0;
        for (FavPlace place : result.places) {
            if (replace || names.add(place.name)) {
                places.add(place);
                added++;
            }
        }
        PlaceStore.save(this, places);
        if (result.handoffMethod != null) {
            Settings.setHandoffMethod(this, result.handoffMethod);
        }
        if (result.probeMode != null) {
            Settings.setProbeMode(this, result.probeMode);
        }
        DiagLog.log(this, "phone", "import OK mode=" + (replace ? "replace" : "merge")
                + " added=" + added + " skipped=" + result.skipped
                + " total=" + places.size() + " " + Settings.summary(this));
        Toast.makeText(this, added + "件を読み込みました（全" + places.size() + "件）",
                Toast.LENGTH_LONG).show();
        refresh();
    }

    // ---------------------------------------------------------- diag log

    private View diagCard() {
        LinearLayout card = card();
        card.addView(text("検証ログ", 16, NAVY, true));
        card.addView(text("検証のあと「レポートを送信」を押してください。"
                + "環境記録も自動で含まれます。", 14, MUTED, false));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button clear = button("ログを消去");
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage("検証ログをすべて消去しますか？")
                .setPositiveButton("消去", (d, w) -> {
                    DiagLog.clear(this);
                    refresh();
                })
                .setNegativeButton("キャンセル", null)
                .show());
        row2.addView(clear, weightParams());
        card.addView(row2);

        Button sendReport = button("レポートを送信");
        sendReport.setOnClickListener(v -> {
            DiagLog.snapshot(this, "report");
            String body = DiagLog.shareText(this);
            if (body.isEmpty()) {
                Toast.makeText(this, "ログはまだありません", Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(this, "送信中…", Toast.LENGTH_SHORT).show();
            new Thread(() -> ReportSender.send(this, "manual", body,
                    (ok, message) -> runOnUiThread(() ->
                            Toast.makeText(this, message, Toast.LENGTH_LONG).show())))
                    .start();
        });
        card.addView(sendReport);

        Button addSamples = button("検証用サンプル16件を追加");
        addSamples.setOnClickListener(v -> confirmAddSamples());
        card.addView(addSamples);
        Button deleteSamples = button("検証用サンプルを削除");
        deleteSamples.setOnClickListener(v -> confirmDeleteSamples());
        card.addView(deleteSamples);

        String tail = DiagLog.tail(this, 30);
        TextView logView = text(tail.isEmpty() ? "（ログはまだありません）" : tail,
                11, MUTED, false);
        logView.setTypeface(Typeface.MONOSPACE);
        card.addView(logView);
        return card;
    }

    private void shareLog() {
        String all = DiagLog.shareText(this);
        if (all.isEmpty()) {
            Toast.makeText(this, "ログはまだありません", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "よく行く店ナビ 検証ログ");
        send.putExtra(Intent.EXTRA_TEXT, all);
        startActivity(Intent.createChooser(send, "検証ログを共有"));
    }

    private void confirmAddSamples() {
        int existing = 0;
        for (FavPlace place : PlaceStore.load(this)) {
            if (place.name.startsWith("検証")) {
                existing++;
            }
        }
        String message = "カテゴリ「検証A」8件、「検証B」6件と、"
                + "長い店名・長いカテゴリ名の検証用2件（東京駅周辺）を追加します。"
                + "車載画面のカテゴリ一覧、ページング、切り捨て表示を一度に確認できます。";
        if (existing > 0) {
            message += "\nすでに検証用サンプルが" + existing
                    + "件あります。同名のものは追加しません。";
        }
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton("追加", (d, w) -> {
                    List<FavPlace> places = new ArrayList<>(PlaceStore.load(this));
                    java.util.Set<String> names = new java.util.HashSet<>();
                    for (FavPlace place : places) {
                        names.add(place.name);
                    }
                    int added = 0;
                    for (FavPlace sample : verificationSamples()) {
                        if (names.add(sample.name)) {
                            places.add(sample);
                            added++;
                        }
                    }
                    PlaceStore.save(this, places);
                    DiagLog.log(this, "phone", "verification samples added=" + added);
                    Toast.makeText(this, "検証用サンプルを" + added + "件追加しました",
                            Toast.LENGTH_SHORT).show();
                    refresh();
                })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    private void confirmDeleteSamples() {
        int count = 0;
        for (FavPlace place : PlaceStore.load(this)) {
            if (place.name.startsWith("検証")) {
                count++;
            }
        }
        if (count == 0) {
            Toast.makeText(this, "検証用サンプルはありません", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage("名前が「検証」で始まる" + count + "件を削除しますか？")
                .setPositiveButton("削除", (d, w) -> {
                    List<FavPlace> kept = new ArrayList<>();
                    for (FavPlace place : PlaceStore.load(this)) {
                        if (!place.name.startsWith("検証")) {
                            kept.add(place);
                        }
                    }
                    PlaceStore.save(this, kept);
                    DiagLog.log(this, "phone", "verification samples deleted");
                    refresh();
                })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    /**
     * 16 dummy places around Tokyo Station: 検証A x8, 検証B x6, plus a
     * long-name/long-category pair for truncation checks. All names start
     * with 検証 so the bulk delete covers them.
     */
    private static List<FavPlace> verificationSamples() {
        List<FavPlace> samples = new ArrayList<>();
        double baseLat = 35.6815038;
        double baseLon = 139.766874;
        for (int i = 1; i <= 8; i++) {
            samples.add(new FavPlace(String.format(Locale.US, "検証A-%02d", i),
                    "東京駅周辺（検証用）", "検証A",
                    baseLat + i * 0.002, baseLon + i * 0.002));
        }
        for (int i = 1; i <= 6; i++) {
            samples.add(new FavPlace(String.format(Locale.US, "検証B-%02d", i),
                    "東京駅周辺（検証用）", "検証B",
                    baseLat - i * 0.002, baseLon - i * 0.002));
        }
        samples.add(new FavPlace(
                "検証ロングネーム：とても長い店名が車載画面でどこまで表示されて"
                        + "どこから切り捨てられるかを確認するためのサンプル店舗（本店）",
                "東京都千代田区丸の内一丁目9番1号 東京駅構内 地下1階 グランスタ東京内"
                        + "（住所も長くした場合の表示確認用）",
                "検証カテゴリ名がとても長い場合の表示確認用カテゴリ",
                baseLat + 0.004, baseLon - 0.004));
        samples.add(new FavPlace(
                "検証ロングネーム2：ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
                        + "abcdefghijklmnopqrstuvwxyz（英数字が長い場合）",
                "Tokyo Station, Marunouchi, Chiyoda-ku, Tokyo, Japan"
                        + " (long address truncation check)",
                "検証カテゴリ名がとても長い場合の表示確認用カテゴリ",
                baseLat - 0.004, baseLon + 0.004));
        return samples;
    }

    private View placeCard(List<FavPlace> places, int index) {
        FavPlace place = places.get(index);
        LinearLayout card = card();
        card.addView(text(place.name, 17, NAVY, true));
        if (!place.address.isEmpty()) {
            card.addView(text(place.address, 14, MUTED, false));
        }
        card.addView(text(String.format(Locale.US, "%.6f, %.6f", place.lat, place.lon),
                12, MUTED, false));
        card.addView(text("カテゴリ: " + place.displayCategory(), 13, MUTED, false));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button open = button("Yahoo!カーナビで開く");
        open.setOnClickListener(v -> {
            String error = NaviLauncher.launch(this, place, "スマホ");
            Toast.makeText(this, error != null ? error
                    : "Yahoo!カーナビを開きます", Toast.LENGTH_SHORT).show();
            refresh();
        });
        row.addView(open, weightParams());
        if (index > 0) {
            Button up = button("↑");
            up.setOnClickListener(v -> {
                List<FavPlace> copy = new ArrayList<>(places);
                copy.set(index, copy.set(index - 1, copy.get(index)));
                PlaceStore.save(this, copy);
                refresh();
            });
            row.addView(up);
        }
        Button delete = button("削除");
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage("「" + place.name + "」を削除しますか？")
                .setPositiveButton("削除", (d, w) -> {
                    List<FavPlace> copy = new ArrayList<>(places);
                    copy.remove(index);
                    PlaceStore.save(this, copy);
                    refresh();
                })
                .setNegativeButton("キャンセル", null)
                .show());
        row.addView(delete);
        card.addView(row);
        Button changeCategory = button("カテゴリ変更");
        changeCategory.setOnClickListener(v -> changeCategory(places, index));
        card.addView(changeCategory);
        return card;
    }

    private void changeCategory(List<FavPlace> places, int index) {
        FavPlace place = places.get(index);
        AutoCompleteTextView field = new AutoCompleteTextView(this);
        field.setHint("カテゴリ名（空欄で未分類）");
        field.setThreshold(0);
        field.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line,
                new ArrayList<>(PlaceStore.categories(places).keySet())));
        field.setText(place.category);
        field.setSelection(field.getText().length());
        int pad = dp(20);
        field.setPadding(pad, dp(12), pad, dp(12));
        new AlertDialog.Builder(this)
                .setTitle("「" + place.name + "」のカテゴリ")
                .setView(field)
                .setPositiveButton("保存", (d, w) -> {
                    List<FavPlace> copy = new ArrayList<>(places);
                    copy.set(index, place.withCategory(
                            field.getText().toString()));
                    PlaceStore.save(this, copy);
                    refresh();
                })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    private String enteredCategory() {
        return categoryInput != null
                ? categoryInput.getText().toString().trim() : "";
    }

    // ------------------------------------------------------------ register

    private void handleShareIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (!Intent.ACTION_SEND.equals(action)
                && !Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            return;
        }
        // Maps may put the text in EXTRA_TEXT as a CharSequence, the
        // place name in EXTRA_SUBJECT, or (rarely) only in ClipData.
        CharSequence textCs = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String shared = textCs != null ? textCs.toString() : null;
        CharSequence subjectCs = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
        String subject = subjectCs != null ? subjectCs.toString().trim() : "";
        if ((shared == null || shared.trim().isEmpty())
                && intent.getClipData() != null
                && intent.getClipData().getItemCount() > 0) {
            CharSequence clip = intent.getClipData().getItemAt(0)
                    .coerceToText(this);
            if (clip != null) {
                shared = clip.toString();
            }
        }
        DiagLog.log(this, "phone", "share received: action=" + action
                + " type=" + intent.getType()
                + " chars=" + (shared != null ? shared.length() : -1)
                + " hasSubject=" + !subject.isEmpty());
        if (shared == null || shared.trim().isEmpty()) {
            if (!subject.isEmpty()) {
                nameInput.setText(subject);
                searchInput.setText(subject);
                Toast.makeText(this, "共有を受け取りました。候補を検索します",
                        Toast.LENGTH_SHORT).show();
                searchCandidates(subject);
            } else {
                Toast.makeText(this, "共有された内容が空でした。"
                        + "Googleマップで店を開いて、もう一度「共有」してください",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        String url = CoordParser.extractUrl(shared);
        String guessed = CoordParser.guessName(shared);
        if (guessed.isEmpty()) {
            guessed = subject;
        }
        DiagLog.log(this, "phone", "share parsed: hasUrl=" + (url != null)
                + " shortUrl=" + ShortUrlResolver.isShortMapsUrl(url)
                + " hasName=" + !guessed.isEmpty());
        if (ShortUrlResolver.isShortMapsUrl(url)) {
            resolveShortUrl(url, guessed);
            return;
        }
        double[] coords = CoordParser.parse(shared);
        if (coords != null) {
            pasteInput.setText(url != null ? url : shared.trim());
            String name = !guessed.isEmpty() ? guessed
                    : CoordParser.placeNameFromUrl(url);
            if (!name.isEmpty()) {
                nameInput.setText(name);
            }
            confirmRegister(name, "", coords);
            return;
        }
        // No coordinates: a Maps /place/ URL still carries name+address.
        String[] parts = CoordParser.splitPlaceSegment(
                CoordParser.placeSegmentFromUrl(url));
        String query = !parts[2].isEmpty() ? parts[2] : guessed;
        String name = !guessed.isEmpty() ? guessed : parts[0];
        if (!query.isEmpty()) {
            if (!name.isEmpty()) {
                nameInput.setText(name);
            }
            searchInput.setText(query);
            Toast.makeText(this, "共有を受け取りました。候補を検索します",
                    Toast.LENGTH_SHORT).show();
            searchCandidates(query);
        } else {
            pasteInput.setText(shared.trim());
            Toast.makeText(this, "共有内容から店名も場所も読み取れませんでした。"
                    + "貼り付け欄に入れたので、店名を入力して検索してください",
                    Toast.LENGTH_LONG).show();
        }
    }

    /** Visible confirmation so a share never looks like a no-op. */
    private void confirmRegister(String name, String address, double[] coords) {
        String displayName = name != null && !name.isEmpty() ? name : "目的地";
        String message = displayName
                + (address != null && !address.isEmpty() ? "\n" + address : "")
                + String.format(Locale.US, "\n%.6f, %.6f", coords[0], coords[1])
                + "\n\nこの店を登録しますか？（カテゴリは入力欄の値を使います）";
        new AlertDialog.Builder(this)
                .setTitle("共有を受け取りました")
                .setMessage(message)
                .setPositiveButton("登録する", (d, w) -> addPlace(new FavPlace(
                        displayName, address != null ? address : "",
                        enteredCategory(), coords[0], coords[1])))
                .setNegativeButton("入力欄で確認", (d, w) -> Toast.makeText(this,
                        "表示名とカテゴリを確認して、"
                                + "「貼り付けたURL・座標から登録」を押してください",
                        Toast.LENGTH_LONG).show())
                .show();
    }

    /** Follows a maps.app.goo.gl redirect and fills name/coords from it. */
    private void resolveShortUrl(String url, String fallbackName) {
        Toast.makeText(this, "短縮URLを解決中…", Toast.LENGTH_SHORT).show();
        pasteInput.setText(url);
        new Thread(() -> {
            String finalUrl = null;
            String error = null;
            try {
                finalUrl = ShortUrlResolver.resolve(url);
            } catch (Exception e) {
                error = e.getClass().getSimpleName();
            }
            String resolved = finalUrl;
            String failure = error;
            runOnUiThread(() -> {
                if (resolved == null) {
                    DiagLog.log(this, "phone",
                            "short url resolve FAILED " + failure
                                    + " fallbackName="
                                    + (fallbackName != null
                                            && !fallbackName.isEmpty()));
                    if (fallbackName != null && !fallbackName.isEmpty()) {
                        nameInput.setText(fallbackName);
                        searchInput.setText(fallbackName);
                        Toast.makeText(this, "短縮URLを解決できませんでした（"
                                + failure + "）。店名で候補を検索します",
                                Toast.LENGTH_LONG).show();
                        searchCandidates(fallbackName);
                    } else {
                        Toast.makeText(this, "短縮URLを解決できませんでした（"
                                + failure + "）。通信状態を確認するか、"
                                + "店名を入力して検索してください",
                                Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                double[] coords = CoordParser.parse(resolved);
                // Resolved Maps URLs carry no coordinates; the /place/
                // segment is "〒postal address name". Split it so the
                // display name is just the shop and the search query
                // keeps the address for an accurate geocode.
                String[] parts = CoordParser.splitPlaceSegment(
                        CoordParser.placeSegmentFromUrl(resolved));
                String name = fallbackName != null && !fallbackName.isEmpty()
                        ? fallbackName : parts[0];
                String query = !parts[2].isEmpty() ? parts[2] : name;
                DiagLog.log(this, "phone", "short url resolved coords="
                        + (coords != null) + " name=" + !name.isEmpty()
                        + " address=" + !parts[1].isEmpty());
                pasteInput.setText(resolved);
                if (!name.isEmpty()) {
                    nameInput.setText(name);
                }
                if (coords != null) {
                    confirmRegister(name, parts[1], coords);
                } else if (!query.isEmpty()) {
                    searchInput.setText(query);
                    Toast.makeText(this, "場所を読み取りました。候補を検索します",
                            Toast.LENGTH_SHORT).show();
                    searchCandidates(query);
                } else {
                    Toast.makeText(this, "リンク先から場所を読み取れませんでした。"
                            + "店名を入力して検索してください",
                            Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void searchCandidates() {
        String query = searchInput.getText().toString().trim();
        if (query.isEmpty()) {
            query = nameInput.getText().toString().trim();
        }
        searchCandidates(query);
    }

    private void searchCandidates(String query) {
        if (query.isEmpty()) {
            Toast.makeText(this, "店名か住所を入力してください", Toast.LENGTH_SHORT).show();
            return;
        }
        // Coordinates typed/pasted into the search field are already an
        // answer; do not throw them away by searching for them as text.
        double[] coords = CoordParser.parse(query);
        if (coords != null) {
            String name = nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                name = CoordParser.placeNameFromUrl(query);
            }
            confirmRegister(name, "", coords);
            return;
        }
        String q = query;
        Toast.makeText(this, "検索中…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            List<PlaceSearch.Candidate> found = new ArrayList<>();
            if (Geocoder.isPresent()) {
                try {
                    List<Address> results = new Geocoder(this, Locale.JAPAN)
                            .getFromLocationName(q, 8);
                    if (results != null) {
                        for (Address a : results) {
                            found.add(toCandidate(q, a));
                        }
                    }
                } catch (IOException ignored) {
                    // Fall through to the shop-name search below.
                }
            }
            // Geocoder is address-oriented and often misses shop names
            // (e.g. shopping-center names); fall back to OpenStreetMap search.
            boolean osmUsed = false;
            if (found.isEmpty()) {
                found = PlaceSearch.searchNominatim(q);
                osmUsed = !found.isEmpty();
            }
            List<PlaceSearch.Candidate> candidates = found;
            boolean osm = osmUsed;
            runOnUiThread(() -> showCandidates(q, candidates, osm));
        }).start();
    }

    private PlaceSearch.Candidate toCandidate(String query, Address a) {
        String feature = a.getFeatureName();
        // Geocoder often returns a house-number fragment (e.g. "38")
        // as the feature name; that is not a shop name. Fall back to
        // the query so the candidate reads as the place searched for,
        // with the full address underneath to tell candidates apart.
        boolean fragment = feature == null || feature.trim().isEmpty()
                || feature.trim().matches("[0-9０-９\\-−ー]+")
                || feature.trim().length() <= 2;
        String line = a.getAddressLine(0);
        return new PlaceSearch.Candidate(fragment ? query : feature,
                line != null ? line : "",
                a.getLatitude(), a.getLongitude(), false);
    }

    private void showCandidates(String query,
                                List<PlaceSearch.Candidate> results,
                                boolean fromOsm) {
        if (results == null || results.isEmpty()) {
            searchFailedFallback(query);
            return;
        }
        String[] labels = new String[results.size()];
        for (int i = 0; i < results.size(); i++) {
            PlaceSearch.Candidate c = results.get(i);
            StringBuilder sb = new StringBuilder(
                    c.name.isEmpty() ? query : c.name);
            if (!c.address.isEmpty() && !c.address.equals(c.name)) {
                sb.append("\n").append(c.address);
            }
            labels[i] = sb.toString();
        }
        new AlertDialog.Builder(this)
                .setTitle(fromOsm
                        ? "候補を選んで登録（" + PlaceSearch.ATTRIBUTION + "）"
                        : "候補を選んで登録")
                .setItems(labels, (d, which) -> {
                    PlaceSearch.Candidate c = results.get(which);
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) {
                        name = c.name.isEmpty() ? query : c.name;
                    }
                    addPlace(new FavPlace(name, c.address,
                            enteredCategory(), c.lat, c.lon));
                })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    /**
     * Search found nothing. If coordinates are already at hand (paste
     * field) or the shop is already registered, use that instead of
     * discarding what we know.
     */
    private void searchFailedFallback(String query) {
        DiagLog.log(this, "phone", "search no candidates queryLen="
                + query.length());
        double[] coords = CoordParser.parse(
                pasteInput.getText().toString().trim());
        if (coords != null) {
            String entered = nameInput.getText().toString().trim();
            String name = entered.isEmpty() ? query : entered;
            new AlertDialog.Builder(this)
                    .setTitle("検索では見つかりませんでした")
                    .setMessage("貼り付け欄の座標を使って登録できます。\n\n"
                            + name + String.format(Locale.US,
                                    "\n%.6f, %.6f", coords[0], coords[1]))
                    .setPositiveButton("この座標で登録", (d, w) ->
                            addPlace(new FavPlace(name, "",
                                    enteredCategory(), coords[0], coords[1])))
                    .setNegativeButton("キャンセル", null)
                    .show();
            return;
        }
        for (FavPlace place : PlaceStore.load(this)) {
            if (place.name.equals(query)
                    || place.name.equals(
                            nameInput.getText().toString().trim())) {
                new AlertDialog.Builder(this)
                        .setTitle("検索では見つかりませんでした")
                        .setMessage("「" + place.name + "」はすでに登録済みです"
                                + String.format(Locale.US,
                                        "（%.6f, %.6f）。",
                                        place.lat, place.lon)
                                + "そのまま使えます。")
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }
        }
        Toast.makeText(this, "候補が見つかりませんでした。住所を足して"
                + "もう一度検索するか、URL・座標を貼り付けてください",
                Toast.LENGTH_LONG).show();
    }

    private void registerFromPaste() {
        String pasted = pasteInput.getText().toString().trim();
        double[] coords = CoordParser.parse(pasted);
        if (coords == null) {
            String url = CoordParser.extractUrl(pasted);
            if (ShortUrlResolver.isShortMapsUrl(url)) {
                resolveShortUrl(url, CoordParser.guessName(pasted));
            } else if (!CoordParser.placeSegmentFromUrl(url).isEmpty()) {
                String[] parts = CoordParser.splitPlaceSegment(
                        CoordParser.placeSegmentFromUrl(url));
                String name = nameInput.getText().toString().trim();
                if (name.isEmpty()) {
                    name = parts[0];
                }
                if (!name.isEmpty()) {
                    nameInput.setText(name);
                }
                searchInput.setText(parts[2]);
                DiagLog.log(this, "phone", "paste maps place url -> search");
                Toast.makeText(this, "URLから店名・住所を読み取りました。"
                        + "候補を検索します", Toast.LENGTH_SHORT).show();
                searchCandidates(parts[2]);
            } else {
                Toast.makeText(this, "座標が見つかりません。"
                        + "GoogleマップのURLか「緯度, 経度」を貼り付けるか、"
                        + "店名で検索してください",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        String name = nameInput.getText().toString().trim();
        if (name.isEmpty()) {
            name = CoordParser.placeNameFromUrl(pasted);
        }
        if (name.isEmpty()) {
            name = CoordParser.guessName(pasted);
        }
        if (name.isEmpty()) {
            name = "目的地";
        }
        addPlace(new FavPlace(name, "", enteredCategory(), coords[0], coords[1]));
    }

    private void addPlace(FavPlace place) {
        addPlace(place, false);
    }

    private void addPlace(FavPlace place, boolean force) {
        List<FavPlace> places = new ArrayList<>(PlaceStore.load(this));
        if (!force) {
            FavPlace duplicate = PlaceSearch.findDuplicate(
                    places, place.name, place.lat, place.lon);
            if (duplicate != null) {
                new AlertDialog.Builder(this)
                        .setTitle("すでに登録済みかもしれません")
                        .setMessage("「" + duplicate.name + "」"
                                + String.format(Locale.US,
                                        "（%.6f, %.6f）",
                                        duplicate.lat, duplicate.lon)
                                + "と同名か、100m以内の場所です。"
                                + "それでも登録しますか？")
                        .setPositiveButton("それでも登録",
                                (d, w) -> addPlace(place, true))
                        .setNegativeButton("キャンセル", null)
                        .show();
                return;
            }
        }
        places.add(place);
        PlaceStore.save(this, places);
        Toast.makeText(this, "登録しました: " + place.name, Toast.LENGTH_SHORT).show();
        nameInput.setText("");
        searchInput.setText("");
        pasteInput.setText("");
        refresh();
    }

    // -------------------------------------------------------------- helpers

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refresh();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView sectionLabel(String value) {
        TextView tv = text(value, 15, NAVY, true);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) tv.getLayoutParams();
        lp.topMargin = dp(14);
        return tv;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setStroke(dp(1), BORDER);
        bg.setCornerRadius(dp(12));
        card.setBackground(bg);
        int pad = dp(14);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }

    private EditText input(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setTextSize(15);
        et.setSingleLine(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        et.setLayoutParams(lp);
        return et;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        lp.topMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout.LayoutParams weightParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(8);
        lp.topMargin = dp(4);
        return lp;
    }
}

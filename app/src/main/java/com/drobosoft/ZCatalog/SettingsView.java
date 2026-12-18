package com.drobosoft.ZCatalog;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

final class SettingsView {

    static void renderSettings(MainActivity a, LinearLayout body) {
        body.addView(UiKit.sectionTitle(a, "Server a dostupnost"));
        LinearLayout g1 = UiKit.cardGroup(a);
        g1.addView(UiKit.secondaryText(a, "Změna serveru vyžaduje potvrzení a nové přihlášení.", 13));
        EditText server = UiKit.field(a, g1, "např. z-library.sk", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        server.setText(a.host);
        server.setImeOptions(EditorInfo.IME_ACTION_DONE);

        TextView serverInfo = UiKit.text(a, "", 14);
        Runnable submitServer = () -> {
            a.hideKeyboard();
            String candidate;
            try { candidate = Api.origin(server.getText().toString()); }
            catch (Exception e) { serverInfo.setText("Zadej platnou HTTPS doménu bez cesty."); return; }
            a.confirmServer(candidate, serverInfo);
        };
        server.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) { submitServer.run(); return true; }
            return false;
        });

        UiKit.button(a, g1, "Ověřit a nastavit adresu", true, submitServer);
        g1.addView(serverInfo);

        Button altBtn = UiKit.button(a, g1, "Zkontrolovat server a najít alternativy", false, () -> {});
        altBtn.setOnClickListener(v -> a.checkServer(true, altBtn));

        UiKit.toggleRow(a, g1, "Automaticky kontrolovat dostupnost (5 min)", a.autoCheck, on -> {
            a.autoCheck = on;
            a.prefs.edit().putBoolean("auto", on).apply();
            if (on && !a.host.isEmpty()) a.checkServer(false, null);
        });
        body.addView(g1, UiKit.gap(a));

        body.addView(UiKit.sectionTitle(a, "Stahování a názvy souborů"));
        LinearLayout g2 = UiKit.cardGroup(a);
        Uri validTree = a.validDownloadTree();
        g2.addView(UiKit.secondaryText(a, "Výchozí složka: " + (validTree != null ? a.readableTreeName(validTree) : "Nevybrána (dotaz při uložení)"), 13));

        LinearLayout dirRow = UiKit.row(a);
        Button pickDir = new Button(a);
        pickDir.setText(validTree != null ? "Změnit složku" : "Vybrat výchozí složku");
        pickDir.setAllCaps(false);
        pickDir.setTextSize(14);
        pickDir.setMinWidth(0);
        UiKit.flat(a, pickDir, true, false);
        pickDir.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try { a.startActivityForResult(intent, MainActivity.PICK_DOWNLOAD_DIR); }
            catch (android.content.ActivityNotFoundException e) { a.message("Systémový výběr složky není dostupný."); }
        });
        LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(0, -2, 1);
        if (validTree != null) pickLp.rightMargin = UiKit.dp(a, 6);
        dirRow.addView(pickDir, pickLp);

        if (validTree != null) {
            Button clearDir = new Button(a);
            clearDir.setText("Zrušit");
            clearDir.setAllCaps(false);
            clearDir.setTextSize(14);
            clearDir.setMinWidth(0);
            UiKit.flat(a, clearDir, true, false);
            clearDir.setOnClickListener(v -> {
                try {
                    a.getContentResolver().releasePersistableUriPermission(validTree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (Exception ignored) { }
                a.downloadTreeUri = "";
                a.prefs.edit().remove("download_tree_uri").apply();
                a.settings();
            });
            dirRow.addView(clearDir, new LinearLayout.LayoutParams(-2, -2));
        }
        g2.addView(dirRow, UiKit.gap(a));

        UiKit.toggleRow(a, g2, "Třídit stažené knihy do složek podle autora", a.authorFolders, on -> {
            a.authorFolders = on;
            a.prefs.edit().putBoolean("author_folders", on).apply();
        });

        g2.addView(UiKit.secondaryText(a, "Formát názvu ({title}, {author}, {authors}, {author_first}, {author_last}, {sources}):", 12));
        EditText fmt = UiKit.field(a, g2, "{author_last}, {author_first} - {title}", InputType.TYPE_CLASS_TEXT);
        fmt.setText(a.nameFormat);
        TextView preview = UiKit.text(a, "", 13);
        preview.setBackground(UiKit.shape(a, Color.WHITE, 1f, 6));
        preview.setPadding(UiKit.dp(a, 8), UiKit.dp(a, 6), UiKit.dp(a, 8), UiKit.dp(a, 6));
        g2.addView(preview, UiKit.gap(a));
        Runnable refresh = () -> preview.setText("Vzor: " + FileNames.SAMPLE + "\n→ " + FileNames.reformat(FileNames.SAMPLE, a.nameFormat));
        fmt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence c, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable e) {
                a.nameFormat = e.toString().trim().isEmpty() ? FileNames.DEFAULT : e.toString();
                a.prefs.edit().putString("namefmt", a.nameFormat).apply();
                refresh.run();
            }
        });
        refresh.run();

        UiKit.button(a, g2, "Vybrat z předvoleb formátu", false, () -> {
            String[] names = new String[FileNames.PRESETS.length];
            for (int i = 0; i < names.length; i++) names[i] = FileNames.PRESETS[i][0];
            new AlertDialog.Builder(a).setTitle("Formát názvu souboru")
                    .setItems(names, (d, i) -> fmt.setText(FileNames.PRESETS[i][1]))
                    .setNegativeButton("Zrušit", null).show();
        });
        body.addView(g2, UiKit.gap(a));

        body.addView(UiKit.sectionTitle(a, "Zobrazení a cache"));
        LinearLayout g3 = UiKit.cardGroup(a);
        UiKit.toggleRow(a, g3, "Zobrazovat obálky (šedotón)", a.showCovers, on -> {
            a.showCovers = on;
            a.prefs.edit().putBoolean("covers", on).apply();
            a.results.clear();
            a.resultKey = "";
        });

        TextView cacheInfo = UiKit.secondaryText(a, "Velikost cache obálek: " + (a.covers.size() / 1024) + " KB", 13);
        g3.addView(cacheInfo);
        UiKit.button(a, g3, "Vymazat cache obálek a detailů", false, () -> {
            a.covers.evictAll();
            a.detailCache.evictAll();
            cacheInfo.setText("Cache obálek a detailů byla vymazána (0 KB).");
        });
        body.addView(g3, UiKit.gap(a));

        body.addView(UiKit.sectionTitle(a, "Účet a aplikace"));
        LinearLayout g4 = UiKit.cardGroup(a);
        g4.addView(UiKit.secondaryText(a, a.session == null ? "Nejsi přihlášený." : "Přihlášená relace ID: " + a.session.id + (a.quotaText.isEmpty() ? "" : "\n" + a.quotaText), 13));
        UiKit.button(a, g4, a.session == null ? "Přihlásit se" : "Odhlásit se a smazat relaci", a.session == null, () -> {
            if (a.session == null) a.login(); else a.logout();
        });
        UiKit.button(a, g4, "O aplikaci", false, a::about);
        body.addView(g4, UiKit.gap(a));
    }

    static void renderAbout(MainActivity a, LinearLayout body) {
        String ver = "0.1.0";
        try {
            PackageInfo pi = a.getPackageManager().getPackageInfo(a.getPackageName(), 0);
            if (pi.versionName != null) ver = pi.versionName;
        } catch (Exception ignored) { }

        UiKit.button(a, body, "← Zpět do Nastavení", false, a::settings);

        body.addView(UiKit.sectionTitle(a, "ZCatalog"));
        LinearLayout g1 = UiKit.cardGroup(a);
        g1.addView(UiKit.text(a, "Verze: " + ver + "\nMinimální Android: 8.0 (API 26)\nOptimalizováno pro e-ink displeje (čistý kontrast, bez animací).", 14));
        body.addView(g1);

        body.addView(UiKit.sectionTitle(a, "Aktuální stav"));
        LinearLayout g2 = UiKit.cardGroup(a);
        Uri validTree = a.validDownloadTree();
        g2.addView(UiKit.text(a, "Server: " + (a.host.isEmpty() ? "Nenastaven" : a.host)
                + "\nStav API: " + a.health
                + (a.quotaText.isEmpty() ? "" : "\n" + a.quotaText)
                + "\nCache obálek: " + (a.covers.size() / 1024) + " KB"
                + "\nVýchozí složka: " + (validTree != null ? a.readableTreeName(validTree) : "Dotaz při uložení"), 14));
        body.addView(g2);

        body.addView(UiKit.sectionTitle(a, "Soukromí a zabezpečení"));
        LinearLayout g3 = UiKit.cardGroup(a);
        g3.addView(UiKit.text(a, "• Heslo se neukládá; klíč relace je šifrován pomocí AES-256-GCM v Android Keystore."
                + "\n• Komunikace probíhá výhradně přes HTTPS bez sledování přesměrování na cizí domény."
                + "\n• Aplikace neobsahuje žádné reklamy ani telemetrii a blokuje snímání obrazovky (FLAG_SECURE).", 14));
        body.addView(g3);

        body.addView(UiKit.sectionTitle(a, "Licence a zdroje"));
        LinearLayout g4 = UiKit.cardGroup(a);
        g4.addView(UiKit.text(a, "Licence: GNU Affero General Public License v3.0 (AGPL-3.0)."
                + "\nSíťová vrstva a seznam zrcadel vycházejí z open-source pluginu ZlibraryKO/zlibrary.koplugin pro KOReader.", 14));
        body.addView(g4);
    }
}

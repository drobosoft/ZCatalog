package com.drobosoft.ZCatalog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Html;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Locale;
import java.util.StringJoiner;

final class BookRenderer {
    interface CoverLoader { void load(ImageView iv, String url, int px); }
    interface MetaClickListener { void onSearchMeta(String query); }

    static String cleanMeta(String v) {
        String s = v == null ? "" : v.trim();
        return s.isEmpty() || "0".equals(s) || "null".equalsIgnoreCase(s) ? "" : s;
    }

    static boolean needsEnrichment(JSONObject b) {
        return cleanMeta(Api.val(b, "extension")).isEmpty()
                || cleanMeta(Api.val(b, "filesizeString")).isEmpty()
                || cleanMeta(Api.val(b, "year")).isEmpty();
    }

    static void mergeBookFields(JSONObject target, JSONObject source) {
        for (String k : new String[]{"year", "publisher", "language", "extension", "filesizeString", "pages", "isbn", "description", "readOnlineUrl", "readOnlineAvailable", "href"}) {
            if (cleanMeta(Api.val(target, k)).isEmpty() && !cleanMeta(Api.val(source, k)).isEmpty()) {
                try { target.put(k, Api.val(source, k)); } catch (JSONException ignored) { }
            }
        }
    }

    static View bookGridCard(Context c, JSONObject b, int coverPx, int heightPx, CoverLoader loader, Runnable open) {
        LinearLayout card = UiKit.column(c);
        card.setGravity(Gravity.CENTER);
        card.setClickable(true);
        card.setFocusable(true);
        card.setBackground(UiKit.shape(c, Color.WHITE, 1f, 4));
        card.setPadding(UiKit.dp(c, 2), UiKit.dp(c, 2), UiKit.dp(c, 2), UiKit.dp(c, 2));
        card.setOnClickListener(v -> open.run());

        String coverUrl = Api.val(b, "cover");
        if (!coverUrl.isEmpty()) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setContentDescription(cleanMeta(Api.val(b, "title")));
            card.addView(iv, new LinearLayout.LayoutParams(-1, heightPx));
            loader.load(iv, coverUrl, coverPx);
        } else {
            LinearLayout ph = UiKit.column(c);
            ph.setGravity(Gravity.CENTER);
            ph.setPadding(UiKit.dp(c, 6), UiKit.dp(c, 6), UiKit.dp(c, 6), UiKit.dp(c, 6));
            String titleText = cleanMeta(Api.val(b, "title"));
            TextView t = new TextView(c);
            t.setText(titleText.isEmpty() ? "Untitled" : titleText);
            t.setTextSize(12);
            t.setTypeface(null, Typeface.BOLD);
            t.setTextColor(Color.BLACK);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(4);
            t.setEllipsize(TextUtils.TruncateAt.END);
            ph.addView(t);

            String authorText = cleanMeta(Api.val(b, "author"));
            if (!authorText.isEmpty()) {
                TextView a = new TextView(c);
                a.setText(authorText);
                a.setTextSize(10);
                a.setTextColor(UiKit.SECONDARY_TEXT);
                a.setGravity(Gravity.CENTER);
                a.setMaxLines(2);
                a.setEllipsize(TextUtils.TruncateAt.END);
                a.setPadding(0, UiKit.dp(c, 4), 0, 0);
                ph.addView(a);
            }
            card.addView(ph, new LinearLayout.LayoutParams(-1, heightPx));
        }
        return card;
    }

    static View bookRow(Context c, JSONObject b, LinearLayout col, boolean showCovers, CoverLoader loader, Runnable open) {
        LinearLayout r = UiKit.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(UiKit.dp(c, 10), UiKit.dp(c, 10), UiKit.dp(c, 10), UiKit.dp(c, 10));
        UiKit.styleInteractive(c, r, false, false, 1f, 6);
        r.setClickable(true);
        r.setOnClickListener(v -> open.run());

        String extText = cleanMeta(Api.val(b, "extension")).toUpperCase(Locale.ROOT);
        if (showCovers) {
            String coverUrl = Api.val(b, "cover");
            if (!coverUrl.isEmpty()) {
                ImageView iv = new ImageView(c);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setBackground(UiKit.shape(c, Color.WHITE, 1f, 4));
                iv.setPadding(UiKit.dp(c, 2), UiKit.dp(c, 2), UiKit.dp(c, 2), UiKit.dp(c, 2));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(UiKit.dp(c, 54), UiKit.dp(c, 80));
                p.rightMargin = UiKit.dp(c, 10);
                r.addView(iv, p);
                loader.load(iv, coverUrl, UiKit.dp(c, 54));
            } else {
                TextView ph = new TextView(c);
                ph.setText(extText.isEmpty() ? "BOOK" : extText);
                ph.setTextSize(11);
                ph.setTypeface(null, Typeface.BOLD);
                ph.setTextColor(Color.BLACK);
                ph.setGravity(Gravity.CENTER);
                ph.setBackground(UiKit.shape(c, Color.WHITE, 1f, 4));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(UiKit.dp(c, 54), UiKit.dp(c, 80));
                p.rightMargin = UiKit.dp(c, 10);
                r.addView(ph, p);
            }
        }

        populateRowDetails(c, col, b);
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

        TextView chevron = new TextView(c);
        chevron.setText("›");
        chevron.setTextSize(22);
        chevron.setTypeface(null, Typeface.BOLD);
        chevron.setTextColor(Color.BLACK);
        chevron.setPadding(UiKit.dp(c, 8), 0, UiKit.dp(c, 2), 0);
        r.addView(chevron);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = UiKit.dp(c, 8);
        r.setLayoutParams(lp);
        return r;
    }

    static void populateRowDetails(Context c, LinearLayout col, JSONObject b) {
        col.removeAllViews();
        String titleText = cleanMeta(Api.val(b, "title"));
        TextView title = new TextView(c);
        title.setText(titleText.isEmpty() ? "Untitled" : titleText);
        title.setTextSize(15);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.BLACK);
        col.addView(title);

        String authorText = cleanMeta(Api.val(b, "author"));
        if (!authorText.isEmpty()) {
            TextView author = new TextView(c);
            author.setText(authorText);
            author.setTextSize(13);
            author.setTextColor(UiKit.SECONDARY_TEXT);
            author.setPadding(0, UiKit.dp(c, 2), 0, UiKit.dp(c, 2));
            col.addView(author);
        }

        String yearText = cleanMeta(Api.val(b, "year"));
        String publisherText = cleanMeta(Api.val(b, "publisher"));
        String langText = cleanMeta(Api.val(b, "language"));
        StringJoiner meta = new StringJoiner(" · ");
        if (!yearText.isEmpty()) meta.add(yearText);
        if (!publisherText.isEmpty()) meta.add(publisherText);
        if (!langText.isEmpty()) meta.add(langText.substring(0, 1).toUpperCase(Locale.ROOT) + langText.substring(1));
        if (meta.length() > 0) {
            TextView metaTv = new TextView(c);
            metaTv.setText(meta.toString());
            metaTv.setTextSize(12);
            metaTv.setTextColor(UiKit.SECONDARY_TEXT);
            metaTv.setPadding(0, UiKit.dp(c, 1), 0, UiKit.dp(c, 3));
            col.addView(metaTv);
        }

        String extText = cleanMeta(Api.val(b, "extension")).toUpperCase(Locale.ROOT);
        String sizeText = cleanMeta(Api.val(b, "filesizeString"));
        StringJoiner tech = new StringJoiner(" · ");
        if (!extText.isEmpty()) tech.add(extText);
        if (!sizeText.isEmpty()) tech.add(sizeText);
        if (tech.length() > 0) {
            TextView badge = UiKit.badge(c, tech.toString());
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.topMargin = UiKit.dp(c, 2);
            col.addView(badge, bp);
        }
    }

    static void fillDetail(Context c, LinearLayout fields, JSONObject b, boolean showCovers, CoverLoader loader, MetaClickListener onMetaClick) {
        fields.removeAllViews();
        if (showCovers && !Api.val(b, "cover").isEmpty()) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(UiKit.shape(c, Color.WHITE, 1.5f, 6));
            iv.setPadding(UiKit.dp(c, 3), UiKit.dp(c, 3), UiKit.dp(c, 3), UiKit.dp(c, 3));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(UiKit.dp(c, 136), UiKit.dp(c, 204));
            cp.topMargin = UiKit.dp(c, 6);
            cp.bottomMargin = UiKit.dp(c, 10);
            fields.addView(iv, cp);
            loader.load(iv, Api.val(b, "cover"), UiKit.dp(c, 136));
        }

        TextView title = UiKit.text(c, cleanMeta(Api.val(b, "title")), 19);
        title.setTypeface(null, Typeface.BOLD);
        fields.addView(title);

        LinearLayout metaCard = UiKit.cardGroup(c);
        String[][] keys = {
                {"author", "Author"}, {"year", "Year"}, {"publisher", "Publisher"},
                {"language", "Language"}, {"extension", "Format"}, {"filesizeString", "Size"},
                {"pages", "Pages"}, {"isbn", "ISBN"}
        };
        boolean hasMeta = false;
        for (String[] pair : keys) {
            String value = cleanMeta(Api.val(b, pair[0]));
            if (!value.isEmpty()) {
                boolean clickable = onMetaClick != null && ("author".equals(pair[0]) || "publisher".equals(pair[0]));
                LinearLayout line = UiKit.row(c);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setPadding(0, UiKit.dp(c, clickable ? 6 : 3), 0, UiKit.dp(c, clickable ? 6 : 3));

                TextView k = new TextView(c);
                k.setText(pair[1].toUpperCase(Locale.ROOT));
                k.setTextSize(11);
                k.setTypeface(null, Typeface.BOLD);
                k.setTextColor(UiKit.SECONDARY_TEXT);
                line.addView(k, new LinearLayout.LayoutParams(UiKit.dp(c, 92), -2));

                TextView v = new TextView(c);
                v.setText(value);
                v.setTextSize(14);
                v.setTypeface(null, Typeface.BOLD);
                v.setTextColor(Color.BLACK);
                if (clickable) {
                    v.setPaintFlags(v.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
                    line.setClickable(true);
                    final String prefixed = ("author".equals(pair[0]) ? "author:" : "publisher:") + value;
                    line.setOnClickListener(view -> onMetaClick.onSearchMeta(prefixed));
                }
                line.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
                metaCard.addView(line);
                hasMeta = true;
            }
        }
        if (hasMeta) fields.addView(metaCard, UiKit.gap(c));

        String desc = Api.val(b, "description");
        if (!desc.isEmpty()) {
            fields.addView(UiKit.sectionTitle(c, "Description"));
            LinearLayout descCard = UiKit.cardGroup(c);
            TextView descTv = UiKit.text(c, Html.fromHtml(desc, Html.FROM_HTML_MODE_COMPACT).toString().trim(), 15);
            descTv.setLineSpacing(UiKit.dp(c, 2), 1.18f);
            descCard.addView(descTv);
            fields.addView(descCard);
        }
    }
}

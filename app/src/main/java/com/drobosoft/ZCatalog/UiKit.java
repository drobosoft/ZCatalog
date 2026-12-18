package com.drobosoft.ZCatalog;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

final class UiKit {
    static final int PRESSED_GREY = Color.rgb(228, 228, 228);
    static final int SECONDARY_TEXT = Color.rgb(68, 68, 68);

    interface ToggleListener { void onChange(boolean checked); }

    static int dp(Context c, int n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    static int dpF(Context c, float n) {
        return Math.max(1, Math.round(n * c.getResources().getDisplayMetrics().density));
    }

    static LinearLayout column(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    static LinearLayout row(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.HORIZONTAL);
        return v;
    }

    static TextView text(Context c, String s, int sizeSp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(Color.BLACK);
        t.setPadding(0, dp(c, 3), 0, dp(c, 3));
        return t;
    }

    static TextView secondaryText(Context c, String s, int sizeSp) {
        TextView t = text(c, s, sizeSp);
        t.setTextColor(SECONDARY_TEXT);
        return t;
    }

    static TextView sectionTitle(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s.toUpperCase(Locale.ROOT));
        t.setTextSize(12);
        t.setTypeface(null, Typeface.BOLD);
        t.setLetterSpacing(0.06f);
        t.setTextColor(Color.BLACK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(c, 16);
        lp.bottomMargin = dp(c, 6);
        t.setLayoutParams(lp);
        return t;
    }

    static LinearLayout cardGroup(Context c) {
        LinearLayout g = column(c);
        g.setBackground(shape(c, Color.WHITE, 1f, 6));
        g.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        return g;
    }

    static View divider(Context c) {
        View line = new View(c);
        line.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(c, 1));
        lp.topMargin = dp(c, 6);
        lp.bottomMargin = dp(c, 6);
        line.setLayoutParams(lp);
        return line;
    }

    static View fullDivider(Context c) {
        View line = new View(c);
        line.setBackgroundColor(Color.BLACK);
        line.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(c, 1)));
        return line;
    }

    static GradientDrawable shape(Context c, int fill, float strokeDp, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setStroke(dpF(c, strokeDp), Color.BLACK);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static void styleInteractive(Context c, View v, boolean invert, boolean selected, float strokeDp, int radiusDp) {
        StateListDrawable d = new StateListDrawable();
        if (selected) {
            d.addState(new int[]{android.R.attr.state_pressed}, shape(c, Color.DKGRAY, strokeDp, radiusDp));
            d.addState(new int[]{}, shape(c, Color.BLACK, strokeDp, radiusDp));
        } else {
            d.addState(new int[]{android.R.attr.state_pressed}, shape(c, invert ? Color.BLACK : PRESSED_GREY, strokeDp, radiusDp));
            d.addState(new int[]{}, shape(c, Color.WHITE, strokeDp, radiusDp));
        }
        v.setBackground(d);
        v.setStateListAnimator(null);
        v.setMinimumHeight(dp(c, 46));
        if (v instanceof TextView) {
            if (selected) {
                ((TextView) v).setTextColor(Color.WHITE);
            } else if (invert) {
                ((TextView) v).setTextColor(new ColorStateList(
                        new int[][]{{android.R.attr.state_pressed}, {}},
                        new int[]{Color.WHITE, Color.BLACK}));
            } else {
                ((TextView) v).setTextColor(Color.BLACK);
            }
        }
    }

    static void flat(Context c, View v, boolean invert, boolean selected) {
        styleInteractive(c, v, invert, selected, 1.5f, 8);
    }

    static LinearLayout.LayoutParams gap(Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(c, 8);
        return p;
    }

    static Button button(Context c, LinearLayout target, String s, boolean primary, Runnable action) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        flat(c, b, true, primary);
        b.setOnClickListener(v -> action.run());
        target.addView(b, gap(c));
        return b;
    }

    static Button segmentButton(Context c, LinearLayout target, String s, boolean active, boolean rightMargin, Runnable action) {
        Button b = new Button(c);
        b.setText(s.toUpperCase(Locale.ROOT));
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setTypeface(null, Typeface.BOLD);
        b.setMinWidth(0);
        b.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
        styleInteractive(c, b, true, active, 1.5f, 6);
        b.setMinimumHeight(dp(c, 40));
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (rightMargin) lp.rightMargin = dp(c, 6);
        target.addView(b, lp);
        return b;
    }

    static EditText field(Context c, LinearLayout target, String hint, int inputType) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(SECONDARY_TEXT);
        e.setTextColor(Color.BLACK);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setBackground(shape(c, Color.WHITE, 1.5f, 8));
        e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        e.setMinimumHeight(dp(c, 46));
        target.addView(e, gap(c));
        return e;
    }

    static View toggleRow(Context c, LinearLayout target, String textLabel, boolean initial, ToggleListener listener) {
        final boolean[] state = {initial};
        LinearLayout row = row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        styleInteractive(c, row, false, false, 1f, 6);
        row.setClickable(true);

        TextView tv = new TextView(c);
        tv.setText(textLabel);
        tv.setTextSize(14);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(Color.BLACK);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));

        TextView pill = new TextView(c);
        pill.setGravity(Gravity.CENTER);
        pill.setTextSize(11);
        pill.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(dp(c, 46), dp(c, 26));
        pillLp.leftMargin = dp(c, 10);
        row.addView(pill, pillLp);

        Runnable paint = () -> {
            pill.setText(state[0] ? "ZAP" : "VYP");
            pill.setTextColor(state[0] ? Color.WHITE : Color.BLACK);
            pill.setBackground(shape(c, state[0] ? Color.BLACK : Color.WHITE, 1.5f, 13));
        };
        paint.run();

        row.setOnClickListener(v -> {
            state[0] = !state[0];
            paint.run();
            if (listener != null) listener.onChange(state[0]);
        });
        target.addView(row, gap(c));
        return row;
    }

    static TextView badge(Context c, String label) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextSize(11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(Color.BLACK);
        tv.setBackground(shape(c, Color.WHITE, 1f, 4));
        tv.setPadding(dp(c, 6), dp(c, 2), dp(c, 6), dp(c, 2));
        return tv;
    }

    static LinearLayout bottomNavBar(Context c, String activeId, Runnable onSearch, Runnable onDiscover, Runnable onReader, Runnable onSettings) {
        LinearLayout bar = row(c);
        bar.setBackgroundColor(Color.WHITE);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));

        addNavIcon(c, bar, R.drawable.ic_nav_search, "Hledat", "search".equals(activeId), true, onSearch);
        addNavIcon(c, bar, R.drawable.ic_nav_discover, "Discover", "discover".equals(activeId), true, onDiscover);
        addNavIcon(c, bar, R.drawable.ic_nav_reader, "Reader", "reader".equals(activeId), true, onReader);
        addNavIcon(c, bar, R.drawable.ic_nav_settings, "Nastavení",
                "settings".equals(activeId) || "about".equals(activeId) || "login".equals(activeId) || "import".equals(activeId),
                false, onSettings);
        return bar;
    }

    private static void addNavIcon(Context c, LinearLayout bar, int iconRes, String desc, boolean active, boolean rightMargin, Runnable action) {
        LinearLayout item = column(c);
        item.setGravity(Gravity.CENTER);
        item.setClickable(true);
        item.setFocusable(true);
        item.setContentDescription(desc);
        styleInteractive(c, item, true, active, active ? 1.5f : 1f, 8);
        item.setMinimumHeight(dp(c, 46));
        item.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
        item.setOnClickListener(v -> action.run());

        ImageView icon = new ImageView(c);
        icon.setImageResource(iconRes);
        icon.setColorFilter(active ? Color.WHITE : Color.BLACK);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        item.addView(icon, new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (rightMargin) lp.rightMargin = dp(c, 8);
        bar.addView(item, lp);
    }
}

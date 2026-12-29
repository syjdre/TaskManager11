package com.win11.taskmanager;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Process;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public final class Ui {
    private Ui() {}

    public static final int BG = Color.parseColor("#1B1B1B");
    public static final int RAIL = Color.parseColor("#252525");
    public static final int HEADER = Color.parseColor("#202020");
    public static final int CARD = Color.parseColor("#2B2B2B");
    public static final int CARD_DARK = Color.parseColor("#232323");
    public static final int CARD_ALT = Color.parseColor("#323232");
    public static final int ROW_SEL = Color.parseColor("#33424D");
    public static final int BORDER = Color.parseColor("#3B3B3B");
    public static final int ACCENT = Color.parseColor("#4CC2FF");
    public static final int ACCENT_BLUE = Color.parseColor("#0067C0");
    public static final int ACCENT_BG = Color.parseColor("#1D3444");
    public static final int TEXT = Color.parseColor("#F5F5F5");
    public static final int SUB = Color.parseColor("#A8A8A8");
    public static final int GREEN = Color.parseColor("#6CCB5F");
    public static final int PURPLE = Color.parseColor("#B58CFF");
    public static final int YELLOW = Color.parseColor("#FFC83D");
    public static final int RED = Color.parseColor("#FF7A7A");

    public static int dp(Context c, float v) {
        return (int) Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable strokeRound(Context c, int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = round(c, color, radiusDp);
        g.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return g;
    }

    public static Drawable selectedRowBg(Context c) {
        GradientDrawable body = round(c, ROW_SEL, 6f);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{new ColorDrawable(ACCENT), body});
        ld.setLayerInset(1, dp(c, 3), 0, 0, 0);
        return ld;
    }

    public static Drawable navSelectedBg(Context c) {
        return round(c, Color.parseColor("#383838"), 6f);
    }

    public static TextView tv(Context c, String text, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return t;
    }

    public static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static void pad(View v, Context c, int l, int t, int r, int b) {
        v.setPadding(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
    }

    public static LinearLayout.LayoutParams lpW(int hPx) {
        return new LinearLayout.LayoutParams(0, hPx, 1f);
    }

    public static LinearLayout.LayoutParams margins(Context c, int wDp, int hDp, int l, int t, int r, int b) {
        int w = wDp < 0 ? wDp : dp(c, wDp);
        int h = hDp < 0 ? hDp : dp(c, hDp);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    public static LinearLayout.LayoutParams weightMargins(float weight, Context c, int hDp, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, hDp < 0 ? hDp : dp(c, hDp), weight);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Color.parseColor("#333333"));
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, 1))));
        return v;
    }

    public static Button btn(Context c, String label, boolean accent, View.OnClickListener listener) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setTextColor(accent ? Color.parseColor("#081C28") : TEXT);
        b.setTypeface(Typeface.DEFAULT, accent ? Typeface.BOLD : Typeface.NORMAL);
        b.setBackground(accent ? round(c, ACCENT, 6f) : strokeRound(c, CARD_ALT, 6f, BORDER, 1f));
        b.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
        if (listener != null) b.setOnClickListener(listener);
        return b;
    }

    public static Button chip(Context c, String label, boolean selected, View.OnClickListener listener) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setTextColor(selected ? ACCENT : TEXT);
        b.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        b.setBackground(selected ? strokeRound(c, ACCENT_BG, 6f, ACCENT, 1f) : round(c, CARD, 6f));
        b.setPadding(dp(c, 11), dp(c, 5), dp(c, 11), dp(c, 5));
        if (listener != null) b.setOnClickListener(listener);
        return b;
    }

    public static LinearLayout card(Context c) {
        LinearLayout box = vbox(c);
        box.setBackground(strokeRound(c, CARD, 8f, BORDER, 1f));
        pad(box, c, 12, 10, 12, 10);
        return box;
    }

    public static boolean hasUsagePermission(Context c) {
        try {
            AppOpsManager appOps = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    public static void openUsageAccessSettings(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception e) {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        }
    }

    public static void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_LONG).show();
    }

    public static String fmtGb(long bytes) {
        double gb = bytes / (1024.0 * 1024.0 * 1024.0);
        return String.format(Locale.getDefault(), "%.1f ГБ", gb);
    }

    public static String fmtSize(long bytes) {
        if (bytes < 0) return "—";
        double kb = bytes / 1024.0;
        double mb = kb / 1024.0;
        double gb = mb / 1024.0;
        if (gb >= 1.0) return String.format(Locale.getDefault(), "%.2f ГБ", gb);
        if (mb >= 1.0) return String.format(Locale.getDefault(), "%.1f МБ", mb);
        if (kb >= 1.0) return String.format(Locale.getDefault(), "%.0f КБ", kb);
        return bytes + " Б";
    }

    public static String fmtDuration(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600;
        long m = (s % 3600) / 60;
        if (h > 24) return (h / 24) + " д " + (h % 24) + " ч";
        if (h > 0) return h + " ч " + m + " мин";
        if (m > 0) return m + " мин";
        return s + " с";
    }

    public static String timeAgo(long ts) {
        if (ts <= 0) return "Давно";
        long diff = System.currentTimeMillis() - ts;
        if (diff < 60_000) return "Только что";
        if (diff < 3600_000) return (diff / 60_000) + " мин назад";
        if (diff < 86400_000) return (diff / 3600_000) + " ч назад";
        return (diff / 86400_000) + " дн назад";
    }

    public static Intent appSettingsIntent(String pkg) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
    }
}

package com.win11.taskmanager;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.net.Uri;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.CompoundButton;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Runnable ticker;

    private LinearLayout rootLayout;
    private LinearLayout pageBox;
    private LinearLayout[] navItems = new LinearLayout[5];
    private ImageView[] navIcons = new ImageView[5];
    private TextView[] navLabels = new TextView[5];
    private View[] navBars = new View[5];
    private int currentTab = 0;

    private List<AppInfo> allApps = new ArrayList<>();
    private List<AppInfo> bootApps = new ArrayList<>();
    private boolean appsLoading = false;

    private String selectedPkg = null;
    private String searchQuery = "";
    private int processFilter = 0;

    private boolean rootMode = false;
    private Map<String, Long> rootRss = new HashMap<>();
    private boolean rootFetching = false;
    private long lastRootFetch = 0;

    private Button btnEndTask;
    private Button shizukuChipBtn;
    private ITmUserService shizukuService = null;
    private boolean shizukuConnecting = false;
    private boolean shizukuFetching = false;
    private long lastShizukuFetch = 0;
    private final Map<String, Long> shizukuRss = new HashMap<>();
    private Shizuku.UserServiceArgs shizukuArgs;
    private Button barOpen, barStop, barInfo, barDel;
    private TextView mCpuVal, mMemVal, mFreeVal, mCountVal;
    private AppListAdapter procAdapter, bootAdapter, appsAdapter;
    private LinearLayout usageBanner;

    private int perfMode = 0;
    private LinearLayout perfChipRow;
    private GraphView perfGraph;
    private TextView perfGraphTitle, perfBigValue;
    private LinearLayout perfSpecsBox;
    private Map<String, TextView> specFields = new HashMap<>();
    private View memSeg1, memSeg2, memSeg3;
    private ProgressBar[] coreBars;
    private TextView[] coreBarVals;

    private final ArrayList<Float> histCpu = new ArrayList<>();
    private final ArrayList<Float> histMem = new ArrayList<>();
    private final ArrayList<Float> histDisk = new ArrayList<>();
    private final ArrayList<Float> histRx = new ArrayList<>();
    private final ArrayList<Float> histTx = new ArrayList<>();
    private final ArrayList<Float> histBat = new ArrayList<>();
    private long lastRx = -1, lastTx = -1, lastNetTime = 0;
    private float netMaxMbps = 10f;
    private TextView sysUptimeVal;

    private int appsSortMode = 0;
    private boolean showSystemApps = false;

    private static final int[] NAV_ICONS = {
            R.drawable.ic_nav_process, R.drawable.ic_nav_perf, R.drawable.ic_nav_boot,
            R.drawable.ic_nav_apps, R.drawable.ic_nav_sys
    };
    private static final String[] NAV_LABELS = {
            "Процессы", "Графики", "Автозагрузка", "Приложения", "Система"
    };
    private static final String[] PERF_TABS = {"ЦП", "Память", "Диск", "Сеть", "Аккумулятор"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.RAIL);

        SharedPreferences sp = getSharedPreferences("tm11", MODE_PRIVATE);
        rootMode = sp.getBoolean("rootMode", false);

        rootLayout = Ui.vbox(this);
        rootLayout.setBackgroundColor(Ui.BG);

        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            rootLayout.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    android.graphics.Insets b = insets.getInsets(WindowInsets.Type.systemBars());
                    v.setPadding(0, b.top, 0, b.bottom);
                    return insets;
                }
            });
        }

        LinearLayout contentRow = Ui.hbox(this);
        rootLayout.addView(contentRow, new LinearLayout.LayoutParams(-1, 0, 1f));

        buildNavRail(contentRow);

        pageBox = Ui.vbox(this);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(0, -1, 1f);
        pageBox.setLayoutParams(pbLp);
        pageBox.setBackgroundColor(Ui.BG);
        contentRow.addView(pageBox);

        setContentView(rootLayout);
        selectTab(savedInstanceState != null ? savedInstanceState.getInt("tab", 0) : 0);
        reloadApps();

        if (rootMode) {
            io.execute(new Runnable() {
                @Override
                public void run() {
                    boolean ok = SystemMonitor.checkRoot();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            rootMode = ok;
                            if (ok) fetchRootRssAsync();
                            else getSharedPreferences("tm11", MODE_PRIVATE).edit().putBoolean("rootMode", false).apply();
                        }
                    });
                }
            });
        }

        initShizuku();
    }

    private void buildNavRail(LinearLayout parent) {
        LinearLayout rail = Ui.vbox(this);
        rail.setBackgroundColor(Ui.RAIL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 6));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        rail.addView(logo, Ui.margins(this, 38, 38, 0, 2, 0, 12));

        for (int i = 0; i < 5; i++) {
            final int idx = i;
            FrameLayout holder = new FrameLayout(this);
            LinearLayout item = Ui.vbox(this);
            item.setGravity(Gravity.CENTER);
            item.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4));
            item.setBackground(Ui.round(this, Color.TRANSPARENT, 6f));

            ImageView iv = new ImageView(this);
            iv.setImageResource(NAV_ICONS[i]);
            iv.setColorFilter(Color.parseColor("#C8C8C8"));
            item.addView(iv, Ui.margins(this, 22, 22, 0, 0, 0, 3));

            TextView tv = Ui.tv(this, NAV_LABELS[i], 9.5f, Color.parseColor("#C8C8C8"), false);
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(1);
            item.addView(tv, new LinearLayout.LayoutParams(-1, -2));

            holder.addView(item, new FrameLayout.LayoutParams(-1, -1));

            View bar = new View(this);
            bar.setBackground(Ui.round(this, Ui.ACCENT, 2f));
            bar.setVisibility(View.GONE);
            FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(Ui.dp(this, 3), Ui.dp(this, 24));
            barLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            holder.addView(bar, barLp);

            holder.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectTab(idx);
                }
            });

            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 62));
            hl.setMargins(0, Ui.dp(this, 1), 0, Ui.dp(this, 1));
            rail.addView(holder, hl);

            navItems[i] = item;
            navIcons[i] = iv;
            navLabels[i] = tv;
            navBars[i] = bar;
        }

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor("#363636"));
        parent.addView(rail, new LinearLayout.LayoutParams(Ui.dp(this, 76), -1));
        parent.addView(divider, new LinearLayout.LayoutParams(Math.max(1, Ui.dp(this, 1)), -1));
    }

    private void selectTab(int idx) {
        stopTicker();
        currentTab = idx;
        selectedPkg = null;
        btnEndTask = null;
        shizukuChipBtn = null;
        barOpen = barStop = barInfo = barDel = null;
        coreBars = null;
        coreBarVals = null;
        specFields.clear();
        memSeg1 = memSeg2 = memSeg3 = null;
        sysUptimeVal = null;
        hideKeyboard();

        for (int i = 0; i < 5; i++) {
            boolean sel = i == idx;
            navItems[i].setBackground(sel ? Ui.navSelectedBg(this) : Ui.round(this, Color.TRANSPARENT, 6f));
            navIcons[i].setColorFilter(sel ? Ui.ACCENT : Color.parseColor("#C8C8C8"));
            navLabels[i].setTextColor(sel ? Ui.TEXT : Color.parseColor("#C8C8C8"));
            navBars[i].setVisibility(sel ? View.VISIBLE : View.GONE);
        }

        pageBox.removeAllViews();
        pageBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 8));

        switch (idx) {
            case 0: buildProcessesPage(); break;
            case 1: buildPerfPage(); break;
            case 2: buildBootPage(); break;
            case 3: buildAppsPage(); break;
            default: buildSystemPage(); break;
        }
        startTicker();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", currentTab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        startTicker();
        if (Ui.hasUsagePermission(this) && !allApps.isEmpty() && !appsLoading) {
            reloadAppsQuiet();
        }
        if (currentTab == 3 && usageBanner != null) {
            usageBanner.setVisibility(Ui.hasUsagePermission(this) ? View.GONE : View.VISIBLE);
        }
        try {
            if (shizukuArgs != null && hasShizukuPermission() && shizukuService == null && !shizukuConnecting) {
                bindShizukuServiceQuiet();
            }
        } catch (Throwable ignored) {}
        updateShizukuChip();
    }

    @Override
    protected void onPause() {
        stopTicker();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopTicker();
        try {
            Shizuku.removeBinderReceivedListener(shizukuBinderReceivedListener);
            Shizuku.removeBinderDeadListener(shizukuBinderDeadListener);
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener);
            if (shizukuArgs != null) {
                Shizuku.unbindUserService(shizukuArgs, shizukuConn, false);
            }
        } catch (Throwable ignored) {}
        shizukuService = null;
        io.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        selectTab(currentTab);
    }

    private void hideKeyboard() {
        try {
            View v = getCurrentFocus();
            if (v != null) {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
            }
        } catch (Exception ignored) {}
    }

    private void startTicker() {
        stopTicker();
        ticker = new Runnable() {
            @Override
            public void run() {
                try {
                    if (currentTab == 0) tickProcessesMetrics();
                    else if (currentTab == 1) tickPerf();
                    else if (currentTab == 4 && sysUptimeVal != null) sysUptimeVal.setText(SystemMonitor.uptimeString());
                } catch (Exception ignored) {}
                long delay = currentTab == 1 ? 1000 : 1500;
                ui.postDelayed(this, delay);
            }
        };
        ticker.run();
    }

    private void stopTicker() {
        if (ticker != null) ui.removeCallbacks(ticker);
    }

    // ---------------- DATA LOADING ----------------

    private void reloadApps() {
        if (appsLoading) return;
        appsLoading = true;
        io.execute(new Runnable() {
            @Override
            public void run() {
                final AppListLoader.Result res = AppListLoader.load(MainActivity.this);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        allApps = res.all;
                        bootApps = res.boot;
                        appsLoading = false;
                        applyRootRssToApps();
                        refreshVisibleLists();
                    }
                });
            }
        });
    }

    private void reloadAppsQuiet() {
        if (appsLoading) return;
        reloadApps();
    }

    private void refreshVisibleLists() {
        if (currentTab == 0) applyProcessFilter();
        else if (currentTab == 2 && bootAdapter != null) {
            List<AppInfo> copy = new ArrayList<>(bootApps);
            bootAdapter.setItems(copy);
        } else if (currentTab == 3) {
            applyAppsFilter();
            if (usageBanner != null) usageBanner.setVisibility(Ui.hasUsagePermission(this) ? View.GONE : View.VISIBLE);
        }
    }

    private void applyRootRssToApps() {
        for (AppInfo a : allApps) {
            Long kb = rootRss.get(a.packageName);
            a.rssKb = kb != null ? kb : 0;
            a.runningInRoot = rootMode && kb != null && kb > 0;
            Long skb = shizukuRss.get(a.packageName);
            a.shizukuRssKb = (skb != null ? skb : 0);
            a.runningShizuku = (shizukuService != null && a.shizukuRssKb > 0);
        }
    }

    private void fetchRootRssAsync() {
        if (!rootMode || rootFetching) return;
        rootFetching = true;
        lastRootFetch = System.currentTimeMillis();
        io.execute(new Runnable() {
            @Override
            public void run() {
                final Map<String, Long> map = SystemMonitor.rootRssKbMap();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        rootFetching = false;
                        if (map != null && !map.isEmpty()) {
                            rootRss = map;
                        }
                        applyRootRssToApps();
                        if (currentTab == 0) applyProcessFilter();
                    }
                });
            }
        });
    }

    // ---------------- PROCESSES PAGE ----------------

    private void buildProcessesPage() {
        LinearLayout header = Ui.hbox(this);
        TextView title = Ui.tv(this, "Процессы", 21f, Ui.TEXT, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        btnEndTask = Ui.btn(this, "Завершить задачу", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                endTask(findAppByPkg(selectedPkg));
            }
        });
        btnEndTask.setTextColor(Ui.ACCENT);
        btnEndTask.setBackground(Ui.strokeRound(this, Ui.ACCENT_BG, 6f, Ui.ACCENT, 1f));
        btnEndTask.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_end_task, 0, 0, 0);
        btnEndTask.setCompoundDrawablePadding(Ui.dp(this, 6));
        header.addView(btnEndTask, new LinearLayout.LayoutParams(-2, Ui.dp(this, 38)));
        pageBox.addView(header);

        // Metric strip (4 live cards)
        LinearLayout metrics = Ui.hbox(this);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 58));
        mlp.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        metrics.setLayoutParams(mlp);

        LinearLayout c1 = miniMetricCard("ЦП", Ui.ACCENT);
        mCpuVal = (TextView) c1.getTag();
        LinearLayout c2 = miniMetricCard("Память", Ui.PURPLE);
        mMemVal = (TextView) c2.getTag();
        LinearLayout c3 = miniMetricCard("Своб. ОЗУ", Ui.GREEN);
        mFreeVal = (TextView) c3.getTag();
        LinearLayout c4 = miniMetricCard("В списке", Ui.TEXT);
        mCountVal = (TextView) c4.getTag();

        metrics.addView(c1, Ui.weightMargins(1f, this, 58, 0, 0, 2, 0));
        metrics.addView(c2, Ui.weightMargins(1f, this, 58, 2, 0, 2, 0));
        metrics.addView(c3, Ui.weightMargins(1f, this, 58, 2, 0, 2, 0));
        metrics.addView(c4, Ui.weightMargins(1f, this, 58, 2, 0, 0, 0));
        pageBox.addView(metrics);

        // Filter chips + root toggle
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = Ui.hbox(this);
        final String[] flNames = {"Приложения", "Все пакеты", "Запущенные"};
        for (int i = 0; i < 3; i++) {
            final int f = i;
            Button ch = Ui.chip(this, flNames[i], processFilter == i, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    processFilter = f;
                    if (f == 2 && !rootMode && shizukuService == null && !Ui.hasUsagePermission(MainActivity.this)) {
                        Ui.toast(MainActivity.this, "Для точного списка запущенных процессов подключите Shizuku (кнопка справа) — без root и без стирания данных");
                    }
                    selectTab(0);
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 34));
            cp.setMargins(0, 0, Ui.dp(this, 6), 0);
            chipRow.addView(ch, cp);
        }
        Button rootBtn = Ui.chip(this, rootMode ? "Root: ВКЛ" : "Root: выкл", rootMode, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleRootMode();
            }
        });
        if (rootMode) rootBtn.setTextColor(Ui.GREEN);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 34));
        rp.setMargins(Ui.dp(this, 4), 0, 0, 0);
        chipRow.addView(rootBtn, rp);

        shizukuChipBtn = Ui.chip(this, "Shizuku", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onShizukuButtonPressed();
            }
        });
        LinearLayout.LayoutParams szp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 34));
        szp.setMargins(Ui.dp(this, 6), 0, 0, 0);
        chipRow.addView(shizukuChipBtn, szp);
        updateShizukuChip();

        chipScroll.addView(chipRow);
        pageBox.addView(chipScroll, Ui.margins(this, -1, 38, 0, 2, 0, 4));

        // Search bar
        LinearLayout searchRow = Ui.hbox(this);
        final EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(13f);
        search.setTextColor(Ui.TEXT);
        search.setHintTextColor(Color.parseColor("#8C8C8C"));
        search.setHint("Поиск приложений и пакетов…");
        search.setBackground(Ui.strokeRound(this, Ui.CARD, 6f, Ui.BORDER, 1f));
        search.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        search.setText(searchQuery);
        search.setSelection(search.getText().length());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString();
                applyProcessFilter();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        searchRow.addView(search, new LinearLayout.LayoutParams(0, Ui.dp(this, 38), 1f));

        Button refreshBtn = Ui.btn(this, "Обновить", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                reloadApps();
                if (rootMode) fetchRootRssAsync();
                if (shizukuService != null) fetchShizukuRssAsync();
                Ui.toast(MainActivity.this, "Обновляю список…");
            }
        });
        searchRow.addView(refreshBtn, Ui.margins(this, -2, 38, 6, 0, 0, 0));
        pageBox.addView(searchRow, Ui.margins(this, -1, -2, 0, 4, 0, 2));

        TextView hint = Ui.tv(this, "Удерживайте палец на строке для подробностей", 10f, Ui.SUB, false);
        hint.setPadding(Ui.dp(this, 2), 0, 0, Ui.dp(this, 3));
        pageBox.addView(hint);

        ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Color.parseColor("#262626")));
        lv.setDividerHeight(1);
        lv.setSelector(new ColorDrawable(Color.TRANSPARENT));
        lv.setBackgroundColor(Color.TRANSPARENT);
        procAdapter = new AppListAdapter(this, 0);
        lv.setAdapter(procAdapter);
        attachListListeners(lv, procAdapter);
        pageBox.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));

        pageBox.addView(buildBottomBar());

        applyProcessFilter();
        updateSelectionButtons();
    }

    private LinearLayout miniMetricCard(String label, int accent) {
        LinearLayout box = Ui.vbox(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(Ui.strokeRound(this, Ui.CARD_DARK, 7f, Color.parseColor("#303030"), 1f));
        box.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4));
        TextView l = Ui.tv(this, label, 9.5f, Ui.SUB, false);
        TextView v = Ui.tv(this, "—", 14.5f, accent, true);
        v.setMaxLines(1);
        v.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(l);
        box.addView(v);
        box.setTag(v);
        return box;
    }

    private void tickProcessesMetrics() {
        if (mCpuVal == null) return;
        float[] freqs = SystemMonitor.getCoreFreqsMhz();
        float maxF = SystemMonitor.getMaxCpuFreqMhz();
        float cpu = SystemMonitor.getCpuUsagePercent();
        if (cpu < 0) cpu = SystemMonitor.getCpuFreqLoadPercent(freqs, maxF);
        mCpuVal.setText(cpu >= 0 ? Math.round(cpu) + "%" : "—");

        SystemMonitor.MemorySnapshot m = SystemMonitor.getMemory(this);
        mMemVal.setText(m.percent + "%");
        mFreeVal.setText(String.format(Locale.getDefault(), "%.1f ГБ", m.avail / 1073741824.0));

        if (rootMode && System.currentTimeMillis() - lastRootFetch > 4000) {
            fetchRootRssAsync();
        }
        if (shizukuService != null && System.currentTimeMillis() - lastShizukuFetch > 4000) {
            fetchShizukuRssAsync();
        }
    }

    private void applyProcessFilter() {
        if (procAdapter == null) return;
        String q = searchQuery.trim().toLowerCase(Locale.getDefault());
        List<AppInfo> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (AppInfo a : allApps) {
            boolean pass = false;
            if (processFilter == 0) pass = a.hasLauncher;
            else if (processFilter == 1) pass = true;
            else {
                if (rootMode || shizukuService != null) pass = a.runningInRoot || a.runningShizuku;
                else pass = a.runningInRoot || (a.lastUsedMs > 0 && now - a.lastUsedMs < 15 * 60_000L);
            }
            if (!pass) continue;
            if (!q.isEmpty()) {
                String l = a.label != null ? a.label.toLowerCase(Locale.getDefault()) : "";
                if (!l.contains(q) && !a.packageName.toLowerCase(Locale.getDefault()).contains(q)) continue;
            }
            out.add(a);
        }
        if ((rootMode || shizukuService != null) && processFilter != 1) {
            Collections.sort(out, new Comparator<AppInfo>() {
                @Override
                public int compare(AppInfo a, AppInfo b) {
                    long ma = a.runningInRoot ? a.rssKb : a.shizukuRssKb;
                    long mb = b.runningInRoot ? b.rssKb : b.shizukuRssKb;
                    if (ma != mb) return Long.compare(mb, ma);
                    return a.label.compareToIgnoreCase(b.label);
                }
            });
        } else if (processFilter == 2) {
            Collections.sort(out, new Comparator<AppInfo>() {
                @Override
                public int compare(AppInfo a, AppInfo b) {
                    return Long.compare(b.lastUsedMs, a.lastUsedMs);
                }
            });
        }
        procAdapter.setItems(out);
        if (mCountVal != null) mCountVal.setText(String.valueOf(out.size()));
        updateSelectionButtons();
    }

    // ---------------- BOOT PAGE ----------------

    private void buildBootPage() {
        TextView title = Ui.tv(this, "Автозагрузка", 21f, Ui.TEXT, true);
        pageBox.addView(title);

        LinearLayout card = Ui.card(this);
        card.addView(Ui.tv(this, "Эти приложения могут запускаться сами после включения телефона", 12.5f, Ui.TEXT, false));
        TextView sub = Ui.tv(this, "На Xiaomi / Redmi фоновый запуск дополнительно регулируется настройкой «Автозагрузка» в системе.", 11.5f, Ui.SUB, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        card.addView(sub);
        Button b = Ui.btn(this, "Открыть настройки автозагрузки MIUI", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openMiuiAutostart(); }
        });
        card.addView(b, new LinearLayout.LayoutParams(-1, Ui.dp(this, 38)));
        pageBox.addView(card, Ui.margins(this, -1, -2, 0, 8, 0, 8));

        ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Color.parseColor("#262626")));
        lv.setDividerHeight(1);
        lv.setSelector(new ColorDrawable(Color.TRANSPARENT));
        bootAdapter = new AppListAdapter(this, 1);
        lv.setAdapter(bootAdapter);
        attachListListeners(lv, bootAdapter);
        pageBox.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));

        pageBox.addView(buildBottomBar());

        List<AppInfo> copy = new ArrayList<>(bootApps);
        bootAdapter.setItems(copy);
        updateSelectionButtons();
    }

    private void openMiuiAutostart() {
        Intent[] tries = new Intent[4];
        tries[0] = new Intent().setComponent(new ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"));
        tries[1] = new Intent().setComponent(new ComponentName("com.miui.securitycenter", "com.miui.autostart.AutoStartManagementActivity"));
        tries[2] = new Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter");
        tries[3] = new Intent("miui.intent.action.OP_AUTO_START");
        for (Intent it : tries) {
            try {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(it);
                return;
            } catch (Exception ignored) {}
        }
        Ui.toast(this, "Не удалось открыть раздел автозагрузки — откройте настройки приложения вручную");
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        } catch (Exception ignored) {}
    }

    // ---------------- APPS PAGE ----------------

    private void buildAppsPage() {
        TextView title = Ui.tv(this, "Приложения", 21f, Ui.TEXT, true);
        pageBox.addView(title);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = Ui.hbox(this);
        String[] names = {"По размеру", "По имени", "По активности"};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            Button ch = Ui.chip(this, names[i], appsSortMode == i, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    appsSortMode = m;
                    selectTab(3);
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 34));
            cp.setMargins(0, 0, Ui.dp(this, 6), 0);
            row.addView(ch, cp);
        }
        hs.addView(row);
        pageBox.addView(hs, Ui.margins(this, -1, 40, 0, 8, 0, 2));

        LinearLayout toggleRow = Ui.hbox(this);
        Switch sw = new Switch(this);
        sw.setText("Показывать системные приложения");
        sw.setTextColor(Ui.TEXT);
        sw.setTextSize(12.5f);
        sw.setChecked(showSystemApps);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                showSystemApps = isChecked;
                applyAppsFilter();
            }
        });
        toggleRow.addView(sw);
        pageBox.addView(toggleRow);

        usageBanner = Ui.hbox(this);
        usageBanner.setBackground(Ui.strokeRound(this, Ui.ACCENT_BG, 7f, Ui.ACCENT, 1f));
        usageBanner.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        TextView t = Ui.tv(this, "Для точного размера кэша и данных дайте доступ к истории использования", 11f, Ui.TEXT, false);
        usageBanner.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        Button grant = Ui.btn(this, "Дать доступ", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) { Ui.openUsageAccessSettings(MainActivity.this); }
        });
        usageBanner.addView(grant, Ui.margins(this, -2, 34, 8, 0, 0, 0));
        usageBanner.setVisibility(Ui.hasUsagePermission(this) ? View.GONE : View.VISIBLE);
        pageBox.addView(usageBanner, Ui.margins(this, -1, -2, 0, 4, 0, 6));

        ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Color.parseColor("#262626")));
        lv.setDividerHeight(1);
        lv.setSelector(new ColorDrawable(Color.TRANSPARENT));
        appsAdapter = new AppListAdapter(this, 2);
        lv.setAdapter(appsAdapter);
        attachListListeners(lv, appsAdapter);
        pageBox.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));

        pageBox.addView(buildBottomBar());
        applyAppsFilter();
    }

    private void applyAppsFilter() {
        if (appsAdapter == null) return;
        List<AppInfo> out = new ArrayList<>();
        for (AppInfo a : allApps) {
            if (!showSystemApps && a.isSystem) continue;
            out.add(a);
        }
        if (appsSortMode == 0) {
            Collections.sort(out, new Comparator<AppInfo>() {
                @Override public int compare(AppInfo a, AppInfo b) { return Long.compare(b.totalBytes, a.totalBytes); }
            });
        } else if (appsSortMode == 1) {
            Collections.sort(out, new Comparator<AppInfo>() {
                @Override public int compare(AppInfo a, AppInfo b) { return a.label.compareToIgnoreCase(b.label); }
            });
        } else {
            Collections.sort(out, new Comparator<AppInfo>() {
                @Override public int compare(AppInfo a, AppInfo b) { return Long.compare(b.lastUsedMs, a.lastUsedMs); }
            });
        }
        appsAdapter.setItems(out);
    }

    // ---------------- BOTTOM BAR & SELECTION ----------------

    private LinearLayout buildBottomBar() {
        LinearLayout bar = Ui.hbox(this);
        bar.setBackgroundColor(Ui.HEADER);
        bar.setPadding(0, Ui.dp(this, 6), 0, 0);
        bar.setLayoutParams(Ui.margins(this, -1, -2, 0, 4, 0, 0));

        barOpen = Ui.btn(this, "Открыть", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openApp(findAppByPkg(selectedPkg)); }
        });
        barStop = Ui.btn(this, "Стоп", false, new View.OnClickListener() {
            @Override public void onClick(View v) { endTask(findAppByPkg(selectedPkg)); }
        });
        barInfo = Ui.btn(this, "Сведения", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                AppInfo a = findAppByPkg(selectedPkg);
                if (a != null) openAppSettings(a.packageName);
            }
        });
        barDel = Ui.btn(this, "Удалить", false, new View.OnClickListener() {
            @Override public void onClick(View v) { uninstallApp(findAppByPkg(selectedPkg)); }
        });

        bar.addView(barOpen, Ui.weightMargins(1f, this, 38, 0, 0, 2, 0));
        bar.addView(barStop, Ui.weightMargins(1f, this, 38, 2, 0, 2, 0));
        bar.addView(barInfo, Ui.weightMargins(1f, this, 38, 2, 0, 2, 0));
        bar.addView(barDel, Ui.weightMargins(1f, this, 38, 2, 0, 0, 0));
        return bar;
    }

    private void updateSelectionButtons() {
        AppInfo a = findAppByPkg(selectedPkg);
        boolean has = a != null;
        Button[] btns = {btnEndTask, barOpen, barStop, barInfo, barDel};
        for (Button b : btns) {
            if (b == null) continue;
            b.setAlpha(has ? 1f : 0.45f);
            b.setEnabled(has);
        }
        if (barDel != null && a != null) {
            boolean canDel = !a.isSystem || a.hasLauncher; // let user try uninstalling updated user-facing apps, block pure system? keep !isSystem
            canDel = !a.isSystem;
            barDel.setEnabled(canDel);
            barDel.setAlpha(canDel ? 1f : 0.35f);
        }
    }

    private AppInfo findAppByPkg(String pkg) {
        if (pkg == null) return null;
        for (AppInfo a : allApps) {
            if (pkg.equals(a.packageName)) return a;
        }
        return null;
    }

    private void attachListListeners(ListView lv, final AppListAdapter adapter) {
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                AppInfo a = adapter.getItem(position);
                if (a != null) {
                    selectedPkg = a.packageName;
                    adapter.notifyDataSetChanged();
                    updateSelectionButtons();
                }
            }
        });
        lv.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                AppInfo a = adapter.getItem(position);
                if (a != null) {
                    selectedPkg = a.packageName;
                    adapter.notifyDataSetChanged();
                    updateSelectionButtons();
                    showAppDetails(a);
                }
                return true;
            }
        });
    }

    private void openApp(AppInfo a) {
        if (a == null) return;
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(a.packageName);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } else {
                Ui.toast(this, "У этого пакета нет экрана для запуска — открываю сведения");
                openAppSettings(a.packageName);
            }
        } catch (Exception e) {
            Ui.toast(this, "Не удалось запустить приложение");
        }
    }

    private void openAppSettings(String pkg) {
        try {
            startActivity(Ui.appSettingsIntent(pkg));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {}
        }
    }

    private void uninstallApp(final AppInfo a) {
        if (a == null) return;
        if (a.isSystem) {
            Ui.toast(this, "Системное приложение нельзя удалить обычным способом");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Удалить «" + a.label + "»?")
                .setMessage("Приложение и его данные будут удалены с телефона. Вы точно уверены?")
                .setPositiveButton("Удалить", (d, w) -> {
                    try {
                        Intent i = new Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:" + a.packageName));
                        startActivity(i);
                    } catch (Exception e) {
                        Ui.toast(this, "Не удалось запустить удаление");
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void endTask(final AppInfo a) {
        if (a == null) {
            Ui.toast(this, "Сначала выберите приложение в списке");
            return;
        }
        if (a.packageName.equals(getPackageName())) {
            Ui.toast(this, "Это сам Диспетчер задач — его нельзя завершить изнутри");
            return;
        }

        if (rootMode) {
            Ui.toast(this, "Завершаю «" + a.label + "»…");
            io.execute(new Runnable() {
                @Override
                public void run() {
                    final boolean ok = SystemMonitor.rootForceStop(a.packageName);
                    ui.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            Ui.toast(MainActivity.this, ok ? "Процесс завершён: " + a.label : "Не удалось завершить (нужен root)");
                            if (ok) fetchRootRssAsync();
                            reloadApps();
                        }
                    }, 500);
                }
            });
            return;
        }

        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) am.killBackgroundProcesses(a.packageName);
        } catch (Throwable ignored) {}

        if (shizukuService != null) {
            shizukuForceStop(a);
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Завершить «" + a.label + "»")
                .setMessage("В Android 15 без дополнительных прав система защищает процессы других приложений.\n\n• За 2 касания: нажмите «Открыть «Остановить»» ниже и в системном окне нажмите «Остановить».\n• Чтобы закрывать в 1 касание прямо здесь — подключите Shizuku (без root и без стирания данных, кнопка рядом с фильтрами).\n\nНастройки и данные приложения не удаляются.")
                .setPositiveButton("Открыть «Остановить»", (d, w) -> openAppSettings(a.packageName))
                .setNeutralButton("Через Shizuku", (d, w) -> onShizukuButtonPressed())
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void shizukuForceStop(final AppInfo a) {
        final ITmUserService svc = shizukuService;
        if (svc == null) return;
        Ui.toast(this, "Завершаю «" + a.label + "»…");
        io.execute(new Runnable() {
            @Override
            public void run() {
                String res = null;
                try {
                    res = svc.forceStop(a.packageName);
                } catch (Throwable t) {
                    res = "ERR:" + t.getMessage();
                }
                final String finalRes = res;
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (finalRes != null && finalRes.startsWith("OK")) {
                            Ui.toast(MainActivity.this, "✓ Завершено: " + a.label);
                            shizukuRss.remove(a.packageName);
                            a.shizukuRssKb = 0;
                            a.runningShizuku = false;
                            applyProcessFilter();
                            ui.postDelayed(new Runnable() {
                                @Override public void run() { fetchShizukuRssAsync(); }
                            }, 900);
                        } else {
                            Ui.toast(MainActivity.this, "Не удалось завершить: " + (finalRes != null ? finalRes : "нет связи с Shizuku"));
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Завершение «" + a.label + "»")
                                    .setMessage("Служба Shizuku не смогла закрыть процесс или соединение прервалось. Можно закрыть через системную кнопку «Остановить».")
                                    .setPositiveButton("Остановить в настройках", (d, w) -> openAppSettings(a.packageName))
                                    .setNegativeButton("Закрыть", null)
                                    .show();
                        }
                    }
                }, 400);
            }
        });
    }

    private void initShizuku() {
        try {
            shizukuArgs = new Shizuku.UserServiceArgs(new ComponentName(this, TmUserService.class))
                    .daemon(false)
                    .processNameSuffix("shelld")
                    .debuggable(false)
                    .version(2);

            Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener);
            Shizuku.addBinderDeadListener(shizukuBinderDeadListener);
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);

            if (hasShizukuPermission()) {
                bindShizukuServiceQuiet();
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    private boolean isShizukuRunning() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    private boolean hasShizukuPermission() {
        try {
            return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private void bindShizukuServiceQuiet() {
        if (shizukuService != null || shizukuConnecting || shizukuArgs == null || !hasShizukuPermission()) return;
        shizukuConnecting = true;
        try {
            Shizuku.bindUserService(shizukuArgs, shizukuConn);
        } catch (Throwable t) {
            shizukuConnecting = false;
            t.printStackTrace();
        }
    }

    private final Shizuku.OnBinderReceivedListener shizukuBinderReceivedListener = new Shizuku.OnBinderReceivedListener() {
        @Override
        public void onBinderReceived() {
            ui.post(new Runnable() {
                @Override public void run() {
                    updateShizukuChip();
                    if (hasShizukuPermission()) bindShizukuServiceQuiet();
                    if (currentTab == 4) selectTab(4);
                }
            });
        }
    };

    private final Shizuku.OnBinderDeadListener shizukuBinderDeadListener = new Shizuku.OnBinderDeadListener() {
        @Override
        public void onBinderDead() {
            ui.post(new Runnable() {
                @Override public void run() {
                    shizukuService = null;
                    shizukuConnecting = false;
                    clearShizukuRss();
                    updateShizukuChip();
                    if (currentTab == 0) applyProcessFilter();
                    if (currentTab == 4) selectTab(4);
                    Ui.toast(MainActivity.this, "Shizuku остановлен — работаю в обычном режиме");
                }
            });
        }
    };

    private final Shizuku.OnRequestPermissionResultListener shizukuPermissionListener = new Shizuku.OnRequestPermissionResultListener() {
        @Override
        public void onRequestPermissionResult(int requestCode, int grantResult) {
            ui.post(new Runnable() {
                @Override public void run() {
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        Ui.toast(MainActivity.this, "Разрешение получено — подключаю Shizuku…");
                        bindShizukuServiceQuiet();
                    } else {
                        Ui.toast(MainActivity.this, "Разрешение Shizuku не предоставлено");
                    }
                    updateShizukuChip();
                    if (currentTab == 4) selectTab(4);
                }
            });
        }
    };

    private final ServiceConnection shizukuConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            shizukuConnecting = false;
            if (service != null && service.pingBinder()) {
                shizukuService = ITmUserService.Stub.asInterface(service);
                updateShizukuChip();
                Ui.toast(MainActivity.this, "Shizuku активен: закрытие в 1 касание и реальная память процессов");
                fetchShizukuRssAsync();
            }
            if (currentTab == 0) applyProcessFilter();
            if (currentTab == 4) selectTab(4);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            shizukuService = null;
            shizukuConnecting = false;
            clearShizukuRss();
            updateShizukuChip();
            if (currentTab == 0) applyProcessFilter();
            if (currentTab == 4) selectTab(4);
        }
    };

    private void clearShizukuRss() {
        shizukuRss.clear();
        for (AppInfo a : allApps) {
            a.shizukuRssKb = 0;
            a.runningShizuku = false;
        }
    }

    private void updateShizukuChip() {
        if (shizukuChipBtn == null) return;
        boolean on = shizukuService != null;
        shizukuChipBtn.setText(on ? "Shizuku: ВКЛ" : (isShizukuRunning() ? "Shizuku: разрешить" : "Shizuku"));
        shizukuChipBtn.setTextColor(on ? Ui.GREEN : Ui.TEXT);
        shizukuChipBtn.setBackground(on
                ? Ui.strokeRound(this, Ui.ACCENT_BG, 6f, Ui.GREEN, 1f)
                : Ui.round(this, Ui.CARD, 6f));
    }

    private void fetchShizukuRssAsync() {
        if (shizukuService == null || shizukuFetching) return;
        final ITmUserService svc = shizukuService;
        shizukuFetching = true;
        lastShizukuFetch = System.currentTimeMillis();
        io.execute(new Runnable() {
            @Override
            public void run() {
                String raw = null;
                try {
                    raw = svc.getProcessesRss();
                } catch (Throwable ignored) {}
                final Map<String, Long> map = new HashMap<>();
                if (raw != null) {
                    String[] lines = raw.split("\n");
                    for (String line : lines) {
                        int bar = line.indexOf('|');
                        if (bar <= 0) continue;
                        try {
                            long kb = Long.parseLong(line.substring(0, bar).trim());
                            String pkg = line.substring(bar + 1).trim();
                            Long prev = map.get(pkg);
                            map.put(pkg, (prev == null ? 0 : prev) + kb);
                        } catch (Exception ignored) {}
                    }
                }
                final String rawFinal = raw;
                ui.post(new Runnable() {
                    @Override public void run() {
                        shizukuFetching = false;
                        if (rawFinal == null) return;
                        if (shizukuService != svc) return;
                        shizukuRss.clear();
                        shizukuRss.putAll(map);
                        applyRootRssToApps();
                        if (currentTab == 0) applyProcessFilter();
                    }
                });
            }
        });
    }

    private boolean isShizukuAppInstalled() {
        try {
            getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
            return true;
        } catch (Exception e) {
            return getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api") != null;
        }
    }

    private void openShizukuApp() {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } else {
                openShizukuDownload();
            }
        } catch (Exception e) {
            openShizukuDownload();
        }
    }

    private void openShizukuDownload() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Ui.toast(this, "Открой в браузере: github.com/RikkaApps/Shizuku/releases");
        }
    }

    private void onShizukuButtonPressed() {
        if (shizukuService != null) {
            new AlertDialog.Builder(this)
                    .setTitle("Shizuku подключён")
                    .setMessage("Завершение задач работает сразу, в одно нажатие (как в Windows). Память процессов — реальная (ОЗУ), а не размер файлов.\n\nПрава можно отозвать в любой момент в приложении Shizuku. После перезагрузки телефона достаточно открыть Shizuku и нажать «Запустить».")
                    .setPositiveButton("Обновить память", (d, w) -> fetchShizukuRssAsync())
                    .setNeutralButton("Открыть Shizuku", (d, w) -> openShizukuApp())
                    .setNegativeButton("Закрыть", null)
                    .show();
            return;
        }

        if (!isShizukuAppInstalled()) {
            new AlertDialog.Builder(this)
                    .setTitle("Установи Shizuku — без root и без сброса")
                    .setMessage("Shizuku — официальный инструмент с открытым кодом. Он использует штатную «Беспроводную отладку» Android и даёт Диспетчеру задач права оболочки ADB:\n\n• НЕ стирает данные и НЕ трогает загрузчик.\n• Позволяет закрывать приложения в 1 нажатие прямо здесь.\n• Показывает реальную память запущенных процессов.\n\nСкачай официальный APK Shizuku (он лежит также на странице скачивания рядом с Диспетчером), установи его и вернись сюда.")
                    .setPositiveButton("Скачать с GitHub", (d, w) -> openShizukuDownload())
                    .setNegativeButton("Закрыть", null)
                    .show();
            return;
        }

        if (!isShizukuRunning()) {
            new AlertDialog.Builder(this)
                    .setTitle("Запуск Shizuku (без компьютера)")
                    .setMessage("Делается один раз, данные не удаляются (около 2 минут):\n\n1. Нажми «Открыть Shizuku».\n2. В блоке «Запуск через беспроводную отладку» нажми «Сопряжение» и разреши перейти в настройки.\n3. В настройках включи «Беспроводную отладку» и нажми «Сопряжение устройства с кодом подтверждения».\n4. Опусти шторку уведомлений — введи 6-значный код в уведомлении Shizuku и нажми «Отправить» (или введи код в самом приложении Shizuku).\n5. Вернись в Shizuku и нажми кнопку «Запустить» (появится «Работает»).\n6. Вернись сюда и снова нажми кнопку Shizuku — разреши доступ.")
                    .setPositiveButton("Открыть Shizuku", (d, w) -> openShizukuApp())
                    .setNegativeButton("Позже", null)
                    .show();
            return;
        }

        if (!hasShizukuPermission()) {
            try {
                Shizuku.requestPermission(1001);
                Ui.toast(this, "Нажми «Разрешить» во всплывающем окне Shizuku");
            } catch (Throwable t) {
                Ui.toast(this, "Не удалось запросить разрешение: " + t.getMessage());
            }
            return;
        }

        bindShizukuServiceQuiet();
        Ui.toast(this, "Подключаюсь к Shizuku…");
    }

    private void attemptRootStopOnce(final AppInfo a) {
        Ui.toast(this, "Проверяю root-доступ…");
        io.execute(new Runnable() {
            @Override
            public void run() {
                final boolean ok = SystemMonitor.rootForceStop(a.packageName);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (ok) {
                            Ui.toast(MainActivity.this, "Процесс завершён через root: " + a.label);
                            reloadApps();
                        } else {
                            Ui.toast(MainActivity.this, "Root (su) не предоставлен — закройте через «Сведения» → «Остановить»");
                        }
                    }
                });
            }
        });
    }

    private void toggleRootMode() {
        if (rootMode) {
            rootMode = false;
            rootRss.clear();
            applyRootRssToApps();
            getSharedPreferences("tm11", MODE_PRIVATE).edit().putBoolean("rootMode", false).apply();
            Ui.toast(this, "Режим root выключен");
            selectTab(currentTab);
            return;
        }
        Ui.toast(this, "Запрашиваю root (su)… Если установлен Magisk, подтвердите запрос.");
        io.execute(new Runnable() {
            @Override
            public void run() {
                final boolean ok = SystemMonitor.checkRoot();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        rootMode = ok;
                        getSharedPreferences("tm11", MODE_PRIVATE).edit().putBoolean("rootMode", ok).apply();
                        if (ok) {
                            Ui.toast(MainActivity.this, "Root получен! Показываю реальную память процессов.");
                            fetchRootRssAsync();
                        } else {
                            Ui.toast(MainActivity.this, "Root (su) не найден или запрещён. Без root используйте кнопку «Стоп» → «Остановить».");
                        }
                        selectTab(currentTab);
                    }
                });
            }
        });
    }

    private void showAppDetails(AppInfo a) {
        StringBuilder sb = new StringBuilder();
        sb.append("Пакет: ").append(a.packageName).append("\n");
        if (!a.versionName.isEmpty()) sb.append("Версия: ").append(a.versionName).append("\n");
        sb.append("Тип: ").append(a.isSystem ? "Системное" : "Пользовательское").append("\n\n");
        sb.append("Размер APK: ").append(Ui.fmtSize(a.apkBytes)).append("\n");
        if (a.dataBytes >= 0) {
            sb.append("Данные: ").append(Ui.fmtSize(a.dataBytes)).append("\n");
            sb.append("Кэш: ").append(Ui.fmtSize(a.cacheBytes)).append("\n");
            sb.append("Всего с данными: ").append(Ui.fmtSize(a.totalBytes)).append("\n");
        } else {
            sb.append("Размер данных/кэша: требуется доступ к статистике\n");
        }
        if (a.runningInRoot || a.runningShizuku) {
            long mkb = a.runningInRoot ? a.rssKb : a.shizukuRssKb;
            sb.append("\nПроцесс выполняется, память ОЗУ (RSS): ").append(Ui.fmtSize(mkb * 1024)).append("\n");
        }
        if (a.lastUsedMs > 0) {
            sb.append("Последний запуск: ").append(Ui.timeAgo(a.lastUsedMs)).append("\n");
            sb.append("Время на экране: ").append(Ui.fmtDuration(a.fgTimeMs)).append("\n");
        }
        sb.append("Приёмник автозагрузки (BOOT_COMPLETED): ").append(a.canBoot ? "есть" : "нет");

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(a.label)
                .setMessage(sb.toString())
                .setPositiveButton("О приложении", (d, w) -> openAppSettings(a.packageName))
                .setNegativeButton("Закрыть", null);
        if (a.hasLauncher) {
            b.setNeutralButton("Открыть", (d, w) -> openApp(a));
        }
        b.show();
    }

    // ---------------- PERFORMANCE PAGE ----------------

    private void buildPerfPage() {
        TextView title = Ui.tv(this, "Производительность", 21f, Ui.TEXT, true);
        pageBox.addView(title);

        perfChipRow = Ui.hbox(this);
        renderPerfChips();
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(perfChipRow);
        pageBox.addView(hs, Ui.margins(this, -1, 40, 0, 8, 0, 4));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout content = Ui.vbox(this);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        LinearLayout graphCard = Ui.card(this);
        LinearLayout ghRow = Ui.hbox(this);
        perfGraphTitle = Ui.tv(this, "", 13f, Ui.TEXT, true);
        ghRow.addView(perfGraphTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        perfBigValue = Ui.tv(this, "—", 20f, Ui.ACCENT, true);
        ghRow.addView(perfBigValue, new LinearLayout.LayoutParams(-2, -2));
        graphCard.addView(ghRow);

        perfGraph = new GraphView(this);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 165));
        gl.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
        graphCard.addView(perfGraph, gl);

        LinearLayout axisRow = Ui.hbox(this);
        axisRow.addView(Ui.tv(this, "60 секунд назад", 10f, Ui.SUB, false), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView nowLbl = Ui.tv(this, "сейчас", 10f, Ui.SUB, false);
        axisRow.addView(nowLbl);
        graphCard.addView(axisRow);
        content.addView(graphCard);

        perfSpecsBox = Ui.vbox(this);
        content.addView(perfSpecsBox, Ui.margins(this, -1, -2, 0, 10, 0, 0));

        pageBox.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        buildPerfSpecs();
        tickPerf();
    }

    private void renderPerfChips() {
        if (perfChipRow == null) return;
        perfChipRow.removeAllViews();
        for (int i = 0; i < PERF_TABS.length; i++) {
            final int m = i;
            Button ch = Ui.chip(this, PERF_TABS[i], perfMode == i, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    perfMode = m;
                    renderPerfChips();
                    buildPerfSpecs();
                    tickPerf();
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 34));
            cp.setMargins(0, 0, Ui.dp(this, 6), 0);
            perfChipRow.addView(ch, cp);
        }
    }

    private void addSpecRow(LinearLayout card, final String key, String initial) {
        LinearLayout row = Ui.hbox(this);
        TextView l = Ui.tv(this, key, 12f, Ui.SUB, false);
        l.setPadding(0, Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = Ui.tv(this, initial, 12.5f, Ui.TEXT, false);
        v.setGravity(Gravity.END);
        v.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        row.addView(v, new LinearLayout.LayoutParams(0, -2, 1.25f));
        if (card.getChildCount() > 0) card.addView(Ui.divider(this));
        card.addView(row);
        if (key != null) specFields.put(key, v);
    }

    private void setSpec(String key, String val) {
        TextView v = specFields.get(key);
        if (v != null && val != null) v.setText(val);
    }

    private void buildPerfSpecs() {
        if (perfSpecsBox == null) return;
        perfSpecsBox.removeAllViews();
        specFields.clear();
        coreBars = null;
        coreBarVals = null;
        memSeg1 = memSeg2 = memSeg3 = null;

        LinearLayout card = Ui.card(this);
        perfSpecsBox.addView(card);

        if (perfMode == 0) {
            perfGraphTitle.setText("ЦП — загрузка процессора");
            addSpecRow(card, "Загрузка ЦП", "—");
            addSpecRow(card, "Процессор (SoC)", SystemMonitor.getCpuName());
            addSpecRow(card, "Ядер процессора", String.valueOf(SystemMonitor.getCoreCount()));
            float maxF = SystemMonitor.getMaxCpuFreqMhz();
            addSpecRow(card, "Макс. частота", maxF > 0 ? String.format(Locale.getDefault(), "%.2f ГГц", maxF / 1000.0) : "—");
            addSpecRow(card, "Источник данных", "—");
            addSpecRow(card, "Время работы", SystemMonitor.uptimeString());
            addSpecRow(card, "Архитектура", Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "—");

            LinearLayout coresCard = Ui.card(this);
            coresCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            coresCard.addView(Ui.tv(this, "Частоты ядер в реальном времени", 13f, Ui.TEXT, true));
            int n = SystemMonitor.getCoreCount();
            coreBars = new ProgressBar[n];
            coreBarVals = new TextView[n];
            int maxMhz = maxF > 0 ? (int) maxF : 2500;
            for (int i = 0; i < n; i++) {
                LinearLayout r = Ui.hbox(this);
                r.setPadding(0, Ui.dp(this, 6), 0, 0);
                TextView lbl = Ui.tv(this, "ЦП" + i, 11.5f, Ui.SUB, false);
                r.addView(lbl, Ui.margins(this, 36, -2, 0, 0, 4, 0));
                ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(maxMhz);
                bar.setPadding(0, 0, 0, 0);
                bar.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
                bar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#3A3A3A")));
                r.addView(bar, new LinearLayout.LayoutParams(0, Ui.dp(this, 8), 1f));
                TextView val = Ui.tv(this, "—", 11.5f, Ui.TEXT, false);
                val.setGravity(Gravity.END);
                r.addView(val, Ui.margins(this, 70, -2, 8, 0, 0, 0));
                coresCard.addView(r);
                coreBars[i] = bar;
                coreBarVals[i] = val;
            }
            perfSpecsBox.addView(coresCard, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        } else if (perfMode == 1) {
            perfGraphTitle.setText("Память — использование ОЗУ");
            addSpecRow(card, "Всего ОЗУ", "—");
            addSpecRow(card, "В использовании", "—");
            addSpecRow(card, "Доступно", "—");
            addSpecRow(card, "Кэш и буферы", "—");
            addSpecRow(card, "Файл подкачки (Swap)", "—");
            addSpecRow(card, "Состояние памяти", "—");
        } else if (perfMode == 2) {
            perfGraphTitle.setText("Диск — внутренняя память");
            addSpecRow(card, "Всего", "—");
            addSpecRow(card, "Использовано", "—");
            addSpecRow(card, "Свободно", "—");
            addSpecRow(card, "Состояние", "—");
            Button b = Ui.btn(this, "Открыть настройки хранилища", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { startActivity(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); }
                    catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
                }
            });
            card.addView(b, Ui.margins(this, -1, 38, 0, 10, 0, 0));
        } else if (perfMode == 3) {
            perfGraphTitle.setText("Сеть — приём и передача");
            addSpecRow(card, "Приём / передача сейчас", "—");
            addSpecRow(card, "Тип подключения", "—");
            addSpecRow(card, "Точка доступа (SSID)", "—");
            addSpecRow(card, "Скорость канала", "—");
            addSpecRow(card, "Уровень сигнала", "—");
            addSpecRow(card, "IP-адрес", "—");
            addSpecRow(card, "Диапазон Wi-Fi", "—");
            addSpecRow(card, "Принято с загрузки", "—");
            addSpecRow(card, "Передано с загрузки", "—");
        } else {
            perfGraphTitle.setText("Аккумулятор — заряд");
            addSpecRow(card, "Уровень заряда", "—");
            addSpecRow(card, "Статус", "—");
            addSpecRow(card, "Температура", "—");
            addSpecRow(card, "Напряжение", "—");
            addSpecRow(card, "Здоровье", "—");
            addSpecRow(card, "Ток батареи", "—");
            addSpecRow(card, "Энергосбережение", "—");
            addSpecRow(card, "Технология", "—");
        }
    }

    private static void pushHist(ArrayList<Float> list, float v) {
        if (list.isEmpty()) {
            for (int i = 0; i < 60; i++) list.add(v);
            return;
        }
        list.add(v);
        while (list.size() > 60) list.remove(0);
    }

    private void tickPerf() {
        if (perfGraph == null || perfBigValue == null) return;
        if (perfMode == 0) {
            float[] freqs = SystemMonitor.getCoreFreqsMhz();
            float maxF = SystemMonitor.getMaxCpuFreqMhz();
            float cpu = SystemMonitor.getCpuUsagePercent();
            boolean fromStat = cpu >= 0f;
            if (!fromStat) cpu = SystemMonitor.getCpuFreqLoadPercent(freqs, maxF);
            if (cpu < 0f) cpu = 0f;
            pushHist(histCpu, cpu);
            perfBigValue.setText(Math.round(cpu) + "%");
            perfBigValue.setTextColor(Ui.ACCENT);
            perfGraph.setData(histCpu, 100f, "100%", Ui.ACCENT);
            setSpec("Загрузка ЦП", Math.round(cpu) + "%");
            setSpec("Источник данных", fromStat ? "Счётчики ядер (/proc/stat)" : "Частоты ядер (/proc/stat закрыт)");
            setSpec("Время работы", SystemMonitor.uptimeString());
            if (coreBars != null && coreBarVals != null) {
                for (int i = 0; i < coreBars.length; i++) {
                    float mhz = i < freqs.length ? freqs[i] : 0f;
                    if (coreBars[i] != null) {
                        coreBars[i].setMax((int) (maxF > 0 ? maxF : 2500));
                        coreBars[i].setProgress((int) mhz);
                    }
                    if (coreBarVals[i] != null) {
                        if (mhz <= 0) coreBarVals[i].setText("недоступно");
                        else if (mhz >= 1000) coreBarVals[i].setText(String.format(Locale.getDefault(), "%.2f ГГц", mhz / 1000.0));
                        else coreBarVals[i].setText(Math.round(mhz) + " МГц");
                    }
                }
            }
        } else if (perfMode == 1) {
            SystemMonitor.MemorySnapshot m = SystemMonitor.getMemory(this);
            pushHist(histMem, m.percent);
            perfBigValue.setText(String.format(Locale.getDefault(), "%.1f / %.1f ГБ", m.used / 1073741824.0, m.total / 1073741824.0));
            perfBigValue.setTextColor(Ui.PURPLE);
            perfGraph.setData(histMem, 100f, "100%", Ui.PURPLE);
            setSpec("Всего ОЗУ", Ui.fmtGb(m.total));
            setSpec("В использовании", Ui.fmtGb(m.used) + " (" + m.percent + "%)");
            setSpec("Доступно", Ui.fmtGb(m.avail));
            setSpec("Кэш и буферы", Ui.fmtGb(m.cached));
            setSpec("Файл подкачки (Swap)", m.swapTotal > 0 ? Ui.fmtGb(m.swapUsed) + " из " + Ui.fmtGb(m.swapTotal) : "Отключён");
            setSpec("Состояние памяти", m.lowMemory ? "Мало памяти (система закрывает фоновые приложения)" : "Нормальное");
        } else if (perfMode == 2) {
            SystemMonitor.StorageSnapshot s = SystemMonitor.getStorage();
            pushHist(histDisk, s.percent);
            perfBigValue.setText(Ui.fmtGb(s.used) + " / " + Ui.fmtGb(s.total));
            perfBigValue.setTextColor(Ui.GREEN);
            perfGraph.setData(histDisk, 100f, "100%", Ui.GREEN);
            setSpec("Всего", Ui.fmtGb(s.total));
            setSpec("Использовано", Ui.fmtGb(s.used) + " (" + s.percent + "%)");
            setSpec("Свободно", Ui.fmtGb(s.free));
            setSpec("Состояние", s.free < 5L * 1024 * 1024 * 1024 ? "Мало свободного места — рекомендуется очистить" : "Достаточно свободного места");
        } else if (perfMode == 3) {
            SystemMonitor.NetworkSnapshot n = SystemMonitor.getNetwork(this);
            long now = System.currentTimeMillis();
            float rxMbps = 0f, txMbps = 0f;
            if (lastRx >= 0 && lastNetTime > 0 && now > lastNetTime && n.rxBytes >= lastRx && n.txBytes >= lastTx) {
                double sec = (now - lastNetTime) / 1000.0;
                rxMbps = (float) ((n.rxBytes - lastRx) * 8.0 / sec / 1_000_000.0);
                txMbps = (float) ((n.txBytes - lastTx) * 8.0 / sec / 1_000_000.0);
            }
            lastRx = n.rxBytes; lastTx = n.txBytes; lastNetTime = now;
            float peak = Math.max(rxMbps, txMbps);
            netMaxMbps = Math.max(2f, Math.max(netMaxMbps * 0.98f, peak * 1.25f));
            pushHist(histRx, rxMbps);
            pushHist(histTx, txMbps);
            perfBigValue.setText(String.format(Locale.getDefault(), "↓%.1f ↑%.1f", rxMbps, txMbps));
            perfBigValue.setTextColor(Ui.ACCENT);
            perfGraph.setData(histRx, histTx, netMaxMbps, String.format(Locale.getDefault(), "%.0f Мбит/с (синий — приём, фиолетовый — отдача)", netMaxMbps), Ui.ACCENT, Ui.PURPLE);
            setSpec("Приём / передача сейчас", String.format(Locale.getDefault(), "%.2f / %.2f Мбит/с", rxMbps, txMbps));
            setSpec("Тип подключения", n.transport);
            setSpec("Точка доступа (SSID)", n.ssid.isEmpty() ? (n.transport.equals("Wi-Fi") ? "скрыто системой (нужна геолокация)" : "—") : n.ssid);
            setSpec("Скорость канала", n.linkSpeedMbps > 0 ? n.linkSpeedMbps + " Мбит/с" : "—");
            setSpec("Уровень сигнала", n.rssi != 0 ? n.rssi + " дБм" : "—");
            setSpec("IP-адрес", n.ip);
            setSpec("Диапазон Wi-Fi", n.freqMhz > 4900 ? "5 ГГц" : n.freqMhz > 0 ? "2.4 ГГц" : "—");
            setSpec("Принято с загрузки", n.rxBytes >= 0 ? Ui.fmtSize(n.rxBytes) : "недоступно");
            setSpec("Передано с загрузки", n.txBytes >= 0 ? Ui.fmtSize(n.txBytes) : "недоступно");
        } else {
            SystemMonitor.BatterySnapshot b = SystemMonitor.getBattery(this);
            pushHist(histBat, b.level);
            perfBigValue.setText(b.level + "%");
            perfBigValue.setTextColor(b.charging ? Ui.GREEN : Ui.ACCENT);
            perfGraph.setData(histBat, 100f, "100%", b.charging ? Ui.GREEN : Ui.ACCENT);
            setSpec("Уровень заряда", b.level + "%");
            setSpec("Статус", b.status);
            setSpec("Температура", String.format(Locale.getDefault(), "%.1f °C", b.tempC));
            setSpec("Напряжение", String.format(Locale.getDefault(), "%.2f В", b.voltageV));
            setSpec("Здоровье", b.health);
            setSpec("Ток батареи", Float.isNaN(b.currentMa) ? "недоступно" : Math.round(b.currentMa) + " мА");
            setSpec("Энергосбережение", b.powerSave ? "Включено" : "Выключено");
            setSpec("Технология", b.tech);
        }
    }

    // ---------------- SYSTEM PAGE ----------------

    private void buildSystemPage() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = Ui.vbox(this);
        scroll.addView(box, new ScrollView.LayoutParams(-1, -2));

        TextView title = Ui.tv(this, "Система", 21f, Ui.TEXT, true);
        box.addView(title);

        LinearLayout hero = Ui.card(this);
        LinearLayout hr = Ui.hbox(this);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        hr.addView(icon, Ui.margins(this, 52, 52, 0, 0, 12, 0));
        LinearLayout texts = Ui.vbox(this);
        texts.addView(Ui.tv(this, Build.MANUFACTURER + " " + Build.MODEL, 17.5f, Ui.TEXT, true));
        texts.addView(Ui.tv(this, "Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")", 12.5f, Ui.ACCENT, true));
        String miui = SystemMonitor.getProp("ro.miui.ui.version.name");
        if (!miui.isEmpty()) {
            texts.addView(Ui.tv(this, "MIUI / HyperOS версия: " + miui, 12f, Ui.SUB, false));
        }
        hr.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        hero.addView(hr);
        box.addView(hero, Ui.margins(this, -1, -2, 0, 10, 0, 0));

        LinearLayout specs = Ui.card(this);
        addStatic(specs, "Модель", Build.MODEL);
        addStatic(specs, "Кодовое имя устройства", Build.DEVICE);
        addStatic(specs, "Процессор (SoC)", SystemMonitor.getCpuName());
        addStatic(specs, "Платформа", nonEmpty(SystemMonitor.getProp("ro.board.platform"), Build.BOARD));
        addStatic(specs, "Архитектура (ABI)", Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "—");
        addStatic(specs, "Ядер процессора", String.valueOf(SystemMonitor.getCoreCount()));
        addStatic(specs, "Оперативная память", Ui.fmtGb(SystemMonitor.getMemory(this).total));
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        addStatic(specs, "Экран", SystemMonitor.displayInfo(this) + " · " + dm.densityDpi + " dpi");
        addStatic(specs, "Частота обновления", String.format(Locale.getDefault(), "%.0f Гц", SystemMonitor.refreshRate(this)));
        addStatic(specs, "Версия MIUI / HyperOS", nonEmpty(SystemMonitor.getProp("ro.miui.ui.version.name"), "—"));
        addStatic(specs, "Номер сборки", Build.DISPLAY + " (" + Build.VERSION.INCREMENTAL + ")");
        addStatic(specs, "Версия ядра Linux", String.valueOf(System.getProperty("os.version")));

        LinearLayout upRow = Ui.hbox(this);
        TextView ul = Ui.tv(this, "Время работы", 12f, Ui.SUB, false);
        upRow.addView(ul, new LinearLayout.LayoutParams(0, -2, 1f));
        sysUptimeVal = Ui.tv(this, SystemMonitor.uptimeString(), 12.5f, Ui.TEXT, false);
        sysUptimeVal.setGravity(Gravity.END);
        upRow.addView(sysUptimeVal, new LinearLayout.LayoutParams(0, -2, 1.25f));
        LinearLayout upWrap = Ui.vbox(this);
        upWrap.addView(Ui.divider(this));
        upWrap.addView(upRow);
        specs.addView(upWrap);
        box.addView(specs, Ui.margins(this, -1, -2, 0, 10, 0, 0));

        LinearLayout shCard = Ui.card(this);
        boolean szOn = shizukuService != null;
        shCard.addView(Ui.tv(this, "Shizuku — права ADB без root и без сброса", 14f, Ui.TEXT, true));
        String szStatus = szOn ? "Подключён — закрытие в 1 касание и реальная память процессов активны"
                : (isShizukuRunning() ? "Служба Shizuku запущена — осталось выдать разрешение" : "Не подключён");
        TextView szSt = Ui.tv(this, szStatus, 12f, szOn ? Ui.GREEN : (isShizukuRunning() ? Ui.YELLOW : Ui.SUB), true);
        szSt.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        shCard.addView(szSt);
        TextView szDesc = Ui.tv(this, "Shizuku использует официальную «Беспроводную отладку» Android 15. Он не стирает данные, не разблокирует загрузчик и не меняет прошивку, а запущенные права полностью отключаются перезагрузкой телефона или выключением беспроводной отладки.", 11.5f, Ui.SUB, false);
        szDesc.setPadding(0, 0, 0, Ui.dp(this, 10));
        shCard.addView(szDesc);
        LinearLayout szBtns = Ui.hbox(this);
        Button szMainBtn = Ui.btn(this, szOn ? "Статус Shizuku" : "Подключить Shizuku", !szOn, new View.OnClickListener() {
            @Override public void onClick(View v) { onShizukuButtonPressed(); }
        });
        Button szOpenBtn = Ui.btn(this, "Открыть Shizuku", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openShizukuApp(); }
        });
        szBtns.addView(szMainBtn, Ui.weightMargins(1f, this, 40, 0, 0, 3, 0));
        szBtns.addView(szOpenBtn, Ui.weightMargins(1f, this, 40, 3, 0, 0, 0));
        shCard.addView(szBtns);
        box.addView(shCard, Ui.margins(this, -1, -2, 0, 10, 0, 10));

        LinearLayout rootCard = Ui.card(this);
        rootCard.addView(Ui.tv(this, "Режим root (su)", 14f, Ui.TEXT, true));
        TextView st = Ui.tv(this, rootMode ? "Включён — реальная память процессов и прямое завершение" : "Выключен — используются безопасные системные действия Android",
                12f, rootMode ? Ui.GREEN : Ui.SUB, false);
        st.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        rootCard.addView(st);
        TextView desc = Ui.tv(this, "Без root система Android 15 не даёт сторонним приложениям закрывать чужие процессы напрямую — кнопка «Стоп» открывает системное окно с кнопкой «Остановить». Если на телефоне есть root (Magisk), включите его здесь: Диспетчер задач покажет реальную память каждого запущенного процесса и сможет завершать любые процессы одним нажатием.", 11.5f, Ui.SUB, false);
        desc.setPadding(0, 0, 0, Ui.dp(this, 10));
        rootCard.addView(desc);
        Button rb = Ui.btn(this, rootMode ? "Выключить режим root" : "Проверить и включить root (su)", !rootMode, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleRootMode(); }
        });
        rootCard.addView(rb, new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
        box.addView(rootCard, Ui.margins(this, -1, -2, 0, 10, 0, 8));

        pageBox.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private String nonEmpty(String a, String fallback) {
        return a != null && !a.trim().isEmpty() ? a.trim() : fallback;
    }

    private void addStatic(LinearLayout card, String label, String value) {
        if (card.getChildCount() > 0) card.addView(Ui.divider(this));
        LinearLayout row = Ui.hbox(this);
        TextView l = Ui.tv(this, label, 12f, Ui.SUB, false);
        l.setPadding(0, Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = Ui.tv(this, value, 12.5f, Ui.TEXT, false);
        v.setGravity(Gravity.END);
        v.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        row.addView(v, new LinearLayout.LayoutParams(0, -2, 1.3f));
        card.addView(row);
    }

    // ---------------- LIST ADAPTER ----------------

    private class AppListAdapter extends BaseAdapter {
        private final Context c;
        private final int mode;
        private List<AppInfo> items = new ArrayList<>();

        AppListAdapter(Context c, int mode) {
            this.c = c;
            this.mode = mode;
        }

        void setItems(List<AppInfo> newItems) {
            this.items = newItems != null ? newItems : new ArrayList<AppInfo>();
            notifyDataSetChanged();
        }

        @Override public int getCount() { return items.size(); }
        @Override public AppInfo getItem(int position) { return items.get(position); }
        @Override public long getItemId(int position) { return items.get(position).packageName.hashCode(); }

        private class Holder {
            LinearLayout row;
            ImageView icon;
            TextView name, sub, val, valSub;
        }

        @Override
        public View getView(int position, View convertView, android.view.ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                h = new Holder();
                h.row = Ui.hbox(c);
                h.row.setPadding(Ui.dp(c, 8), Ui.dp(c, 7), Ui.dp(c, 8), Ui.dp(c, 7));

                h.icon = new ImageView(c);
                h.row.addView(h.icon, Ui.margins(c, 36, 36, 0, 0, 10, 0));

                LinearLayout mid = Ui.vbox(c);
                h.name = Ui.tv(c, "", 13.5f, Ui.TEXT, false);
                h.name.setSingleLine(true);
                h.name.setEllipsize(TextUtils.TruncateAt.END);
                h.sub = Ui.tv(c, "", 10.5f, Ui.SUB, false);
                h.sub.setSingleLine(true);
                h.sub.setEllipsize(TextUtils.TruncateAt.END);
                h.sub.setPadding(0, Ui.dp(c, 2), 0, 0);
                mid.addView(h.name);
                mid.addView(h.sub);
                h.row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));

                LinearLayout right = Ui.vbox(c);
                right.setGravity(Gravity.END);
                h.val = Ui.tv(c, "", 13f, Ui.TEXT, true);
                h.val.setSingleLine(true);
                h.valSub = Ui.tv(c, "", 10f, Ui.SUB, false);
                h.valSub.setSingleLine(true);
                right.addView(h.val);
                right.addView(h.valSub);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
                rlp.setMargins(Ui.dp(c, 8), 0, 0, 0);
                h.row.addView(right, rlp);

                convertView = h.row;
                convertView.setTag(h);
            } else {
                h = (Holder) convertView.getTag();
            }

            AppInfo a = items.get(position);
            boolean sel = selectedPkg != null && selectedPkg.equals(a.packageName);
            h.row.setBackground(sel ? Ui.selectedRowBg(c) : Ui.round(c, Color.TRANSPARENT, 6f));

            if (a.icon != null) h.icon.setImageDrawable(a.icon);
            else h.icon.setImageDrawable(c.getPackageManager().getDefaultActivityIcon());
            h.name.setText(a.label);

            if (mode == 0) {
                h.sub.setText(a.packageName);
                boolean running = a.runningInRoot || a.runningShizuku;
                long memKb = a.runningInRoot ? a.rssKb : a.shizukuRssKb;
                if (running) {
                    h.val.setText(Ui.fmtSize(memKb * 1024));
                    h.val.setTextColor(Ui.GREEN);
                    h.valSub.setText("работает · ОЗУ");
                    h.valSub.setTextColor(Ui.GREEN);
                } else if (rootMode || shizukuService != null) {
                    h.val.setText("—");
                    h.val.setTextColor(Ui.SUB);
                    h.valSub.setText("не запущено");
                    h.valSub.setTextColor(Ui.SUB);
                } else {
                    h.val.setText(Ui.fmtSize(a.totalBytes));
                    h.val.setTextColor(Ui.TEXT);
                    h.valSub.setText(a.lastUsedMs > 0 ? Ui.timeAgo(a.lastUsedMs) : (a.hasLauncher ? "приложение" : "фоновый пакет"));
                    h.valSub.setTextColor(Ui.SUB);
                }
            } else if (mode == 1) {
                h.sub.setText(a.isSystem ? "Системное · " + a.packageName : "Пользовательское · " + a.packageName);
                h.val.setText("Авто");
                h.val.setTextColor(Ui.YELLOW);
                h.valSub.setText("при запуске");
                h.valSub.setTextColor(Ui.SUB);
            } else {
                h.sub.setText((a.versionName.isEmpty() ? "" : "v" + a.versionName + " · ") + (a.isSystem ? "системное" : "установлено"));
                h.val.setText(Ui.fmtSize(a.totalBytes));
                h.val.setTextColor(Ui.TEXT);
                h.valSub.setText(a.cacheBytes >= 0 ? "кэш " + Ui.fmtSize(a.cacheBytes) : "размер");
                h.valSub.setTextColor(Ui.SUB);
            }
            return convertView;
        }
    }
}

package com.win11.taskmanager;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.TrafficStats;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class SystemMonitor {
    private SystemMonitor() {}

    private static long lastIdle = -1;
    private static long lastTotal = -1;

    private static long[] readCpuTimes() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/stat"));
            String line = br.readLine();
            if (line == null || !line.startsWith("cpu ")) return null;
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 5) return null;
            long total = 0;
            for (int i = 1; i < parts.length && i <= 8; i++) {
                total += Long.parseLong(parts[i]);
            }
            long idle = Long.parseLong(parts[4]) + (parts.length > 5 ? Long.parseLong(parts[5]) : 0);
            if (total <= 0) return null;
            return new long[]{idle, total};
        } catch (Exception e) {
            return null;
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignored) {}
        }
    }

    public static float getCpuUsagePercent() {
        long[] cur = readCpuTimes();
        if (cur == null) return -1f;
        float result = -1f;
        if (lastTotal > 0 && cur[1] > lastTotal) {
            long dTotal = cur[1] - lastTotal;
            long dIdle = cur[0] - lastIdle;
            result = (float) (100.0 * (1.0 - (double) dIdle / (double) dTotal));
            if (result < 0f) result = 0f;
            if (result > 100f) result = 100f;
        }
        lastIdle = cur[0];
        lastTotal = cur[1];
        return result;
    }

    public static int getCoreCount() {
        return Math.max(1, Runtime.getRuntime().availableProcessors());
    }

    public static float readFileFloat(String path) {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(path));
            String s = br.readLine();
            if (s == null) return 0f;
            return Float.parseFloat(s.trim());
        } catch (Exception e) {
            return 0f;
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignored) {}
        }
    }

    public static float[] getCoreFreqsMhz() {
        int n = getCoreCount();
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            float v = readFileFloat("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            if (v <= 0f) v = readFileFloat("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_cur_freq");
            out[i] = v / 1000f;
        }
        return out;
    }

    public static float getMaxCpuFreqMhz() {
        float max = 0f;
        int n = getCoreCount();
        for (int i = 0; i < n; i++) {
            float v = readFileFloat("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq") / 1000f;
            if (v <= 0f) v = readFileFloat("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_max_freq") / 1000f;
            if (v > max) max = v;
        }
        return max;
    }

    public static float getCpuFreqLoadPercent(float[] freqs, float maxFreq) {
        if (maxFreq <= 0f || freqs == null || freqs.length == 0) return -1f;
        float sum = 0f;
        int cnt = 0;
        for (float f : freqs) {
            if (f > 0f) { sum += f; cnt++; }
        }
        if (cnt == 0) return -1f;
        float pct = (sum / cnt) / maxFreq * 100f;
        if (pct > 100f) pct = 100f;
        if (pct < 0f) pct = 0f;
        return pct;
    }

    public static String getCpuName() {
        String soc = "";
        if (Build.VERSION.SDK_INT >= 31) {
            soc = Build.SOC_MODEL;
        }
        String platform = getProp("ro.board.platform");
        BufferedReader br = null;
        String hw = "";
        try {
            br = new BufferedReader(new FileReader("/proc/cpuinfo"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("Hardware")) {
                    int idx = line.indexOf(':');
                    if (idx > 0) hw = line.substring(idx + 1).trim();
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignored) {}
        }
        if (!soc.isEmpty()) {
            return (!hw.isEmpty() && !hw.equals(soc)) ? (soc + " (" + hw + ")") : soc;
        }
        if (!hw.isEmpty()) return hw;
        if (!platform.isEmpty()) return platform;
        if (Build.HARDWARE != null && !Build.HARDWARE.isEmpty()) return Build.HARDWARE;
        return Build.BOARD;
    }

    public static Map<String, Long> readMemInfoKb() {
        Map<String, Long> map = new HashMap<>();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/meminfo"));
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.replace(":", "").trim().split("\\s+");
                if (p.length >= 2) {
                    try { map.put(p[0], Long.parseLong(p[1]) * 1024L); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignored) {}
        }
        return map;
    }

    public static class MemorySnapshot {
        public long total;
        public long avail;
        public long used;
        public long cached;
        public long swapTotal;
        public long swapUsed;
        public boolean lowMemory;
        public int percent;
    }

    public static MemorySnapshot getMemory(Context c) {
        MemorySnapshot m = new MemorySnapshot();
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            m.total = mi.totalMem;
            m.avail = mi.availMem;
            m.lowMemory = mi.lowMemory;
        } catch (Exception ignored) {}
        Map<String, Long> miMap = readMemInfoKb();
        if (m.total <= 0) {
            Long mt = miMap.get("MemTotal");
            Long ma = miMap.get("MemAvailable");
            if (mt != null) m.total = mt;
            if (ma != null) m.avail = ma;
        }
        Long cached = miMap.get("Cached");
        Long buf = miMap.get("Buffers");
        if (cached != null) m.cached = cached;
        if (buf != null) m.cached += buf;
        Long st = miMap.get("SwapTotal");
        Long sf = miMap.get("SwapFree");
        if (st != null) m.swapTotal = st;
        if (st != null && sf != null) m.swapUsed = Math.max(0, st - sf);
        m.used = Math.max(0, m.total - m.avail);
        m.percent = m.total > 0 ? (int) Math.round(m.used * 100.0 / m.total) : 0;
        return m;
    }

    public static class StorageSnapshot {
        public long total;
        public long used;
        public long free;
        public int percent;
    }

    public static StorageSnapshot getStorage() {
        StorageSnapshot s = new StorageSnapshot();
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            long bs = sf.getBlockSizeLong();
            s.total = sf.getBlockCountLong() * bs;
            s.free = sf.getAvailableBlocksLong() * bs;
            s.used = Math.max(0, s.total - s.free);
            s.percent = s.total > 0 ? (int) Math.round(s.used * 100.0 / s.total) : 0;
        } catch (Exception ignored) {}
        return s;
    }

    public static class BatterySnapshot {
        public int level;
        public String status = "—";
        public String health = "—";
        public float tempC;
        public float voltageV;
        public String tech = "—";
        public float currentMa = Float.NaN;
        public boolean charging;
        public boolean powerSave;
    }

    public static BatterySnapshot getBattery(Context c) {
        BatterySnapshot b = new BatterySnapshot();
        try {
            Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                b.level = scale > 0 ? Math.round(level * 100f / scale) : Math.max(0, level);
                int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                b.charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
                String plug = plugged == BatteryManager.BATTERY_PLUGGED_AC ? "от сети" :
                        plugged == BatteryManager.BATTERY_PLUGGED_USB ? "по USB" :
                        plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS ? "беспроводная" : "";
                switch (status) {
                    case BatteryManager.BATTERY_STATUS_CHARGING:
                        b.status = "Заряжается" + (plug.isEmpty() ? "" : " (" + plug + ")");
                        break;
                    case BatteryManager.BATTERY_STATUS_DISCHARGING:
                        b.status = "Разряжается (от батареи)";
                        break;
                    case BatteryManager.BATTERY_STATUS_FULL:
                        b.status = "Полностью заряжен";
                        break;
                    case BatteryManager.BATTERY_STATUS_NOT_CHARGING:
                        b.status = "Не заряжается (подключено питание)";
                        break;
                    default:
                        b.status = "Статус неизвестен";
                }
                int health = i.getIntExtra(BatteryManager.EXTRA_HEALTH, -1);
                switch (health) {
                    case BatteryManager.BATTERY_HEALTH_GOOD: b.health = "Хорошее"; break;
                    case BatteryManager.BATTERY_HEALTH_OVERHEAT: b.health = "Перегрев"; break;
                    case BatteryManager.BATTERY_HEALTH_DEAD: b.health = "Изношено (не держит)"; break;
                    case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: b.health = "Перенапряжение"; break;
                    case BatteryManager.BATTERY_HEALTH_COLD: b.health = "Переохлаждение"; break;
                    default: b.health = "—";
                }
                b.tempC = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
                b.voltageV = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f;
                String t = i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY);
                if (t != null) b.tech = t;
            }
            BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null) {
                int cur = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (cur != Integer.MIN_VALUE) {
                    double ma = Math.abs(cur) / 1000.0;
                    if (ma > 1 && ma < 20000) b.currentMa = (float) ma;
                }
            }
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            if (pm != null) b.powerSave = pm.isPowerSaveMode();
        } catch (Exception ignored) {}
        return b;
    }

    public static class NetworkSnapshot {
        public long rxBytes = -1;
        public long txBytes = -1;
        public String transport = "Нет данных";
        public int linkSpeedMbps = 0;
        public int rssi = 0;
        public String ssid = "";
        public String ip = "—";
        public int freqMhz = 0;
    }

    public static NetworkSnapshot getNetwork(Context c) {
        NetworkSnapshot n = new NetworkSnapshot();
        n.rxBytes = TrafficStats.getTotalRxBytes();
        n.txBytes = TrafficStats.getTotalTxBytes();
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network an = cm.getActiveNetwork();
                NetworkCapabilities nc = an != null ? cm.getNetworkCapabilities(an) : null;
                if (nc == null) n.transport = "Нет подключения";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) n.transport = "Wi-Fi";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) n.transport = "Мобильная сеть";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) n.transport = "Ethernet";
                else n.transport = "Другое подключение";
            }
        } catch (Exception ignored) {}
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null) {
                    n.linkSpeedMbps = wi.getLinkSpeed();
                    n.rssi = wi.getRssi();
                    String ssid = wi.getSSID();
                    if (ssid != null && !ssid.equals("<unknown ssid>")) {
                        if (ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length() >= 2) {
                            ssid = ssid.substring(1, ssid.length() - 1);
                        }
                        n.ssid = ssid;
                    }
                    n.freqMhz = wi.getFrequency();
                    int ipInt = wi.getIpAddress();
                    if (ipInt != 0) {
                        n.ip = String.format(Locale.ROOT, "%d.%d.%d.%d",
                                (ipInt & 0xff), ((ipInt >> 8) & 0xff), ((ipInt >> 16) & 0xff), ((ipInt >> 24) & 0xff));
                    }
                }
            }
        } catch (Exception ignored) {}
        return n;
    }

    public static String uptimeString() {
        long sec = SystemClock.elapsedRealtime() / 1000;
        long d = sec / 86400;
        long h = (sec % 86400) / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        if (d > 0) return String.format(Locale.getDefault(), "%d д %02d:%02d:%02d", d, h, m, s);
        return String.format(Locale.getDefault(), "%02d:%02d:%02d", h, m, s);
    }

    public static String getProp(String key) {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"getprop", key});
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            p.waitFor(2, TimeUnit.SECONDS);
            return sb.toString().trim();
        } catch (Exception e) {
            return "";
        } finally {
            if (p != null) p.destroy();
        }
    }

    private static String runProcess(final String[] cmd, long timeoutMs) {
        ExecutorService ex = Executors.newSingleThreadExecutor();
        final Process[] holder = new Process[1];
        try {
            Future<String> future = ex.submit(new Callable<String>() {
                @Override
                public String call() throws Exception {
                    Process p = new ProcessBuilder(cmd).start();
                    holder[0] = p;
                    StringBuilder sb = new StringBuilder();
                    BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                    br.close();
                    BufferedReader err = new BufferedReader(new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8));
                    StringBuilder esb = new StringBuilder();
                    while ((line = err.readLine()) != null) esb.append(line).append('\n');
                    err.close();
                    int code = p.waitFor();
                    String out = sb.toString();
                    if (code == 0) return out;
                    return esb.length() > 0 ? ("ERR:" + esb) : null;
                }
            });
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            try {
                if (holder[0] != null) holder[0].destroy();
            } catch (Exception ignored) {}
            return null;
        } finally {
            ex.shutdownNow();
        }
    }

    public static boolean checkRoot() {
        String out = runProcess(new String[]{"su", "-c", "id"}, 5000);
        return out != null && out.contains("uid=0");
    }

    public static boolean rootForceStop(String pkg) {
        if (!pkg.matches("[a-zA-Z0-9_.]+")) return false;
        String out = runProcess(new String[]{"su", "-c", "am force-stop " + pkg}, 6000);
        return out != null && !out.startsWith("ERR:");
    }

    public static Map<String, Long> rootRssKbMap() {
        String out = runProcess(new String[]{"su", "-c", "ps -A -o RSS,ARGS"}, 6000);
        Map<String, Long> map = new HashMap<>();
        if (out == null || out.startsWith("ERR:")) return map;
        String[] lines = out.split("\n");
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] parts = t.split("\\s+");
            if (parts.length < 2) continue;
            long kb;
            try { kb = Long.parseLong(parts[0]); } catch (Exception e) { continue; }
            String name = parts[1];
            if (name.startsWith("/") || !name.contains(".")) continue;
            int colon = name.indexOf(':');
            if (colon > 0) name = name.substring(0, colon);
            if (!name.matches("[a-zA-Z0-9_.]+")) continue;
            Long prev = map.get(name);
            map.put(name, (prev == null ? 0 : prev) + kb);
        }
        return map;
    }

    public static String displayInfo(Context c) {
        try {
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            if (Build.VERSION.SDK_INT >= 30) {
                android.view.WindowMetrics wm = c.getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics();
                return wm.getBounds().width() + " × " + wm.getBounds().height() + " px";
            } else {
                ((android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
                return dm.widthPixels + " × " + dm.heightPixels + " px";
            }
        } catch (Exception e) {
            return c.getResources().getDisplayMetrics().widthPixels + " × " + c.getResources().getDisplayMetrics().heightPixels + " px";
        }
    }

    public static float refreshRate(Context c) {
        try {
            android.view.WindowManager wmgr = (android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            return wmgr.getDefaultDisplay().getRefreshRate();
        } catch (Exception e) {
            return 60f;
        }
    }

    public static boolean fileExistsExecutable(String path) {
        try {
            File f = new File(path);
            return f.exists() && f.canExecute();
        } catch (Exception e) {
            return false;
        }
    }
}

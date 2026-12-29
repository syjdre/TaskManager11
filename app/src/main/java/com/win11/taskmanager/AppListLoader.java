package com.win11.taskmanager;

import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AppListLoader {
    private AppListLoader() {}

    public static class Result {
        public List<AppInfo> all = new ArrayList<>();
        public List<AppInfo> boot = new ArrayList<>();
    }

    @SuppressWarnings("deprecation")
    public static Result load(Context context) {
        Context appCtx = context.getApplicationContext();
        PackageManager pm = appCtx.getPackageManager();
        Result res = new Result();

        Set<String> launchers = new HashSet<>();
        try {
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
            for (ResolveInfo ri : ris) {
                if (ri.activityInfo != null) launchers.add(ri.activityInfo.packageName);
            }
        } catch (Exception ignored) {}

        Set<String> bootPkgs = new HashSet<>();
        String[] bootActions = {Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON"};
        for (String act : bootActions) {
            try {
                List<ResolveInfo> brs = pm.queryBroadcastReceivers(new Intent(act), 0);
                for (ResolveInfo ri : brs) {
                    if (ri.activityInfo != null) bootPkgs.add(ri.activityInfo.packageName);
                }
            } catch (Exception ignored) {}
        }

        Map<String, Long[]> usageMap = queryUsageMap(appCtx);

        List<ApplicationInfo> apps;
        try {
            apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
        } catch (Exception e) {
            apps = new ArrayList<>();
        }

        boolean useStats = Ui.hasUsagePermission(appCtx);

        for (ApplicationInfo ai : apps) {
            try {
                AppInfo info = new AppInfo();
                info.packageName = ai.packageName;
                CharSequence lbl = null;
                try { lbl = pm.getApplicationLabel(ai); } catch (Exception ignored) {}
                info.label = lbl != null ? lbl.toString() : ai.packageName;
                info.isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                info.hasLauncher = launchers.contains(ai.packageName);
                info.canBoot = bootPkgs.contains(ai.packageName);

                try { info.icon = pm.getApplicationIcon(ai); } catch (Exception ignored) {}

                long sz = 0;
                try {
                    File f = new File(ai.sourceDir);
                    if (f.exists()) sz += f.length();
                    if (ai.splitSourceDirs != null) {
                        for (String sd : ai.splitSourceDirs) {
                            File sf = new File(sd);
                            if (sf.exists()) sz += sf.length();
                        }
                    }
                } catch (Exception ignored) {}
                info.apkBytes = sz;
                info.totalBytes = sz;

                try {
                    PackageInfo pi = pm.getPackageInfo(ai.packageName, 0);
                    info.versionName = pi.versionName != null ? pi.versionName : "";
                } catch (Exception ignored) {}

                Long[] u = usageMap.get(ai.packageName);
                if (u != null) {
                    info.lastUsedMs = u[0];
                    info.fgTimeMs = u[1];
                }

                if (useStats) {
                    queryStorageStatsInto(appCtx, info);
                }

                res.all.add(info);
                if (info.canBoot) res.boot.add(info);
            } catch (Exception ignored) {}
        }

        Comparator<AppInfo> nameCmp = new Comparator<AppInfo>() {
            @Override
            public int compare(AppInfo a, AppInfo b) {
                return a.label.toLowerCase(Locale.getDefault()).compareTo(b.label.toLowerCase(Locale.getDefault()));
            }
        };
        java.util.Collections.sort(res.all, nameCmp);
        java.util.Collections.sort(res.boot, nameCmp);
        return res;
    }

    private static Map<String, Long[]> queryUsageMap(Context c) {
        Map<String, Long[]> map = new HashMap<>();
        if (!Ui.hasUsagePermission(c)) return map;
        try {
            UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            List<UsageStats> list = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 7L * 86400_000L, now);
            if (list != null) {
                for (UsageStats u : list) {
                    map.put(u.getPackageName(), new Long[]{u.getLastTimeUsed(), u.getTotalTimeInForeground()});
                }
            }
        } catch (Exception ignored) {}
        return map;
    }

    private static void queryStorageStatsInto(Context c, AppInfo info) {
        try {
            StorageStatsManager ssm = (StorageStatsManager) c.getSystemService(Context.STORAGE_STATS_SERVICE);
            if (ssm == null) return;
            UUID uuid = getPrimaryUuid(c);
            int userId = (int) (android.os.Process.myUid() / 100000);
            StorageStats ss = ssm.queryStatsForPackage(uuid, info.packageName, userId);
            info.dataBytes = ss.getDataBytes();
            info.cacheBytes = ss.getCacheBytes();
            info.totalBytes = ss.getAppBytes() + ss.getDataBytes() + ss.getCacheBytes();
        } catch (Throwable ignored) {}
    }

    private static UUID getPrimaryUuid(Context c) {
        try {
            StorageManager sm = (StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
            StorageVolume vol = sm.getPrimaryStorageVolume();
            String u = vol != null ? vol.getUuid() : null;
            if (u != null) return UUID.fromString(u);
            return StorageManager.UUID_DEFAULT;
        } catch (Exception e) {
            return StorageManager.UUID_DEFAULT;
        }
    }
}

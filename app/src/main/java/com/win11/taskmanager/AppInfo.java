package com.win11.taskmanager;

import android.graphics.drawable.Drawable;

public class AppInfo {
    public String packageName = "";
    public String label = "";
    public String versionName = "";
    public Drawable icon = null;
    public boolean isSystem = false;
    public boolean hasLauncher = false;
    public boolean canBoot = false;
    public long apkBytes = 0;
    public long totalBytes = 0;
    public long dataBytes = -1;
    public long cacheBytes = -1;
    public long lastUsedMs = 0;
    public long fgTimeMs = 0;
    public long rssKb = 0;
    public boolean runningInRoot = false;
    public boolean runningShizuku = false;
    public long shizukuRssKb = 0;

    public boolean hasRealSize() {
        return dataBytes >= 0;
    }
}

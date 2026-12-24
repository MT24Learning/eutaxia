package io.github.mt24learning.eutaxia;

import android.app.AppOpsManager;
import android.app.usage.StorageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.Environment;
import android.os.Process;
import android.os.storage.StorageManager;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Answers the questions of Scan on a real phone. */
class ThisPhone implements Scan.Phone {
    private final Context context;
    private final PackageManager apps;
    private final Map<String, Boolean> known = new HashMap<>();

    ThisPhone(Context context) {
        this.context = context;
        apps = context.getPackageManager();
    }

    static File storage() {
        return Environment.getExternalStorageDirectory();
    }

    static boolean mayLook(Context context) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public boolean hasApp(String id) {
        Boolean has = known.get(id);
        if (has == null) {
            try {
                apps.getApplicationInfo(id, PackageManager.MATCH_UNINSTALLED_PACKAGES);
                has = true;
            } catch (PackageManager.NameNotFoundException gone) {
                has = false;
            }
            known.put(id, has);
        }
        return has;
    }

    @Override
    public String appName(String id) {
        try {
            return apps.getApplicationInfo(id, 0).loadLabel(apps).toString();
        } catch (PackageManager.NameNotFoundException gone) {
            return id;
        }
    }

    @Override
    public boolean alreadyInstalled(File installer) {
        PackageInfo inside = apps.getPackageArchiveInfo(installer.getPath(), 0);
        if (inside == null) return false;
        try {
            return versionOf(apps.getPackageInfo(inside.packageName, 0)) >= versionOf(inside);
        } catch (PackageManager.NameNotFoundException notInstalled) {
            return false;
        }
    }

    private static long versionOf(PackageInfo app) {
        return Build.VERSION.SDK_INT >= 28 ? app.getLongVersionCode() : app.versionCode;
    }

    @Override
    public boolean playable(File media) {
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(media.getPath(), size);
        if (size.outWidth > 0) return true;
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(media.getPath());
            return reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) != null;
        } catch (RuntimeException unreadable) { // how the reader reports a file that holds nothing
            return false;
        } finally {
            close(reader);
        }
    }

    private static void close(MediaMetadataRetriever reader) {
        try {
            reader.release();
        } catch (IOException | RuntimeException alreadyClosed) {
            // nothing left to close
        }
    }

    @Override
    public void progress(int files) {}

    long total() {
        try {
            return context.getSystemService(StorageStatsManager.class).getTotalBytes(StorageManager.UUID_DEFAULT);
        } catch (IOException noStorage) {
            return storage().getTotalSpace();
        }
    }

    long free() {
        return storage().getUsableSpace();
    }

    // ---------- What apps keep within themselves ----------

    boolean maySeeSizes() {
        AppOpsManager allowed = context.getSystemService(AppOpsManager.class);
        return allowed.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    private static final class Cache {
        String id, name;
        long size;
    }

    /** JSON: {seen: whether the sizes may be seen, size, apps: [{id, name, size}]}, the largest first. */
    String inside(Map<String, Long> cacheOutside) {
        if (!maySeeSizes()) return "{\"seen\":false,\"size\":0,\"apps\":[]}";
        StorageStatsManager stats = context.getSystemService(StorageStatsManager.class);
        List<Cache> caches = new ArrayList<>();
        long sum = 0;
        for (ApplicationInfo app : apps.getInstalledApplications(0)) {
            if (app.packageName.equals(context.getPackageName())) continue;
            try {
                long size = stats.queryStatsForPackage(StorageManager.UUID_DEFAULT, app.packageName, Process.myUserHandle()).getCacheBytes();
                Long outside = cacheOutside.get(app.packageName); // listed among the files already
                if (outside != null) size -= outside;
                if (size < 1_000_000) continue;
                Cache cache = new Cache();
                cache.id = app.packageName;
                cache.name = app.loadLabel(apps).toString();
                cache.size = size;
                caches.add(cache);
                sum += size;
            } catch (PackageManager.NameNotFoundException | IOException | SecurityException noAnswer) {
                // an app that will not say is left out
            }
        }
        Collections.sort(caches, new Comparator<Cache>() {
            @Override
            public int compare(Cache a, Cache b) {
                return Long.compare(b.size, a.size);
            }
        });
        StringBuilder out = new StringBuilder("{\"seen\":true,\"size\":").append(sum).append(",\"apps\":[");
        for (int i = 0; i < Math.min(caches.size(), 40); i++) {
            Cache cache = caches.get(i);
            out.append(i == 0 ? "" : ",").append("{\"id\":").append(Report.quote(cache.id)).append(",\"name\":").append(Report.quote(cache.name))
                    .append(",\"size\":").append(cache.size).append('}');
        }
        return out.append("]}").toString();
    }
}

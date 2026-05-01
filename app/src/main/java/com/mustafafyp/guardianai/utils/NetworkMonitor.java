package com.mustafafyp.guardianai.utils;

import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.os.RemoteException;
import android.util.Log;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class NetworkMonitor {
    private static final String TAG = "NetworkMonitor";

    // Track baseline (last 24 hours average)
    private static Map<Integer, Long> previousUsageMap = new HashMap<>();

    public static void checkNetworkAnomalies(Context context) {
        NetworkStatsManager networkStatsManager = (NetworkStatsManager) context.getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) return;

        PackageManager packageManager = context.getPackageManager();
        List<ApplicationInfo> packages = packageManager.getInstalledApplications(PackageManager.GET_META_DATA);

        Calendar calendar = Calendar.getInstance();
        long endTime = calendar.getTimeInMillis();
        calendar.add(Calendar.DAY_OF_MONTH, -1);
        long startTime = calendar.getTimeInMillis();

        try {
            NetworkStats.Bucket bucket = new NetworkStats.Bucket();
            NetworkStats networkStats = networkStatsManager.querySummary(ConnectivityManager.TYPE_WIFI, "", startTime, endTime);

            Map<Integer, Long> currentUsageMap = new HashMap<>();

            while (networkStats.hasNextBucket()) {
                networkStats.getNextBucket(bucket);
                int uid = bucket.getUid();
                long totalBytes = bucket.getRxBytes() + bucket.getTxBytes();
                
                // Only consider background state if possible, though bucket.getState() works on API 21+
                if (bucket.getState() == NetworkStats.Bucket.STATE_DEFAULT) {
                    currentUsageMap.put(uid, currentUsageMap.getOrDefault(uid, 0L) + totalBytes);
                }
            }
            networkStats.close();

            // Mobile Data
            NetworkStats mobileStats = networkStatsManager.querySummary(ConnectivityManager.TYPE_MOBILE, null, startTime, endTime);
            while (mobileStats.hasNextBucket()) {
                mobileStats.getNextBucket(bucket);
                int uid = bucket.getUid();
                long totalBytes = bucket.getRxBytes() + bucket.getTxBytes();
                if (bucket.getState() == NetworkStats.Bucket.STATE_DEFAULT) {
                    currentUsageMap.put(uid, currentUsageMap.getOrDefault(uid, 0L) + totalBytes);
                }
            }
            mobileStats.close();

            // Check for spikes
            for (Map.Entry<Integer, Long> entry : currentUsageMap.entrySet()) {
                int uid = entry.getKey();
                long currentBytes = entry.getValue();

                if (previousUsageMap.containsKey(uid)) {
                    long previousBytes = previousUsageMap.get(uid);
                    if (previousBytes > 0 && currentBytes > (previousBytes * 3)) { // 200% spike means current is 3x previous
                        String appName = getAppNameByUid(packageManager, uid);
                        Log.w(TAG, "Unusual data spike detected for " + appName);
                        AlertDispatcher.dispatchAlert(context, "Network Anomaly", "Unusual data transfer spike detected in app: " + appName);
                    }
                }
            }

            // Update baseline
            previousUsageMap.clear();
            previousUsageMap.putAll(currentUsageMap);

        } catch (RemoteException e) {
            Log.e(TAG, "Error querying network stats", e);
        } catch (SecurityException e) {
            Log.e(TAG, "Permission denied for network stats. Please grant PACKAGE_USAGE_STATS", e);
        }
    }

    private static String getAppNameByUid(PackageManager pm, int uid) {
        String[] packages = pm.getPackagesForUid(uid);
        if (packages != null && packages.length > 0) {
            try {
                ApplicationInfo appInfo = pm.getApplicationInfo(packages[0], 0);
                return pm.getApplicationLabel(appInfo).toString();
            } catch (PackageManager.NameNotFoundException e) {
                return packages[0];
            }
        }
        return "Unknown App";
    }
}

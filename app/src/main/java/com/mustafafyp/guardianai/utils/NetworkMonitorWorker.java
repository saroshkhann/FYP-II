package com.mustafafyp.guardianai.utils;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

public class NetworkMonitorWorker extends Worker {

    public NetworkMonitorWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        NetworkMonitor.checkNetworkAnomalies(getApplicationContext());
        return Result.success();
    }
}

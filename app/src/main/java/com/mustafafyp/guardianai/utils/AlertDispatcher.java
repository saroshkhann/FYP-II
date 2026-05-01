package com.mustafafyp.guardianai.utils;

import android.content.Context;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.mustafafyp.guardianai.models.Alert;

public class AlertDispatcher {
    private static final String TAG = "AlertDispatcher";

    public static void dispatchAlert(Context context, String title, String message) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Log.e(TAG, "No user logged in, cannot dispatch alert.");
            return;
        }

        DatabaseReference alertsRef = FirebaseDatabase.getInstance().getReference("users")
                .child("childs")
                .child(user.getUid())
                .child("alerts");

        String alertId = alertsRef.push().getKey();
        if (alertId != null) {
            Alert alert = new Alert(title, message, System.currentTimeMillis());
            alertsRef.child(alertId).setValue(alert).addOnCompleteListener(task -> {
                if (task.isSuccessful()) {
                    Log.d(TAG, "Alert dispatched successfully: " + title);
                } else {
                    Log.e(TAG, "Failed to dispatch alert", task.getException());
                }
            });
        }
    }
}

package com.mustafafyp.guardianai.services;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.List;

public class ContentFilterAccessibilityService extends AccessibilityService {
    private static final String TAG = "ContentFilterAccServ";
    private List<String> restrictedKeywords = new ArrayList<>();
    private DatabaseReference databaseReference;
    private ValueEventListener keywordListener;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        Log.d(TAG, "Accessibility Service Connected");
        fetchRestrictedKeywords();
    }

    private void fetchRestrictedKeywords() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        databaseReference = FirebaseDatabase.getInstance().getReference("users").child("childs").child(user.getUid()).child("restricted_keywords");
        
        keywordListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                restrictedKeywords.clear();
                for (DataSnapshot dataSnapshot : snapshot.getChildren()) {
                    String keyword = dataSnapshot.getValue(String.class);
                    if (keyword != null) {
                        restrictedKeywords.add(keyword.toLowerCase());
                    }
                }
                Log.d(TAG, "Fetched " + restrictedKeywords.size() + " keywords.");
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to fetch keywords", error.toException());
            }
        };
        databaseReference.addValueEventListener(keywordListener);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || restrictedKeywords.isEmpty()) return;

        int eventType = event.getEventType();
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            CharSequence text = event.getText() != null ? event.getText().toString() : "";
            CharSequence contentDescription = event.getContentDescription() != null ? event.getContentDescription() : "";
            
            String screenText = (text.toString() + " " + contentDescription.toString()).toLowerCase();
            
            for (String keyword : restrictedKeywords) {
                if (screenText.contains(keyword)) {
                    Log.w(TAG, "Restricted keyword detected: " + keyword);
                    performGlobalAction(GLOBAL_ACTION_HOME); // Navigate home
                    com.mustafafyp.guardianai.utils.AlertDispatcher.dispatchAlert(getApplicationContext(), "Restricted Content", "Restricted keyword detected: " + keyword);
                    break;
                }
            }
        }
    }

    @Override
    public void onInterrupt() {
        Log.d(TAG, "Service Interrupted");
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (databaseReference != null && keywordListener != null) {
            databaseReference.removeEventListener(keywordListener);
        }
    }
}

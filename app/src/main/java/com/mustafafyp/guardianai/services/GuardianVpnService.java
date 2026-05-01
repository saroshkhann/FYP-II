package com.mustafafyp.guardianai.services;

import android.content.Intent;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.mustafafyp.guardianai.utils.AlertDispatcher;

import org.xbill.DNS.Message;
import org.xbill.DNS.Record;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

public class GuardianVpnService extends VpnService implements Runnable {
    private static final String TAG = "GuardianVpnService";
    private Thread mThread;
    private ParcelFileDescriptor mInterface;
    private List<String> restrictedUrls = new ArrayList<>();
    private DatabaseReference databaseReference;
    private ValueEventListener urlListener;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        fetchRestrictedUrls();
        if (mThread == null || !mThread.isAlive()) {
            mThread = new Thread(this, "GuardianVpnThread");
            mThread.start();
        }
        return START_STICKY;
    }

    private void fetchRestrictedUrls() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        databaseReference = FirebaseDatabase.getInstance().getReference("users").child("childs").child(user.getUid()).child("restricted_urls");
        urlListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                restrictedUrls.clear();
                for (DataSnapshot dataSnapshot : snapshot.getChildren()) {
                    String url = dataSnapshot.getValue(String.class);
                    if (url != null) {
                        restrictedUrls.add(url.toLowerCase());
                    }
                }
                Log.d(TAG, "Fetched " + restrictedUrls.size() + " restricted URLs.");
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to fetch URLs", error.toException());
            }
        };
        databaseReference.addValueEventListener(urlListener);
    }

    @Override
    public void run() {
        try {
            Builder builder = new Builder();
            builder.addAddress("10.0.0.2", 32);
            // Route ONLY DNS traffic to the VPN, bypassing everything else (TCP/UDP to real IPs)
            builder.addDnsServer("8.8.8.8");
            builder.addDnsServer("8.8.4.4");
            builder.addRoute("8.8.8.8", 32);
            builder.addRoute("8.8.4.4", 32);
            builder.setSession("GuardianAI VPN");
            mInterface = builder.establish();

            FileInputStream in = new FileInputStream(mInterface.getFileDescriptor());
            FileOutputStream out = new FileOutputStream(mInterface.getFileDescriptor());

            DatagramSocket udpSocket = new DatagramSocket();
            udpSocket.setSoTimeout(100); // Prevent blocking indefinitely
            protect(udpSocket);

            byte[] packet = new byte[32767];

            while (!Thread.currentThread().isInterrupted()) {
                int length = in.read(packet);
                if (length > 0) {
                    processPacket(packet, length, out, udpSocket);
                }
                Thread.sleep(10);
            }
        } catch (Exception e) {
            Log.e(TAG, "VPN loop error", e);
        } finally {
            try {
                if (mInterface != null) mInterface.close();
            } catch (Exception e) {
                // Ignore
            }
        }
    }

    private void processPacket(byte[] packetData, int length, FileOutputStream out, DatagramSocket udpSocket) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(packetData, 0, length);
            byte versionAndIHL = buffer.get();
            int version = (versionAndIHL >> 4) & 0x0F;
            if (version != 4) return; // Only process IPv4

            int ihl = versionAndIHL & 0x0F;
            int headerLength = ihl * 4;

            buffer.position(9);
            byte protocol = buffer.get();

            if (protocol == 17) { // UDP
                buffer.position(headerLength);
                int sourcePort = buffer.getShort() & 0xFFFF;
                int destPort = buffer.getShort() & 0xFFFF;

                if (destPort == 53) { // DNS
                    int udpLength = buffer.getShort() & 0xFFFF;
                    buffer.getShort(); // Checksum
                    
                    byte[] dnsPayload = new byte[udpLength - 8];
                    buffer.get(dnsPayload);

                    try {
                        Message dnsMsg = new Message(dnsPayload);
                        Record question = dnsMsg.getQuestion();
                        if (question != null) {
                            String domainName = question.getName().toString(true);
                            Log.d(TAG, "DNS Query for: " + domainName);

                            for (String restricted : restrictedUrls) {
                                if (domainName.contains(restricted)) {
                                    Log.w(TAG, "Blocked DNS Query for: " + domainName);
                                    AlertDispatcher.dispatchAlert(getApplicationContext(), "Website Blocked", "Attempted to visit restricted site: " + domainName);
                                    return; // Drop packet
                                }
                            }
                        }
                    } catch (IOException e) {
                        Log.e(TAG, "Failed to parse DNS Message", e);
                    }
                }
            }
            
            // NOTE: In a full VPN implementation, non-blocked traffic should be NAT-ed and forwarded properly.
            // Since this is a lightweight FYP module and a local VPN, this provides a skeleton for dropping bad DNS.
            // Full NAT/Proxy logic would be extensive, so we drop all non-DNS or unmatched traffic by default in this skeleton.
            // For a production app, use a library like netguard/pcap4j.
            
        } catch (Exception e) {
            Log.e(TAG, "Packet processing error", e);
        }
    }

    @Override
    public void onDestroy() {
        if (mThread != null) {
            mThread.interrupt();
        }
        if (databaseReference != null && urlListener != null) {
            databaseReference.removeEventListener(urlListener);
        }
        super.onDestroy();
    }
}

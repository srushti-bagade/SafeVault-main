package com.example.safevault;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_PERMISSIONS = 100;
    private static final String TARGET_NUMBER = "8217650861"; // SOS number
    private static final String WHATSAPP_NUMBER = "918217650861";
    private MediaRecorder mediaRecorder;
    private String audioFilePath;
    private LocationManager locationManager;
    private String currentLocation = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button sosButton = findViewById(R.id.sosButton);

        // Ask for permissions
        ActivityCompat.requestPermissions(this, new String[]{
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.SEND_SMS,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                Manifest.permission.READ_EXTERNAL_STORAGE
        }, REQUEST_PERMISSIONS);

        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);

        sosButton.setOnClickListener(v -> startSOS());
    }

    // --- Start SOS sequence ---
    private void startSOS() {
        Toast.makeText(this, "Recording 10-sec SOS message...", Toast.LENGTH_SHORT).show();
        startRecording();

        new Handler().postDelayed(() -> {
            stopRecording();
            fetchLocationThenSendSOS();
        }, 5000);
    }

    // --- Recording ---
    private void startRecording() {
        try {
            File audioDir = new File(getExternalFilesDir(Environment.DIRECTORY_MUSIC), "sos_audio");
            if (!audioDir.exists()) audioDir.mkdirs();

            audioFilePath = new File(audioDir, "sos_recording.m4a").getAbsolutePath();

            mediaRecorder = new MediaRecorder();
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setOutputFile(audioFilePath);
            mediaRecorder.prepare();
            mediaRecorder.start();
        } catch (IOException e) {
            Toast.makeText(this, "Recording failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void stopRecording() {
        try {
            mediaRecorder.stop();
            mediaRecorder.release();
            mediaRecorder = null;
            Toast.makeText(this, "Voice recorded successfully!", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // --- Location + SOS ---
    private void fetchLocationThenSendSOS() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                        != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Location permission not granted", Toast.LENGTH_SHORT).show();
            startSOSSequence("Location unavailable");
            return;
        }

        Toast.makeText(this, "Fetching current location...", Toast.LENGTH_SHORT).show();

        Location lastKnown = null;
        try {
            lastKnown = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (lastKnown == null) {
                lastKnown = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            }
        } catch (Exception ignored) {}

        // Use last known instantly if present
        if (lastKnown != null) {
            currentLocation = "https://maps.google.com/?q=" +
                    lastKnown.getLatitude() + "," + lastKnown.getLongitude();
            Toast.makeText(this, "Using last known location!", Toast.LENGTH_SHORT).show();
            startSOSSequence(currentLocation);
            return;
        }

        // Try fetching fresh location
        try {
            locationManager.requestSingleUpdate(LocationManager.GPS_PROVIDER, new LocationListener() {
                @Override
                public void onLocationChanged(@NonNull Location location) {
                    currentLocation = "https://maps.google.com/?q=" +
                            location.getLatitude() + "," + location.getLongitude();
                    Toast.makeText(MainActivity.this, "Fresh location fetched!", Toast.LENGTH_SHORT).show();
                    startSOSSequence(currentLocation);
                }
            }, null);
        } catch (Exception e) {
            Toast.makeText(this, "GPS error — trying network provider", Toast.LENGTH_SHORT).show();
            try {
                locationManager.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, new LocationListener() {
                    @Override
                    public void onLocationChanged(@NonNull Location location) {
                        currentLocation = "https://maps.google.com/?q=" +
                                location.getLatitude() + "," + location.getLongitude();
                        Toast.makeText(MainActivity.this, "Network location fetched!", Toast.LENGTH_SHORT).show();
                        startSOSSequence(currentLocation);
                    }
                }, null);
            } catch (Exception ex) {
                startSOSSequence("Location unavailable");
            }
        }

        // Timeout fallback (wait 12 sec)
        new Handler().postDelayed(() -> {
            if (currentLocation == null) {
                Toast.makeText(this, "GPS timeout — using last known if possible", Toast.LENGTH_SHORT).show();
                Location last = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                if (last != null) {
                    currentLocation = "https://maps.google.com/?q=" +
                            last.getLatitude() + "," + last.getLongitude();
                } else {
                    currentLocation = "Location unavailable";
                }
                startSOSSequence(currentLocation);
            }
        }, 12000);
    }

    // --- SOS Sequence (WhatsApp -> SMS -> Call) ---
    private void startSOSSequence(String location) {
        sendViaWhatsApp(location);

        new Handler().postDelayed(() -> {
            openSMSApp(location);
        }, 4000);

        new Handler().postDelayed(() -> {
            makeCall();
        }, 9000);
    }

    // --- Open SMS app with message ready ---
    private void openSMSApp(String location) {
        try {
            String message = "⚠️ I am in danger! Please help.\n📍 My location: " + location;
            Uri smsUri = Uri.parse("smsto:" + TARGET_NUMBER);
            Intent smsIntent = new Intent(Intent.ACTION_SENDTO, smsUri);
            smsIntent.putExtra("sms_body", message);
            smsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(smsIntent);
            Toast.makeText(this, "SMS app opened — tap Send manually.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to open SMS app: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // --- WhatsApp share with audio + location ---
    private void sendViaWhatsApp(String location) {
        File audioFile = new File(audioFilePath);
        if (!audioFile.exists()) {
            Toast.makeText(this, "Audio file not found!", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            Uri fileUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".provider",
                    audioFile
            );

            String message = "⚠ SOS Alert! I am in danger.\n📍 My location: " + location;

            Intent sendIntent = new Intent(Intent.ACTION_SEND);
            sendIntent.setType("audio/m4a");
            sendIntent.putExtra(Intent.EXTRA_STREAM, fileUri);
            sendIntent.putExtra(Intent.EXTRA_TEXT, message);
            sendIntent.setPackage("com.whatsapp");
            sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            sendIntent.putExtra("jid", WHATSAPP_NUMBER + "@s.whatsapp.net");

            startActivity(sendIntent);
            Toast.makeText(this, "Voice & location sent via WhatsApp.", Toast.LENGTH_SHORT).show();

        } catch (Exception e) {
            Toast.makeText(this, "Failed to send via WhatsApp.", Toast.LENGTH_SHORT).show();
            e.printStackTrace();
        }
    }

    // --- Make phone call ---
    private void makeCall() {
        new Handler().postDelayed(() -> {
            Intent callIntent = new Intent(Intent.ACTION_CALL);
            callIntent.setData(Uri.parse("tel:" + TARGET_NUMBER));
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
                    == PackageManager.PERMISSION_GRANTED) {
                startActivity(callIntent);
            } else {
                Toast.makeText(this, "Call permission not granted!", Toast.LENGTH_SHORT).show();
            }
        }, 6000);
    }
}

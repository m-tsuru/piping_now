package com.sasakulab.pro3_j20125_pipingnow;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class SettingsActivity extends AppCompatActivity {

    private EditText editTextHostname;
    private EditText editTextTimeout;
    private EditText editTextDeviceName;
    private Button buttonSave;
    private Button buttonCancel;

    private SharedPreferences preferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        preferences = getSharedPreferences("PipingNowSettings", MODE_PRIVATE);

        initUI();
        loadSettings();
    }

    private void initUI() {
        editTextHostname = findViewById(R.id.editTextHostname);
        editTextTimeout = findViewById(R.id.editTextTimeout);
        editTextDeviceName = findViewById(R.id.editTextDeviceName);
        buttonSave = findViewById(R.id.buttonSave);
        buttonCancel = findViewById(R.id.buttonCancel);

        buttonSave.setOnClickListener(v -> saveSettings());
        buttonCancel.setOnClickListener(v -> finish());
    }

    private void loadSettings() {
        // デフォルト値を設定
        String defaultHostname = "https://p.sasakulab.com/";
        int defaultTimeout = 30000; // 30秒
        String defaultDeviceName = getDeviceName(); // 端末名を取得

        // 保存された設定を読み込み
        String hostname = preferences.getString("hostname", defaultHostname);
        int timeout = preferences.getInt("timeout", defaultTimeout);
        String deviceName = preferences.getString("device_name", defaultDeviceName);

        // UIに設定
        editTextHostname.setText(hostname);
        editTextTimeout.setText(String.valueOf(timeout / 1000)); // 秒単位で表示
        editTextDeviceName.setText(deviceName);
    }

    private String getDeviceName() {
        // 端末名を取得（複数の方法を試す）
        String deviceName = null;

        // 1. Bluetooth設定の端末名を取得を試す
        try {
            deviceName = Settings.Global.getString(getContentResolver(), "device_name");
        } catch (Exception e) {
            // 権限がない場合など
        }

        // 2. システムプロパティの端末名を試す
        if (deviceName == null || deviceName.trim().isEmpty()) {
            try {
                deviceName = Settings.Secure.getString(getContentResolver(), "bluetooth_name");
            } catch (Exception e) {
                // 権限がない場合など
            }
        }

        // 3. デバイスモデル名を使用
        if (deviceName == null || deviceName.trim().isEmpty()) {
            deviceName = Build.MODEL;
        }

        // 4. 最終的にはデフォルト名
        if (deviceName == null || deviceName.trim().isEmpty()) {
            deviceName = "PipingSender";
        }

        // Bluetooth名として適切な文字数に制限
        if (deviceName.length() > 20) {
            deviceName = deviceName.substring(0, 20);
        }

        return deviceName;
    }

    private void saveSettings() {
        try {
            String hostname = editTextHostname.getText().toString().trim();
            String timeoutStr = editTextTimeout.getText().toString().trim();
            String deviceName = editTextDeviceName.getText().toString().trim();

            // 入力値の検証
            if (hostname.isEmpty()) {
                Toast.makeText(this, "ホスト名を入力してください", Toast.LENGTH_SHORT).show();
                return;
            }

            if (!hostname.startsWith("http://") && !hostname.startsWith("https://")) {
                Toast.makeText(this, "ホスト名はhttp://またはhttps://で始まる必要があります", Toast.LENGTH_SHORT).show();
                return;
            }

            if (!hostname.endsWith("/")) {
                hostname += "/";
            }

            if (timeoutStr.isEmpty()) {
                Toast.makeText(this, "タイムアウト時間を入力してください", Toast.LENGTH_SHORT).show();
                return;
            }

            int timeoutSeconds = Integer.parseInt(timeoutStr);
            if (timeoutSeconds < 5 || timeoutSeconds > 300) {
                Toast.makeText(this, "タイムアウト時間は5〜300秒の間で設定してください", Toast.LENGTH_SHORT).show();
                return;
            }

            if (deviceName.isEmpty()) {
                Toast.makeText(this, "Bluetoothデバイス名を入力してください", Toast.LENGTH_SHORT).show();
                return;
            }

            if (deviceName.length() > 20) {
                Toast.makeText(this, "Bluetoothデバイス名は20文字以内で設定してください", Toast.LENGTH_SHORT).show();
                return;
            }

            // 設定を保存
            SharedPreferences.Editor editor = preferences.edit();
            editor.putString("hostname", hostname);
            editor.putInt("timeout", timeoutSeconds * 1000); // ミリ秒で保存
            editor.putString("device_name", deviceName);
            editor.apply();

            Toast.makeText(this, "設定を保存しました", Toast.LENGTH_SHORT).show();
            finish();

        } catch (NumberFormatException e) {
            Toast.makeText(this, "タイムアウト時間は数値で入力してください", Toast.LENGTH_SHORT).show();
        }
    }
}

package com.sasakulab.pro3_j20125_pipingnow;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelUuid;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelUuid;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class MainActivity extends AppCompatActivity {

    private static final UUID SERVICE_UUID = UUID.fromString("0ffe3b09-5c3c-4afc-9832-8971e275d55e");
    private static final UUID URL_CHAR_UUID = UUID.fromString("a1b3981f-4057-436d-a68a-c9f8bd83158f");
    private static final UUID MIME_CHAR_UUID = UUID.fromString("fd8508fa-61a2-482b-aa30-c328b9411371");

    private static final String PIPING_SERVER_BASE = "https://p.sasakulab.com/";
    private static final int PERMISSION_REQUEST_CODE = 1;

    // UI要素
    private EditText editTextMessage;
    private TextView textSelectedFile;
    private TextView textStatus;
    private TextView textSharedData;
    private Button buttonSendText;
    private Button buttonSelectFile;
    private Button buttonSendFile;
    private Button buttonSettings;

    // Bluetooth関連
    private BluetoothAdapter bluetoothAdapter;
    private BluetoothGattServer gattServer;
    private BluetoothLeAdvertiser advertiser;

    // データ保存
    private Uri selectedFileUri;
    private String currentUrl;
    private String currentMimeType;

    // 設定関連
    private SharedPreferences preferences;
    private String pipingServerBase;
    private int connectionTimeout;
    private String bluetoothDeviceName;

    // HTTP Client
    private OkHttpClient httpClient;
    private ExecutorService executor = Executors.newSingleThreadExecutor();

    // ファイル選択用ランチャー
    private ActivityResultLauncher<Intent> filePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    selectedFileUri = result.getData().getData();
                    String fileName = getFileName(selectedFileUri);
                    textSelectedFile.setText("Selected: " + fileName);
                    buttonSendFile.setEnabled(true);
                    updateStatus("File selected: " + fileName);
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initSettings();
        initUI();
        initBluetooth();
        requestPermissions();

        // 共有データをチェック
        handleSharedData(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleSharedData(intent);
    }

    private void handleSharedData(Intent intent) {
        String action = intent.getAction();
        String type = intent.getType();

        if (Intent.ACTION_SEND.equals(action) && type != null) {
            updateStatus("📤 Receive from Shared API");
            updateStatus("MIME Type: " + type);

            if (type.startsWith("text/")) {
                // テキストデータの処理
                String sharedText = intent.getStringExtra(Intent.EXTRA_TEXT);
                if (sharedText != null) {
                    updateStatus("Shared: " + sharedText);
                    editTextMessage.setText(sharedText);
                    textSharedData.setText("Shared: " + (sharedText.length() > 50 ? sharedText.substring(0, 50) + "..." : sharedText));
                    updateStatus("✅ Set Shared Text Data");

                    // 自動送信するかユーザーに確認
                    showAutoSendDialog(sharedText.getBytes(), type);
                }
            } else {
                // ファイルデータの処理
                Uri sharedUri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (sharedUri != null) {
                    selectedFileUri = sharedUri;
                    String fileName = getFileName(sharedUri);
                    textSelectedFile.setText("Shared: " + fileName);
                    buttonSendFile.setEnabled(true);
                    updateStatus("Shared: " + fileName);
                    updateStatus("✅ Set Shared File Data");

                    // ファイルデータを読み取って自動送信の確認
                    executor.execute(() -> {
                        try {
                            InputStream inputStream = getContentResolver().openInputStream(sharedUri);
                            if (inputStream != null) {
                                final byte[] fileData = readInputStream(inputStream);
                                final String mimeType = getContentResolver().getType(sharedUri) != null
                                    ? getContentResolver().getType(sharedUri)
                                    : type;

                                runOnUiThread(() -> showAutoSendDialog(fileData, mimeType));
                                inputStream.close();
                            }
                        } catch (IOException e) {
                            runOnUiThread(() -> updateStatus("共有ファイル読み取りエラー: " + e.getMessage()));
                        }
                    });
                }
            }
        }
    }

    private void showAutoSendDialog(byte[] data, String mimeType) {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Send Shared Data")
                .setMessage("Do you want to send the shared data now?")
                .setPositiveButton("Send", (dialog, which) -> {
                    updateStatus("🚀 Sending Shared Data...");
                    sendDataToPipingServer(data, mimeType);
                })
                .setNegativeButton("Later", (dialog, which) -> {
                    updateStatus("📝 Shared data is ready. Please send it manually.");
                })
                .show();
    }

    private void initSettings() {
        preferences = getSharedPreferences("PipingNowSettings", MODE_PRIVATE);

        // デフォルト値を設定
        pipingServerBase = preferences.getString("hostname", PIPING_SERVER_BASE);
        connectionTimeout = preferences.getInt("timeout", 30000);
        bluetoothDeviceName = preferences.getString("device_name", getDeviceName());

        // HTTPクライアントをタイムアウト設定で初期化
        httpClient = new OkHttpClient.Builder()
                .connectTimeout(connectionTimeout, java.util.concurrent.TimeUnit.MILLISECONDS)
                .writeTimeout(connectionTimeout, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(connectionTimeout, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build();
    }

    private void initUI() {
        editTextMessage = findViewById(R.id.editTextMessage);
        textSelectedFile = findViewById(R.id.textSelectedFile);
        textStatus = findViewById(R.id.textStatus);
        textSharedData = findViewById(R.id.textSharedData);
        buttonSendText = findViewById(R.id.buttonSendText);
        buttonSelectFile = findViewById(R.id.buttonSelectFile);
        buttonSendFile = findViewById(R.id.buttonSendFile);
        buttonSettings = findViewById(R.id.buttonSettings);

        buttonSendText.setOnClickListener(v -> sendText());
        buttonSelectFile.setOnClickListener(v -> selectFile());
        buttonSendFile.setOnClickListener(v -> sendFile());
        buttonSettings.setOnClickListener(v -> openSettings());
    }

    private void openSettings() {
        Intent intent = new Intent(this, SettingsActivity.class);
        startActivityForResult(intent, 1001);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1001) {
            // 設定画面から戻ってきた時に設定を再読み込み
            initSettings();
            updateStatus("Settings have been updated");
        }
    }

    private void initBluetooth() {
        BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        bluetoothAdapter = bluetoothManager.getAdapter();

        if (bluetoothAdapter == null) {
            Toast.makeText(this, "Bluetooth not supported", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void requestPermissions() {
        String[] permissions = {
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT
        };

        boolean allPermissionsGranted = true;
        for (String permission : permissions) {
            if (ActivityCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                allPermissionsGranted = false;
                updateStatus("Missing permission: " + permission);
            }
        }

        if (!allPermissionsGranted) {
            updateStatus("Requesting permissions...");
            ActivityCompat.requestPermissions(this, permissions, PERMISSION_REQUEST_CODE);
            return;
        }

        updateStatus("All permissions granted");
        setupGattServer();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            boolean allGranted = true;
            for (int i = 0; i < permissions.length; i++) {
                if (grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                    updateStatus("Permission denied: " + permissions[i]);
                    allGranted = false;
                }
            }
            if (allGranted) {
                updateStatus("All permissions granted after request");
                setupGattServer();
            } else {
                updateStatus("Some permissions were denied. App may not work correctly.");
            }
        }
    }

    private void sendText() {
        String message = editTextMessage.getText().toString().trim();
        if (message.isEmpty()) {
            Toast.makeText(this, "Please enter a message", Toast.LENGTH_SHORT).show();
            return;
        }

        updateStatus("Sending text message...");
        sendDataToPipingServer(message.getBytes(), "text/plain");
    }

    private void selectFile() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        filePickerLauncher.launch(Intent.createChooser(intent, "Select File"));
    }

    private void sendFile() {
        if (selectedFileUri == null) {
            Toast.makeText(this, "Please select a file first", Toast.LENGTH_SHORT).show();
            return;
        }

        updateStatus("Sending file...");
        executor.execute(() -> {
            try {
                InputStream inputStream = getContentResolver().openInputStream(selectedFileUri);
                if (inputStream != null) {
                    final byte[] fileData = readInputStream(inputStream);
                    final String mimeType = getContentResolver().getType(selectedFileUri) != null
                        ? getContentResolver().getType(selectedFileUri)
                        : "application/octet-stream";

                    runOnUiThread(() -> sendDataToPipingServer(fileData, mimeType));
                    inputStream.close();
                }
            } catch (IOException e) {
                runOnUiThread(() -> updateStatus("Error reading file: " + e.getMessage()));
            }
        });
    }

    private void sendDataToPipingServer(byte[] data, String mimeType) {
        // ランダムパス生成
        String path = generateRandomPath(12);
        String url = pipingServerBase + path;

        currentUrl = url;
        currentMimeType = mimeType;

        // デバッグ情報を追加
        updateStatus("📝 Setting current data:");
        updateStatus("   URL: " + currentUrl);
        updateStatus("   MIME: " + currentMimeType);

        // 先にBLE GATTアドバタイジングを開始
        updateStatus("🔧 Ensuring GATT server is ready...");

        // GATTサーバーが準備されていない場合は再設定
        if (gattServer == null) {
            setupGattServer();
            // GATT設定完了まで少し待機
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        updateStatus("Starting BLE advertising as 'PipingSender'...");
        startAdvertising();

        // GATT で URL 情報を転送した後に 1000ms 待機してから Piping Server にアップロード
        updateStatus("Waiting 1000ms for GATT URL transfer to complete...");
        executor.execute(() -> {
            try {
                Thread.sleep(1000); // 1000ms待機
                runOnUiThread(() -> {
                    updateStatus("Wait complete. Now uploading to Piping Server: " + url);

                    RequestBody requestBody = RequestBody.create(data, MediaType.parse(mimeType));
                    Request request = new Request.Builder()
                            .url(url)
                            .post(requestBody)
                            .build();

                    httpClient.newCall(request).enqueue(new Callback() {
                        @Override
                        public void onFailure(Call call, IOException e) {
                            runOnUiThread(() -> {
                                updateStatus("Upload failed: " + e.getMessage());
                                updateStatus("Stopping BLE advertising due to upload failure...");
                                stopAdvertising();
                                updateStatus("❌ BLE advertising stopped.");
                            });
                        }

                        @Override
                        public void onResponse(Call call, Response response) throws IOException {
                            runOnUiThread(() -> {
                                if (response.isSuccessful()) {
                                    updateStatus("Upload successful! Stopping BLE advertising...");
                                    stopAdvertising();
                                    updateStatus("✅ BLE advertising stopped. Transfer complete.");
                                } else {
                                    updateStatus("Upload failed: " + response.code());
                                    updateStatus("Stopping BLE advertising due to upload failure...");
                                    stopAdvertising();
                                    updateStatus("❌ BLE advertising stopped.");
                                }
                            });
                            response.close();
                        }
                    });
                });
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                runOnUiThread(() -> updateStatus("Wait interrupted: " + e.getMessage()));
            }
        });
    }

    private void setupGattServer() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);

        // 既存のGATTサーバーがあれば閉じる
        if (gattServer != null) {
            gattServer.close();
            gattServer = null;
        }

        updateStatus("🔧 Setting up GATT server...");
        gattServer = bluetoothManager.openGattServer(this, gattServerCallback);

        if (gattServer == null) {
            updateStatus("❌ Failed to open GATT server");
            return;
        }

        // サービス作成
        BluetoothGattService service = new BluetoothGattService(
                SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY);

        // URLキャラクタリスティック
        BluetoothGattCharacteristic urlChar = new BluetoothGattCharacteristic(
                URL_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ);

        // 初期値を設定（空でないことを確認）
        urlChar.setValue("https://example.com/init".getBytes());

        // MIMEキャラクタリスティック
        BluetoothGattCharacteristic mimeChar = new BluetoothGattCharacteristic(
                MIME_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ);

        // 初期値を設定
        mimeChar.setValue("text/plain".getBytes());

        service.addCharacteristic(urlChar);
        service.addCharacteristic(mimeChar);

        boolean serviceAdded = gattServer.addService(service);
        updateStatus("🔧 GATT service added: " + (serviceAdded ? "Success" : "Failed"));

        if (serviceAdded) {
            updateStatus("✅ GATT server setup completed successfully");
        } else {
            updateStatus("❌ Failed to add GATT service");
        }
    }

    private void startAdvertising() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE)
            != PackageManager.PERMISSION_GRANTED) {
            updateStatus("BLE advertising permission not granted");
            return;
        }

        // 既存の広告を停止
        stopAdvertising();

        advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();
        if (advertiser == null) {
            updateStatus("BLE advertising not supported");
            return;
        }

        // Bluetoothアダプターが有効か確認
        if (!bluetoothAdapter.isEnabled()) {
            updateStatus("Bluetooth is not enabled");
            return;
        }

        // // デバイス名を手動で設定
        // if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
        //     == PackageManager.PERMISSION_GRANTED) {
        //     boolean nameSet = bluetoothAdapter.setName("PipingSender");
        //     updateStatus("Setting device name 'PipingSender': " + (nameSet ? "Success" : "Failed"));
        // }

        // より控えめな設定で開始
        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .setConnectable(true)
                .setTimeout(0)
                .build();

        // 最小限のデータ - 空の広告データから開始
        AdvertiseData data = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .build();

        // サービスUUIDをスキャンレスポンスに移動
        AdvertiseData scanResponse = new AdvertiseData.Builder()
                .addServiceUuid(new ParcelUuid(SERVICE_UUID))
                .build();

        updateStatus("Starting minimal BLE advertising");
        updateStatus("Service UUID in scan response: " + SERVICE_UUID);
        updateStatus("Device name set to: " + bluetoothDeviceName);

        // 最小限の広告データ + スキャンレスポンスで開始
        updateStatus("🚀 Calling startAdvertising...");
        updateStatus("   Settings: Mode=" + settings.getMode() + ", TxPower=" + settings.getTxPowerLevel() +
                    ", Connectable=" + settings.isConnectable() + ", Timeout=" + settings.getTimeout());
        updateStatus("   Service UUID: " + SERVICE_UUID);
        updateStatus("   Device Name: " + bluetoothDeviceName);

        advertiser.startAdvertising(settings, data, scanResponse, advertiseCallback);
    }

    private void stopAdvertising() {
        if (advertiser != null && ActivityCompat.checkSelfPermission(this,
            Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED) {
            advertiser.stopAdvertising(advertiseCallback);
        }
    }

    private final BluetoothGattServerCallback gattServerCallback = new BluetoothGattServerCallback() {
        @Override
        public void onConnectionStateChange(BluetoothDevice device, int status, int newState) {
            if (ActivityCompat.checkSelfPermission(MainActivity.this,
                Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            String state = newState == BluetoothGatt.STATE_CONNECTED ? "Connected" : "Disconnected";
            runOnUiThread(() -> {
                updateStatus("🔗 BLE: " + state + " to " + device.getAddress());
                if (newState == BluetoothGatt.STATE_CONNECTED) {
                    updateStatus("📱 Client connected! Ready to serve data:");
                    updateStatus("   URL: " + (currentUrl != null ? currentUrl : "❌ Not set"));
                    updateStatus("   MIME: " + (currentMimeType != null ? currentMimeType : "❌ Not set"));
                    updateStatus("   URL length: " + (currentUrl != null ? currentUrl.length() : 0) + " bytes");
                    updateStatus("   MIME length: " + (currentMimeType != null ? currentMimeType.length() : 0) + " bytes");
                } else {
                    updateStatus("📱 Client disconnected");
                }
            });
        }

        @Override
        public void onCharacteristicReadRequest(BluetoothDevice device, int requestId, int offset,
                BluetoothGattCharacteristic characteristic) {
            if (ActivityCompat.checkSelfPermission(MainActivity.this,
                Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                updateStatus("❌ BLUETOOTH_CONNECT permission not granted for read request");
                return;
            }

            byte[] fullValue = null;
            final String dataType;

            if (URL_CHAR_UUID.equals(characteristic.getUuid())) {
                fullValue = currentUrl != null ? currentUrl.getBytes() : new byte[0];
                dataType = "URL";
                updateStatus("📤 URL read request - current URL: " + (currentUrl != null ? currentUrl : "NULL"));
                runOnUiThread(() -> updateStatus("📤 Reading URL request (offset: " + offset + ")"));
            } else if (MIME_CHAR_UUID.equals(characteristic.getUuid())) {
                fullValue = currentMimeType != null ? currentMimeType.getBytes() : new byte[0];
                dataType = "MIME";
                updateStatus("📤 MIME read request - current MIME: " + (currentMimeType != null ? currentMimeType : "NULL"));
                runOnUiThread(() -> updateStatus("📤 Reading MIME request (offset: " + offset + ")"));
            } else {
                runOnUiThread(() -> updateStatus("❓ BLE: Unknown characteristic read request - " +
                    characteristic.getUuid()));
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, offset, null);
                return;
            }

            // オフセットと値サイズの処理
            byte[] responseValue;
            if (fullValue == null || fullValue.length == 0) {
                responseValue = new byte[0];
                updateStatus("⚠️ " + dataType + " is empty - currentUrl: " + currentUrl + ", currentMimeType: " + currentMimeType);
                runOnUiThread(() -> updateStatus("⚠️ " + dataType + " is empty"));
            } else if (offset >= fullValue.length) {
                // オフセットが値の長さを超えている場合は空を返す
                responseValue = new byte[0];
                final int fullValueLength = fullValue.length;
                runOnUiThread(() -> updateStatus("⚠️ " + dataType + " offset " + offset + " >= length " + fullValueLength));
            } else {
                // BLEでサポートされる最大MTUサイズを考慮（通常は247バイト、最大512バイト）
                // 安全のため、より大きな値を使用：ATTヘッダー分を差し引いて510バイト
                int maxLen = Math.min(510, fullValue.length - offset);
                responseValue = new byte[maxLen];
                System.arraycopy(fullValue, offset, responseValue, 0, maxLen);

                final String finalDataType2 = dataType;
                final int finalOffset2 = offset;
                final int finalLength2 = responseValue.length;
                final int finalTotal = fullValue.length;
                final int finalRemaining = fullValue.length - offset - responseValue.length;
                runOnUiThread(() -> updateStatus("📤 Sending " + finalDataType2 + " chunk: " +
                    "offset=" + finalOffset2 + ", length=" + finalLength2 +
                    ", total=" + finalTotal + ", remaining=" + finalRemaining));

                if (offset == 0) {
                    // 最初の読み取りの場合、内容も表示
                    String content = new String(fullValue);
                    if (content.length() > 100) {
                        content = content.substring(0, 100) + "...";
                    }
                    final String finalContent = content;
                    final String finalDataType3 = dataType;
                    final int finalTotalBytes = fullValue.length;
                    runOnUiThread(() -> updateStatus("📤 " + finalDataType3 + " full content (" + finalTotalBytes + " bytes): " + finalContent));
                }
            }

            boolean success = gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, responseValue);
            final String finalDataType = dataType;
            final int finalOffset = offset;
            final int finalLength = responseValue.length;
            runOnUiThread(() -> updateStatus("✅ Sent " + finalDataType + " chunk " +
                "(offset=" + finalOffset + ", len=" + finalLength + ") - Success: " + success));
        }

        @Override
        public void onServiceAdded(int status, BluetoothGattService service) {
            runOnUiThread(() -> {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    updateStatus("BLE: Service added successfully - " + service.getUuid());
                } else {
                    updateStatus("BLE: Failed to add service - Status: " + status);
                }
            });
        }
    };

    private final AdvertiseCallback advertiseCallback = new AdvertiseCallback() {
        @Override
        public void onStartSuccess(AdvertiseSettings settingsInEffect) {
            runOnUiThread(() -> updateStatus("BLE advertising started successfully"));
        }

        @Override
        public void onStartFailure(int errorCode) {
            String errorMessage;
            switch (errorCode) {
                case AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED:
                    errorMessage = "Advertising already started";
                    break;
                case AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE:
                    errorMessage = "Advertising data too large";
                    break;
                case AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED:
                    errorMessage = "Advertising feature unsupported";
                    break;
                case AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR:
                    errorMessage = "Internal error";
                    break;
                case AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS:
                    errorMessage = "Too many advertisers";
                    break;
                default:
                    errorMessage = "Unknown error: " + errorCode;
            }
            runOnUiThread(() -> updateStatus("BLE advertising failed: " + errorMessage + " (Code: " + errorCode + ")"));
        }
    };

    private String generateRandomPath(int length) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom random = new SecureRandom();
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < length; i++) {
            result.append(chars.charAt(random.nextInt(chars.length())));
        }
        return result.toString();
        // return "test";  // テスト用の固定パス
    }

    private String getFileName(Uri uri) {
        String path = uri.getPath();
        if (path != null) {
            return path.substring(path.lastIndexOf('/') + 1);
        }
        return "unknown_file";
    }

    private byte[] readInputStream(InputStream inputStream) throws IOException {
        byte[] buffer = new byte[8192];
        byte[] result = new byte[0];
        int bytesRead;
        while ((bytesRead = inputStream.read(buffer)) != -1) {
            byte[] newResult = new byte[result.length + bytesRead];
            System.arraycopy(result, 0, newResult, 0, result.length);
            System.arraycopy(buffer, 0, newResult, result.length, bytesRead);
            result = newResult;
        }
        return result;
    }

    private void updateStatus(String message) {
        runOnUiThread(() -> {
            String currentText = textStatus.getText().toString();
            String newText = message + "\n" + currentText;
            textStatus.setText(newText);
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopAdvertising();
        if (gattServer != null && ActivityCompat.checkSelfPermission(this,
            Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            gattServer.close();
        }
        executor.shutdown();
    }

    private String getDeviceName() {
        // 端末名を取得（複数の方法を試す）
        String deviceName = null;

        // 1. Bluetooth設定の端末名を取得を試す
        try {
            deviceName = android.provider.Settings.Global.getString(getContentResolver(), "device_name");
        } catch (Exception e) {
            // 権限がない場合など
        }

        // 2. システムプロパティの端末名を試す
        if (deviceName == null || deviceName.trim().isEmpty()) {
            try {
                deviceName = android.provider.Settings.Secure.getString(getContentResolver(), "bluetooth_name");
            } catch (Exception e) {
                // 権限がない場合など
            }
        }

        // 3. デバイスモデル名を使用
        if (deviceName == null || deviceName.trim().isEmpty()) {
            deviceName = android.os.Build.MODEL;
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
}

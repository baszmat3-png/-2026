package com.masareefi.app;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final int FILE_REQ = 1001;
    private static final int SAVE_REQ = 1002;
    private static final int GOOGLE_REQ = 1003;
    // the "Web application" OAuth client: the server accepts ID tokens issued for it
    private static final String GOOGLE_CLIENT_ID = "296328567946-n89em5r8uvaci72oh6pdl2innefrfgig.apps.googleusercontent.com";
    private byte[] pendingFile;
    private String dailyYes = "";
    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private boolean offline = false;
    private String appHost;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#0B8A5A"));
        appHost = Uri.parse(BuildConfig.APP_URL).getHost();

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#F2F4F3"));
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setUserAgentString(s.getUserAgentString() + " MasareefiApp/" + BuildConfig.VERSION_NAME);

        web.addJavascriptInterface(new Bridge(), "Android");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                String scheme = u.getScheme();
                if (("https".equals(scheme) || "http".equals(scheme)) && appHost != null && appHost.equals(u.getHost())) return false;
                if ("file".equals(scheme)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    offline = true;
                    view.loadUrl("file:///android_asset/offline.html");
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    startActivityForResult(params.createIntent(), FILE_REQ);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        // Excel export: the server returns a signed link that is saved to the Downloads folder
        web.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            try {
                String name = URLUtil.guessFileName(url, contentDisposition, mimeType);
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                req.setMimeType(mimeType);
                req.setTitle(name);
                req.setDescription("مصاريفي");
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
                dm.enqueue(req);
                Toast.makeText(this, "جاري تنزيل " + name + " إلى مجلد التنزيلات", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { }
            }
        });

        if (savedInstanceState == null) readDaily(getIntent());

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(BuildConfig.APP_URL);
    }

    /** Methods callable from the web app as window.Android.* */
    private class Bridge {
        @JavascriptInterface
        public void retry() {
            runOnUiThread(() -> { offline = false; web.loadUrl(BuildConfig.APP_URL); });
        }

        /** "Backup now": opens the share sheet so the file can be sent to Google Drive */
        @JavascriptInterface
        public void shareBackup(String name, String json) {
            runOnUiThread(() -> {
                try {
                    File dir = new File(getCacheDir(), "backup");
                    dir.mkdirs();
                    File file = new File(dir, new File(name).getName());
                    try (OutputStream out = new FileOutputStream(file)) { out.write(json.getBytes(StandardCharsets.UTF_8)); }
                    Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", file);
                    Intent send = new Intent(Intent.ACTION_SEND)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    send.setClipData(ClipData.newRawUri(name, uri));
                    startActivity(Intent.createChooser(send, "نسخ احتياطي"));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "تعذر إنشاء النسخة", Toast.LENGTH_LONG).show();
                }
            });
        }

        /** "Save to phone": the user picks the folder */
        @JavascriptInterface
        public void saveBackup(String name, String json) {
            createFile(name, "application/json", json.getBytes(StandardCharsets.UTF_8));
        }

        /** Excel export built on the device */
        @JavascriptInterface
        public void saveFile(String name, String base64) {
            createFile(name, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", Base64.decode(base64, Base64.DEFAULT));
        }

        private void createFile(String name, String type, byte[] bytes) {
            runOnUiThread(() -> {
                pendingFile = bytes;
                Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(type)
                        .putExtra(Intent.EXTRA_TITLE, name);
                try { startActivityForResult(create, SAVE_REQ); }
                catch (Exception e) { Toast.makeText(MainActivity.this, "تعذر حفظ الملف", Toast.LENGTH_LONG).show(); }
            });
        }

        /** Shows the account picker, then calls window.__google(idToken, errorCode) */
        @JavascriptInterface
        public void googleSignIn() {
            runOnUiThread(() -> {
                GoogleSignInClient client = GoogleSignIn.getClient(MainActivity.this, new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(GOOGLE_CLIENT_ID).requestEmail().build());
                // sign out first so the picker is shown every time
                client.signOut().addOnCompleteListener(t -> startActivityForResult(client.getSignInIntent(), GOOGLE_REQ));
            });
        }

        @JavascriptInterface
        @SuppressWarnings("deprecation")
        public boolean canBiometric() {
            if (Build.VERSION.SDK_INT >= 29) {
                return getSystemService(BiometricManager.class).canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS;
            }
            return Build.VERSION.SDK_INT >= 28 && getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT);
        }

        /** Asks for a fingerprint and unlocks the PIN screen; the PIN stays available */
        @JavascriptInterface
        public void biometric() {
            if (Build.VERSION.SDK_INT < 28) return;
            runOnUiThread(() -> new BiometricPrompt.Builder(MainActivity.this)
                    .setTitle("مصاريفي")
                    .setNegativeButton("استخدم الرقم السري", getMainExecutor(), (dialog, which) -> { })
                    .build()
                    .authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            web.evaluateJavascript("window.__unlock && window.__unlock()", null);
                        }
                    }));
        }

        /** "HH:mm" turns the daily notification on, an empty string turns it off */
        @JavascriptInterface
        public void setDaily(String time) {
            runOnUiThread(() -> {
                getSharedPreferences(DailyReceiver.PREFS, MODE_PRIVATE).edit().putString(DailyReceiver.TIME, time).apply();
                DailyReceiver.schedule(MainActivity.this);
                if (!time.isEmpty() && Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                }
            });
        }

        /** Upcoming reminders as [{"at": epochMillis, "text": "..."}] */
        @JavascriptInterface
        public void setReminders(String json) {
            runOnUiThread(() -> {
                getSharedPreferences(DailyReceiver.PREFS, MODE_PRIVATE).edit().putString(DailyReceiver.LIST, json).apply();
                DailyReceiver.scheduleReminders(MainActivity.this);
                if (!json.equals("[]") && Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                }
            });
        }

        /** The day whose notification was answered with "yes", returned once */
        @JavascriptInterface
        public String takeDaily() {
            String day = dailyYes;
            dailyYes = "";
            return day;
        }

        @JavascriptInterface
        public void print(String title) {
            runOnUiThread(() -> {
                String job = (title == null || title.isEmpty()) ? "مصاريفي" : title;
                PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                PrintDocumentAdapter adapter = web.createPrintDocumentAdapter(job);
                PrintAttributes attrs = new PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
                        .build();
                pm.print(job, adapter, attrs);
            });
        }
    }

    private void readDaily(Intent intent) {
        String day = intent.getStringExtra(DailyReceiver.EXTRA_DAY);
        if (day == null || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        dailyYes = day;
        ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).cancel(1);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        readDaily(intent);
        web.evaluateJavascript("window.__daily && window.__daily()", null);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SAVE_REQ && resultCode == RESULT_OK && data != null && pendingFile != null) {
            try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                out.write(pendingFile);
                Toast.makeText(this, "تم الحفظ", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "تعذر الحفظ", Toast.LENGTH_LONG).show();
            }
            pendingFile = null;
        }
        if (requestCode == GOOGLE_REQ) {
            String token = "";
            int error = 0;
            try { token = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException.class).getIdToken(); }
            catch (ApiException e) { if (e.getStatusCode() != 12501) error = e.getStatusCode(); } // 12501: cancelled
            web.evaluateJavascript("window.__google && window.__google(" + JSONObject.quote(token) + "," + error + ")", null);
        }
        if (requestCode == FILE_REQ && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (offline) { finish(); return; }
        web.evaluateJavascript("(window.__back && window.__back()) ? '1' : '0'", value -> {
            if (value != null && value.contains("1")) return;
            if (web.canGoBack()) web.goBack();
            else finish();
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    protected void onPause() { super.onPause(); web.onPause(); }

    @Override
    protected void onResume() { super.onResume(); web.onResume(); }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}

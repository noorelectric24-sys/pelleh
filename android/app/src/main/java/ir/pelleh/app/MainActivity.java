package ir.pelleh.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "Pelleh" — a thin native shell around the web app (assets/index.html).
 * The native side only provides what a web page cannot do on its own:
 * contacts list, saving to the gallery / Downloads, the share sheet, printing,
 * file chooser, orientation and the back button.
 * Nothing is requested at install time; the contacts permission is asked only when the user taps
 * "from phone contacts".
 */
public class MainActivity extends Activity {
    private static final int REQ_FILE = 11, REQ_CONTACTS = 12, REQ_STORAGE = 13;
    private WebView web;
    private ValueCallback<Uri[]> fileCb;
    private byte[] pendingBytes;
    private String pendingName, pendingMime;
    private boolean pendingImage;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF0F6B5C);
        web = new WebView(this);
        web.setBackgroundColor(0xFFEEF1F6);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Bridge(), "PelleNative");
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try {
                    startActivityForResult(Intent.createChooser(i, "انتخاب فایل"), REQ_FILE);
                } catch (Exception e) {
                    fileCb = null;
                    return false;
                }
                return true;
            }
        });
        web.loadUrl("file:///android_asset/index.html");
    }

    private void toast(final String t) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, t, Toast.LENGTH_SHORT).show());
    }

    /* ---------- save to gallery (images) or Downloads (backup files) ---------- */
    private String saveMedia(byte[] data, String name, String mime, boolean image) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        (image ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_DOWNLOADS) + "/Pelleh");
                Uri col = image ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                Uri u = getContentResolver().insert(col, v);
                if (u == null) return "error:insert";
                try (OutputStream o = getContentResolver().openOutputStream(u)) {
                    o.write(data);
                }
                return "ok:" + u;
            }
            if (Build.VERSION.SDK_INT >= 23
                    && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                pendingBytes = data; pendingName = name; pendingMime = mime; pendingImage = image;
                runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE));
                return "error:permission";
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    image ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_DOWNLOADS), "Pelleh");
            dir.mkdirs();
            File f = new File(dir, name);
            try (FileOutputStream o = new FileOutputStream(f)) {
                o.write(data);
            }
            sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(f)));
            return "ok:" + f.getAbsolutePath();
        } catch (Exception e) {
            return "error:" + e.getMessage();
        }
    }

    /* ---------- phone contacts -> JSON list shown inside the web app ---------- */
    private void loadContacts() {
        new Thread(() -> {
            try {
                Map<String, List<String>> m = new LinkedHashMap<>();
                try (Cursor c = getContentResolver().query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                                ContactsContract.CommonDataKinds.Phone.NUMBER},
                        null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")) {
                    if (c != null) {
                        while (c.moveToNext()) {
                            String n = c.getString(0), t = c.getString(1);
                            if (n == null || n.trim().isEmpty()) continue;
                            List<String> l = m.get(n);
                            if (l == null) { l = new ArrayList<>(); m.put(n, l); }
                            if (t != null && !l.contains(t)) l.add(t);
                        }
                    }
                }
                JSONArray arr = new JSONArray();
                for (Map.Entry<String, List<String>> e : m.entrySet()) {
                    JSONObject o = new JSONObject();
                    o.put("name", e.getKey());
                    o.put("tels", new JSONArray(e.getValue()));
                    arr.put(o);
                }
                final String js = "window.__nativeContacts(" + arr.toString() + ")";
                runOnUiThread(() -> web.evaluateJavascript(js, null));
            } catch (Exception e) {
                runOnUiThread(() -> web.evaluateJavascript(
                        "window.__nativeContactsDenied&&window.__nativeContactsDenied()", null));
            }
        }).start();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
        if (code == REQ_CONTACTS) {
            if (ok) loadContacts();
            else web.evaluateJavascript("window.__nativeContactsDenied&&window.__nativeContactsDenied()", null);
        } else if (code == REQ_STORAGE) {
            if (ok && pendingBytes != null) {
                String r = saveMedia(pendingBytes, pendingName, pendingMime, pendingImage);
                toast(r.startsWith("ok") ? "ذخیره شد ✓" : "ذخیره ممکن نشد");
            } else {
                toast("اجازه‌ی ذخیره داده نشد");
            }
            pendingBytes = null;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE && fileCb != null) {
            Uri[] r = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    ClipData cd = data.getClipData();
                    r = new Uri[cd.getItemCount()];
                    for (int i = 0; i < r.length; i++) r[i] = cd.getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    r = new Uri[]{data.getData()};
                }
            }
            fileCb.onReceiveValue(r);
            fileCb = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        // the web app closes dialogs first and asks "do you want to exit?" at the end
        web.evaluateJavascript("window.__nativeBack?window.__nativeBack():0", null);
    }

    /* ---------- bridge exposed to JavaScript as window.PelleNative ---------- */
    class Bridge {
        @JavascriptInterface
        public void requestContacts() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 23
                        && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS);
                } else {
                    loadContacts();
                }
            });
        }

        @JavascriptInterface
        public String saveImage(String b64, String name) {
            return saveMedia(Base64.decode(b64, Base64.DEFAULT), name, "image/png", true);
        }

        @JavascriptInterface
        public String saveText(String name, String mime, String content) {
            try {
                return saveMedia(content.getBytes("UTF-8"), name, mime, false);
            } catch (Exception e) {
                return "error:" + e.getMessage();
            }
        }

        @JavascriptInterface
        public void shareImage(String b64, String name, String text) {
            try {
                File dir = new File(getCacheDir(), "shared");
                dir.mkdirs();
                File f = new File(dir, name);
                try (FileOutputStream o = new FileOutputStream(f)) {
                    o.write(Base64.decode(b64, Base64.DEFAULT));
                }
                final Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                final Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("image/png");
                i.putExtra(Intent.EXTRA_STREAM, u);
                if (text != null && text.length() > 0) i.putExtra(Intent.EXTRA_TEXT, text);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> startActivity(Intent.createChooser(i, "ارسال فاکتور")));
            } catch (Exception e) {
                toast("ارسال ممکن نشد");
            }
        }

        @JavascriptInterface
        public void shareText(String title, final String text) {
            final Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, text);
            runOnUiThread(() -> startActivity(Intent.createChooser(i, "ارسال")));
        }

        @JavascriptInterface
        public void copyText(final String t) {
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("pelleh", t));
            });
        }

        @JavascriptInterface
        public void printPage() {
            runOnUiThread(() -> {
                PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                PrintDocumentAdapter a = web.createPrintDocumentAdapter("Pelleh");
                pm.print("Pelleh", a, new PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
            });
        }

        @JavascriptInterface
        public void setOrientation(final String mode) {
            runOnUiThread(() -> setRequestedOrientation("landscape".equals(mode)
                    ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        }

        @JavascriptInterface
        public void exit() {
            runOnUiThread(() -> finishAffinity());
        }

        @JavascriptInterface
        public String version() {
            return "1.5.1";
        }

        /* ---- in-app purchases (Cafe Bazaar). OFF in the default build: see BAZAAR-FA.md ---- */
        @JavascriptInterface
        public boolean billingEnabled() {
            return Billing.enabled();
        }

        @JavascriptInterface
        public String prices() {
            return Billing.prices();
        }

        @JavascriptInterface
        public void purchase(final String plan) {
            runOnUiThread(() -> Billing.purchase(MainActivity.this, web, plan));
        }

        @JavascriptInterface
        public void queryPurchases() {
            runOnUiThread(() -> Billing.query(MainActivity.this, web));
        }
    }
}

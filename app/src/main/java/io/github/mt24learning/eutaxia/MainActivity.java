package io.github.mt24learning.eutaxia;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Insets;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.storage.StorageManager;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shows the page in assets/ and gives it what only the phone can do: look at files, move them, open them. */
public class MainActivity extends Activity {
    // Android reserves this name for pages that live inside an app; it is never fetched from the internet.
    private static final String HOST = "appassets.androidplatform.net";

    private final ExecutorService work = Executors.newSingleThreadExecutor(); // one thing at a time
    private WebView web;
    private boolean refusedBefore, askedBefore;
    private volatile Scan scan;
    private volatile String report = "{}";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.sea));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new LocalPages());
        web.addJavascriptInterface(new Bridge(), "Native");

        FrameLayout frame = new FrameLayout(this);
        frame.addView(web);
        setContentView(frame);
        if (Build.VERSION.SDK_INT >= 30) keepClearOfSystemBars(frame);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, new OnBackInvokedCallback() {
                        @Override
                        public void onBackInvoked() {
                            goBack();
                        }
                    });
        }
        web.loadUrl("https://" + HOST + "/index.html");
        Watch.start(this);
    }

    /** Back from another app or from the settings, where a permission may have been given. */
    @Override
    protected void onResume() {
        super.onResume();
        run("phone.returned()");
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] answers) {
        if (request == 3 && permissions.length > 0 && checkSelfPermission(permissions[0]) != PackageManager.PERMISSION_GRANTED && askedBefore && !refusedBefore && !shouldShowRequestPermissionRationale(permissions[0])) {
            start(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
        // Refused for good earlier: Android no longer shows the question, only its settings can change that.
        if (request == 1 && permissions.length > 0 && !ThisPhone.mayLook(this) && askedBefore && !refusedBefore && !shouldShowRequestPermissionRationale(permissions[0])) openSettingsOf(getPackageName());
        run("phone.returned()");
    }

    /** What is known before a question: only after a refusal for good does Android stop asking, and then its settings are the way. */
    private void remember(String permission) {
        askedBefore = Watch.settings(this).getBoolean("asked " + permission, false);
        Watch.settings(this).edit().putBoolean("asked " + permission, true).apply();
        refusedBefore = shouldShowRequestPermissionRationale(permission);
    }

    private static void keepClearOfSystemBars(View frame) {
        frame.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                Insets edge = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(edge.left, edge.top, edge.right, edge.bottom);
                return WindowInsets.CONSUMED;
            }
        });
    }

    /** Runs a command in the page, from any thread. */
    private void run(final String script) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!isDestroyed()) web.evaluateJavascript(script, null);
            }
        });
    }

    /** Android 15 and older; newer versions use the callback registered above. */
    @Override
    public void onBackPressed() {
        goBack();
    }

    private void goBack() {
        web.evaluateJavascript("goBack()", new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String closedSomething) {
                if (!"true".equals(closedSomething)) moveTaskToBack(true);
            }
        });
    }

    @Override
    protected void onDestroy() {
        work.shutdown();
        super.onDestroy();
        web.destroy();
    }

    private void start(final Intent intent) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    startActivityForResult(intent, 2); // some system questions insist on being asked this way
                } catch (ActivityNotFoundException | SecurityException nobody) {
                    Toast.makeText(MainActivity.this, R.string.no_app, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void openSettingsOf(String app) {
        start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app, null)));
    }

    // ---------- The work, away from the screen ----------

    private void look() {
        final ThisPhone phone = new ThisPhone(this) {
            @Override
            public void progress(int files) {
                MainActivity.this.run("phone.progress(" + files + ")");
            }
        };
        Held held = new Held(ThisPhone.storage());
        held.expire(LocalDate.now());
        Scan fresh = new Scan(ThisPhone.storage(), phone, System.currentTimeMillis());
        try {
            fresh.run();
            run("phone.comparing()");
            fresh.findCopies();
        } catch (IOException noStorage) {
            // what was found until then is still true
        }
        fresh.sort();
        scan = fresh;
        tell(phone, held);
    }

    private void tell(ThisPhone phone, Held held) {
        report = Report.of(scan, held, phone.total(), phone.free(), phone.inside(scan.cacheOutside));
        run("phone.found()");
    }

    private void hold(String group, String which) {
        Held held = new Held(ThisPhone.storage());
        ThisPhone phone = new ThisPhone(this);
        Scan.Taken taken = scan.take(group, which, held, phone, LocalDate.now());
        tellGallery(taken.moved);
        if (taken.stayed == 0) {
            tell(phone, held);
            return;
        }
        look(); // something is not as it was shown: look again, so that the list is true
        run("phone.stuck(" + taken.stayed + ")");
    }

    /** The gallery and music apps keep a list of their own; without this they would show what has left. */
    private void tellGallery(List<String> paths) {
        String[] full = new String[paths.size()];
        for (int i = 0; i < full.length; i++) full[i] = new File(ThisPhone.storage(), paths.get(i)).getPath();
        if (full.length > 0) MediaScannerConnection.scanFile(getApplicationContext(), full, null, null);
    }

    // ---------- What the page can ask for (window.Native) ----------

    private final class Bridge {
        @JavascriptInterface
        public boolean allowed() {
            return ThisPhone.mayLook(MainActivity.this);
        }

        @JavascriptInterface
        public void allow() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (Build.VERSION.SDK_INT >= 30) {
                        start(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", getPackageName(), null)));
                        return;
                    }
                    remember(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                    requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
                }
            });
        }

        @JavascriptInterface
        public void scan() {
            work.execute(new Runnable() {
                @Override
                public void run() {
                    look();
                }
            });
        }

        /** Weighs the phone again without looking at every file: something changed in the settings. */
        @JavascriptInterface
        public void measure() {
            work.execute(new Runnable() {
                @Override
                public void run() {
                    tell(new ThisPhone(MainActivity.this), new Held(ThisPhone.storage()));
                }
            });
        }

        /** which: paths with "//" between them, or "//" alone for the whole group. */
        @JavascriptInterface
        public void hold(final String group, final String which) {
            work.execute(new Runnable() {
                @Override
                public void run() {
                    MainActivity.this.hold(group, which);
                }
            });
        }

        @JavascriptInterface
        public void bringBack() {
            work.execute(new Runnable() {
                @Override
                public void run() {
                    Held held = new Held(ThisPhone.storage());
                    tellGallery(held.bringBack());
                    look();
                    if (held.stayed > 0) MainActivity.this.run("phone.stayed(" + held.stayed + ")");
                }
            });
        }

        @JavascriptInterface
        public void freeNow() {
            work.execute(new Runnable() {
                @Override
                public void run() {
                    Held held = new Held(ThisPhone.storage());
                    held.free();
                    tell(new ThisPhone(MainActivity.this), held);
                }
            });
        }

        @JavascriptInterface
        public void open(String path) {
            start(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(OneFile.of(path), OneFile.typeOf(path))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }

        /** Shows a folder in the phone's own file manager. */
        @JavascriptInterface
        public void openFolder(String path) {
            start(new Intent(Intent.ACTION_VIEW).setDataAndType(
                    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:" + path),
                    DocumentsContract.Document.MIME_TYPE_DIR));
        }

        @JavascriptInterface
        public void appSettings(String app) {
            openSettingsOf(app);
        }

        @JavascriptInterface
        public void seeSizes() {
            start(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        }

        /** Android 11 and newer can empty the cache of every app at once, after asking. */
        @JavascriptInterface
        public boolean canClearAll() {
            return Build.VERSION.SDK_INT >= 30;
        }

        @JavascriptInterface
        public void clearAll() {
            start(new Intent(StorageManager.ACTION_CLEAR_APP_CACHE));
        }

        @JavascriptInterface
        public void language(String language) {
            Watch.settings(MainActivity.this).edit().putString("language", language).apply();
        }

        @JavascriptInterface
        public boolean reminds() {
            boolean may = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            return may && Watch.settings(MainActivity.this).getBoolean("remind", true);
        }

        @JavascriptInterface
        public void remind(final boolean yes) {
            Watch.settings(MainActivity.this).edit().putBoolean("remind", yes).apply();
            if (!yes || Build.VERSION.SDK_INT < 33) return;
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    remember(Manifest.permission.POST_NOTIFICATIONS);
                    requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 3);
                }
            });
        }
    }

    // ---------- Serving the page and the pictures from inside the app ----------

    private final class LocalPages extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri address = request.getUrl();
            String path = address.getPath();
            try {
                if (!HOST.equals(address.getHost()) || path == null) throw new IOException();
                if (path.equals("/found")) {
                    return new WebResourceResponse("application/json", "utf-8", new ByteArrayInputStream(report.getBytes(StandardCharsets.UTF_8)));
                }
                if (path.startsWith("/picture/")) {
                    return new WebResourceResponse("image/jpeg", null, pictureOf(new File(ThisPhone.storage(), path.substring(9))));
                }
                return new WebResourceResponse(typeOf(path), "utf-8", getAssets().open(path.substring(1)));
            } catch (IOException | IllegalArgumentException missing) {
                return new WebResourceResponse("text/plain", null, 404, "Not found", null, null);
            }
        }

        private String typeOf(String path) {
            if (path.endsWith(".html")) return "text/html";
            if (path.endsWith(".js")) return "text/javascript";
            if (path.endsWith(".css")) return "text/css";
            if (path.endsWith(".webp")) return "image/webp";
            return "font/woff2";
        }

        /** The page never leaves the app. Its one link, to the site of its maker, opens in the browser; nothing else can. */
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if ("https://mt24elenkosmos.github.io/".equals(request.getUrl().toString())) start(new Intent(Intent.ACTION_VIEW, request.getUrl()));
            return true;
        }

        /** The phone ran out of memory and closed the page: open it again instead of crashing. */
        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            recreate();
            return true;
        }
    }

    /** A small picture of a photo or video, so that nobody has to decide by a file name. */
    private static ByteArrayInputStream pictureOf(File file) throws IOException {
        Bitmap picture;
        if (OneFile.typeOf(file.getName()).startsWith("video/")) {
            picture = ThumbnailUtils.createVideoThumbnail(file.getPath(), MediaStore.Images.Thumbnails.MICRO_KIND);
        } else {
            BitmapFactory.Options small = new BitmapFactory.Options();
            small.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), small);
            small.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.min(small.outWidth, small.outHeight) / 96)));
            small.inJustDecodeBounds = false;
            picture = ThumbnailUtils.extractThumbnail(BitmapFactory.decodeFile(file.getPath(), small), 96, 96);
        }
        if (picture == null) throw new IOException();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        picture.compress(Bitmap.CompressFormat.JPEG, 80, out);
        return new ByteArrayInputStream(out.toByteArray());
    }
}

package io.github.ronynn.karui;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

public class MainActivity extends Activity {

    private static final int CREATE_FILE_REQUEST_CODE = 1;
    private static final int IMPORT_FILE_REQUEST_CODE = 2;

    private WebView mWebView;
    private View splashScreen;

    // Pending file data for export
    private String pendingFileName;
    private String pendingFileData;
    private String pendingFileType;

 @Override
@SuppressLint({"SetJavaScriptEnabled", "AllowFileAccess"})
protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_main);

    mWebView = findViewById(R.id.activity_main_webview);
    splashScreen = findViewById(R.id.splash_screen);

    WebSettings webSettings = mWebView.getSettings();
    webSettings.setJavaScriptEnabled(true);
    webSettings.setDomStorageEnabled(true);
    webSettings.setAllowFileAccess(true);
    webSettings.setAllowContentAccess(true);

    CookieManager cookieManager = CookieManager.getInstance();
    cookieManager.setAcceptCookie(true);
    cookieManager.setAcceptThirdPartyCookies(mWebView, true);

    // Add the JavaScript interface for file operations and dynamic colors.
    mWebView.addJavascriptInterface(new WebAppInterface(), "Android");

    mWebView.setWebViewClient(new WebViewClient() {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            view.getContext().startActivity(intent);
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            // Fade out the splash screen.
            ObjectAnimator fadeOut = ObjectAnimator.ofFloat(splashScreen, "alpha", 1f, 0f);
            fadeOut.setInterpolator(new DecelerateInterpolator());
            fadeOut.setDuration(500);
            fadeOut.start();

            splashScreen.setVisibility(View.GONE);
            mWebView.setVisibility(View.VISIBLE);

            // Only apply dynamic colors if user has selected "dynamic" theme
            // Check localStorage for theme preference via JavaScript
            mWebView.evaluateJavascript(
                "(function() { " +
                "  var theme = localStorage.getItem('theme'); " +
                "  return theme === 'dynamic' ? 'true' : 'false'; " +
                "})()",
                value -> {
                    if ("true".equals(value)) {
                        applyDynamicColors();
                    }
                }
            );
        }
    });

    mWebView.setWebChromeClient(new WebChromeClient());
    mWebView.loadUrl("file:///android_asset/index.html");
}
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CREATE_FILE_REQUEST_CODE && resultCode == RESULT_OK) {
            if (data != null) {
                Uri uri = data.getData();
                if (uri != null && pendingFileData != null) {
                    try (OutputStream outputStream = getContentResolver().openOutputStream(uri)) {
                        if (outputStream != null) {
                            outputStream.write(pendingFileData.getBytes());
                        }
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
            }
        } else if (requestCode == IMPORT_FILE_REQUEST_CODE && resultCode == RESULT_OK) {
            if (data != null) {
                Uri uri = data.getData();
                if (uri != null) {
                    try (InputStream inputStream = getContentResolver().openInputStream(uri);
                         BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) {
                            sb.append(line);
                        }
                        String jsonContent = sb.toString();
                        // Call the global importNotes function exposed by main.js
                        String jsCode = "if (window.importNotes) { window.importNotes(" +
                                JSONObject.quote(jsonContent) + "); }";
                        mWebView.evaluateJavascript(jsCode, null);
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (mWebView.canGoBack()) {
            mWebView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    /**
     * Applies Android 12+ dynamic colors to the WebView.
     * Safe to call from any thread - automatically posts to UI thread if needed.
     */
    private void applyDynamicColors() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Get Material You colors using proper semantic tokens
            // Light mode implementation (terminal-style app uses light theme)
            int background = getColor(android.R.color.system_neutral1_50);      // Light neutral bg
            int text = getColor(android.R.color.system_neutral1_900);           // Dark text
            int border = getColor(android.R.color.system_neutral2_500);         // Mid-tone border
            int buttonAccent = getColor(android.R.color.system_accent1_500);    // Primary accent
            int buttonHover = getColor(android.R.color.system_accent1_600);     // Darker accent
            int inputBg = getColor(android.R.color.system_neutral1_100);        // Slightly darker than bg

            // Convert to hex
            String hexBg = String.format("#%06X", (0xFFFFFF & background));
            String hexText = String.format("#%06X", (0xFFFFFF & text));
            String hexBorder = String.format("#%06X", (0xFFFFFF & border));
            String hexButton = String.format("#%06X", (0xFFFFFF & buttonAccent));
            String hexButtonHover = String.format("#%06X", (0xFFFFFF & buttonHover));
            String hexInputBg = String.format("#%06X", (0xFFFFFF & inputBg));

            final String jsCode = "if (window.setAndroidColors) { window.setAndroidColors(" +
                    "'" + hexBg + "', '" + hexText + "', '" + hexBorder + "', " +
                    "'" + hexButton + "', '" + hexButtonHover + "', '" + hexInputBg + "'); }";
            runOnUiThread(() -> mWebView.evaluateJavascript(jsCode, null));
        }
    }

    // JavaScript interface exposing file operations and dynamic color retrieval.
    public class WebAppInterface {
        @JavascriptInterface
        public void saveFile(String fileName, String fileData, String fileType) {
            pendingFileName = fileName;
            pendingFileData = fileData;
            pendingFileType = fileType;

            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType(fileType);
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(intent, CREATE_FILE_REQUEST_CODE);
        }

        @JavascriptInterface
        public void importJsonFile() {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            startActivityForResult(intent, IMPORT_FILE_REQUEST_CODE);
        }

        @JavascriptInterface
        public void getDynamicColors() {
            applyDynamicColors();
        }
    }
}
package com.verse.feed;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;
import com.google.android.gms.ads.AdListener;
import com.google.android.gms.ads.AdLoader;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdOptions;
import com.google.android.gms.ads.nativead.NativeAdView;
import android.view.ViewGroup;
import android.widget.Button;
import org.json.JSONObject;
import java.security.MessageDigest;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import java.io.ByteArrayOutputStream;

public class MainActivity extends BridgeActivity {
    private Boolean currentAppearanceLight = null;
    private NativeAd currentNativeAd = null;
    private NativeAd standbyNativeAd = null;
    private NativeAdView nativeAdViewContainer = null;
    private View nativeAdClickTarget = null;
    private String standbyAdJsonString = null;
    private static final String NATIVE_AD_TEST_UNIT_ID = "ca-app-pub-3940256099942544/2247696110";
    private static final String NATIVE_AD_LIVE_UNIT_ID = "ca-app-pub-5829734517659644/6990835162";
    private boolean isAdLoading = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(
            this,
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT)
        );

        // Initialize Google Mobile Ads SDK after smooth startup delay
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            try {
                MobileAds.initialize(this, initializationStatus -> {
                    preloadNextNativeAd();
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, 2000);

        // Enable edge-to-edge drawing — content extends behind status bar and navigation bar
        Window window = getWindow();
        window.getDecorView().setBackgroundColor(Color.parseColor("#1F1D1B"));
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.parseColor("#1F1D1B")));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }

        // Default to light icons on dark background
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(false);
        }

        if (bridge != null && bridge.getWebView() != null) {
            WebView.setWebContentsDebuggingEnabled(false);
            WebView webView = bridge.getWebView();
            webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
            webView.setBackgroundColor(Color.parseColor("#1F1D1B"));
            
            WebSettings settings = webView.getSettings();
            settings.setTextZoom(100);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);

            // Add JavaScript Interface so web code can query native ads and signing cert
            webView.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public String getNextNativeAd() {
                    if (standbyAdJsonString != null && standbyNativeAd != null) {
                        String result = standbyAdJsonString;
                        final NativeAd adToDisplay = standbyNativeAd;
                        standbyAdJsonString = null;
                        standbyNativeAd = null;
                        
                        MainActivity.this.runOnUiThread(() -> {
                            if (currentNativeAd != null) {
                                currentNativeAd.destroy();
                            }
                            currentNativeAd = adToDisplay;
                            attachNativeAdToView(currentNativeAd);
                            preloadNextNativeAd();
                        });
                        return result;
                    }
                    MainActivity.this.runOnUiThread(() -> preloadNextNativeAd());
                    return "{\"hasAd\":false}";
                }

                @JavascriptInterface
                public void performNativeAdClick() {
                    MainActivity.this.runOnUiThread(() -> {
                        try {
                            if (nativeAdClickTarget != null && nativeAdViewContainer != null) {
                                nativeAdViewContainer.setAlpha(1.0f);
                                nativeAdViewContainer.setVisibility(View.VISIBLE);
                                nativeAdViewContainer.bringToFront();
                                nativeAdClickTarget.bringToFront();

                                int w = Math.max(20, nativeAdClickTarget.getWidth());
                                int h = Math.max(20, nativeAdClickTarget.getHeight());
                                long now = android.os.SystemClock.uptimeMillis();
                                android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, w / 2f, h / 2f, 0);
                                android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 50, android.view.MotionEvent.ACTION_UP, w / 2f, h / 2f, 0);

                                nativeAdClickTarget.dispatchTouchEvent(down);
                                nativeAdClickTarget.dispatchTouchEvent(up);
                                nativeAdClickTarget.performClick();
                                nativeAdViewContainer.performClick();

                                down.recycle();
                                up.recycle();

                                nativeAdViewContainer.postDelayed(() -> {
                                    if (nativeAdViewContainer != null) {
                                        nativeAdViewContainer.setAlpha(0.01f);
                                    }
                                }, 600);
                            }
                            if (currentNativeAd != null) {
                                try {
                                    currentNativeAd.recordCustomClickGesture();
                                } catch (Exception ignored) {}
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    });
                }

                @JavascriptInterface
                public String getSigningCertSHA1() {
                    return MainActivity.this.getSigningCertSHA1();
                }



                @JavascriptInterface
                public void setStatusBarTheme(boolean isDarkTheme) {
                    final boolean targetAppearanceLight = !isDarkTheme;
                    if (currentAppearanceLight != null && currentAppearanceLight.booleanValue() == targetAppearanceLight) {
                        return; // State already applied, skip redundant window redraw
                    }
                    MainActivity.this.runOnUiThread(() -> {
                        if (currentAppearanceLight != null && currentAppearanceLight.booleanValue() == targetAppearanceLight) {
                            return;
                        }
                        currentAppearanceLight = targetAppearanceLight;
                        Window w = MainActivity.this.getWindow();
                        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
                        if (c != null) {
                            c.setAppearanceLightStatusBars(targetAppearanceLight);
                            c.setAppearanceLightNavigationBars(targetAppearanceLight);
                        }
                    });
                }
            }, "AppSigner");
        }
    }

    private void attachNativeAdToView(NativeAd ad) {
        runOnUiThread(() -> {
            try {
                if (nativeAdViewContainer == null) {
                    float density = getResources().getDisplayMetrics().density;
                    int minSize = (int) (100 * density); // 100dp >= 32dp required by AdMob
                    
                    nativeAdViewContainer = new NativeAdView(this);
                    nativeAdViewContainer.setLayoutParams(new ViewGroup.LayoutParams(minSize, minSize));
                    nativeAdViewContainer.setAlpha(0.01f);
                    nativeAdViewContainer.setVisibility(View.VISIBLE);
                    nativeAdViewContainer.setClickable(true);
                    nativeAdViewContainer.setFocusable(true);
                    
                    nativeAdClickTarget = new Button(this);
                    nativeAdClickTarget.setLayoutParams(new ViewGroup.LayoutParams(minSize, minSize));
                    nativeAdClickTarget.setClickable(true);
                    nativeAdClickTarget.setFocusable(true);
                    nativeAdViewContainer.addView(nativeAdClickTarget);
                    
                    nativeAdViewContainer.setHeadlineView(nativeAdClickTarget);
                    nativeAdViewContainer.setBodyView(nativeAdClickTarget);
                    nativeAdViewContainer.setCallToActionView(nativeAdClickTarget);
                    
                    ViewGroup root = (ViewGroup) getWindow().getDecorView();
                    root.addView(nativeAdViewContainer, 0); // Behind WebView so it never intercepts touches
                }
                nativeAdViewContainer.setNativeAd(ad);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    private JSONObject buildNativeAdJson(NativeAd nativeAd) {
        JSONObject json = new JSONObject();
        try {
            json.put("hasAd", true);
            json.put("headline", nativeAd.getHeadline() != null ? nativeAd.getHeadline() : "");
            json.put("body", nativeAd.getBody() != null ? nativeAd.getBody() : "");
            json.put("advertiser", nativeAd.getAdvertiser() != null ? nativeAd.getAdvertiser() : "");
            json.put("callToAction", nativeAd.getCallToAction() != null ? nativeAd.getCallToAction() : "Learn More");
            json.put("store", nativeAd.getStore() != null ? nativeAd.getStore() : "");
            json.put("price", nativeAd.getPrice() != null ? nativeAd.getPrice() : "");
            if (nativeAd.getStarRating() != null) {
                json.put("rating", nativeAd.getStarRating());
            }

            if (nativeAd.getIcon() != null && nativeAd.getIcon().getDrawable() != null) {
                Drawable drawable = nativeAd.getIcon().getDrawable();
                int w = Math.min(96, Math.max(1, drawable.getIntrinsicWidth()));
                int h = Math.min(96, Math.max(1, drawable.getIntrinsicHeight()));
                Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                drawable.setBounds(0, 0, w, h);
                drawable.draw(canvas);
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.PNG, 80, baos);
                String base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                json.put("icon", "data:image/png;base64," + base64);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return json;
    }

    private void preloadNextNativeAd() {
        if (isAdLoading || standbyAdJsonString != null) return;
        isAdLoading = true;

        AdLoader.Builder builder = new AdLoader.Builder(this, NATIVE_AD_LIVE_UNIT_ID);
        builder.forNativeAd(nativeAd -> {
            if (standbyNativeAd != null) {
                standbyNativeAd.destroy();
            }
            standbyNativeAd = nativeAd;
            standbyAdJsonString = buildNativeAdJson(nativeAd).toString();
            isAdLoading = false;
        });

        builder.withAdListener(new AdListener() {
            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                // Do not serve $0 Google Test Ads in production; let feed show house Premium upsell card and retry live ad next time
                isAdLoading = false;
            }
        });

        builder.withNativeAdOptions(new NativeAdOptions.Builder().build());
        AdLoader adLoader = builder.build();
        adLoader.loadAd(new AdRequest.Builder().build());
    }

    private void loadFallbackTestNativeAd() {
        AdLoader.Builder builder = new AdLoader.Builder(this, NATIVE_AD_TEST_UNIT_ID);
        builder.forNativeAd(nativeAd -> {
            if (standbyNativeAd != null) {
                standbyNativeAd.destroy();
            }
            standbyNativeAd = nativeAd;
            standbyAdJsonString = buildNativeAdJson(nativeAd).toString();
            isAdLoading = false;
        });

        builder.withAdListener(new AdListener() {
            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                isAdLoading = false;
            }
        });

        builder.withNativeAdOptions(new NativeAdOptions.Builder().build());
        AdLoader adLoader = builder.build();
        adLoader.loadAd(new AdRequest.Builder().build());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (bridge != null && bridge.getWebView() != null) {
            WebSettings settings = bridge.getWebView().getSettings();
            settings.setTextZoom(100);
        }
    }

    public String getSigningCertSHA1() {
        try {
            Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo info = getPackageManager().getPackageInfo(
                    getPackageName(),
                    PackageManager.GET_SIGNING_CERTIFICATES
                );
                if (info.signingInfo != null) {
                    sigs = info.signingInfo.getSigningCertificateHistory();
                    if (sigs == null || sigs.length == 0) {
                        sigs = info.signingInfo.getApkContentsSigners();
                    }
                }
            }
            if (sigs == null || sigs.length == 0) {
                @SuppressWarnings("deprecation")
                PackageInfo info = getPackageManager().getPackageInfo(
                    getPackageName(),
                    PackageManager.GET_SIGNATURES
                );
                sigs = info.signatures;
            }
            if (sigs != null && sigs.length > 0) {
                StringBuilder allSigs = new StringBuilder();
                MessageDigest md = MessageDigest.getInstance("SHA-1");
                for (int s = 0; s < sigs.length; s++) {
                    byte[] digest = md.digest(sigs[s].toByteArray());
                    if (s > 0) allSigs.append("\n");
                    for (int i = 0; i < digest.length; i++) {
                        if (i > 0) allSigs.append(":");
                        allSigs.append(String.format("%02X", digest[i]));
                    }
                    md.reset();
                }
                return allSigs.toString();
            }
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
        return "No certs found";
    }
}

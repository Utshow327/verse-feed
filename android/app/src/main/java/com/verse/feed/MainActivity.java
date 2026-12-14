package com.verse.feed;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;
import com.google.android.gms.ads.AdListener;
import com.google.android.gms.ads.AdLoader;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdValue;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.nativead.MediaView;
import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdOptions;
import com.google.android.gms.ads.nativead.NativeAdView;
import com.google.android.play.core.review.ReviewInfo;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;
import com.google.firebase.analytics.FirebaseAnalytics;
import org.json.JSONObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class MainActivity extends BridgeActivity {
    private static class StandbyAdEntry {
        final NativeAd ad;
        final long loadedAtMs;
        StandbyAdEntry(NativeAd ad, long loadedAtMs) {
            this.ad = ad;
            this.loadedAtMs = loadedAtMs;
        }
    }

    private static final int MAX_STANDBY_ADS = 2;
    private static final long AD_EXPIRY_MS = 50L * 60L * 1000L;
    private static final long LIVE_AD_PACING_MS = 2500L;
    private volatile int nativeAdsLoadedCount = 0;
    private volatile int nativeAdsFailedCount = 0;
    private volatile int lastAdErrorCode = -1;
    private volatile String lastAdErrorMessage = "none";
    private volatile long lastAdLoadCompletedElapsedMs = 0L;

    private Boolean currentAppearanceLight = null;
    private volatile NativeAd currentNativeAd = null;
    private final ArrayDeque<StandbyAdEntry> standbyAdQueue = new ArrayDeque<>();
    private volatile String currentNativeAdSlotId = null;
    private NativeAd boundNativeAd = null;
    private Boolean boundOverlayDarkTheme = null;
    private int lastOverlayLeftPx = -1;
    private int lastOverlayTopPx = -1;
    private int lastOverlayWidthPx = -1;
    private int lastOverlayHeightPx = -1;
    private volatile boolean isOverlayAnimatingOut = false;
    private volatile boolean isOverlayAnimatingIn = false;

    private SwipeableNativeAdFrame nativeAdOverlayWrapper = null;
    private NativeAdView nativeAdView = null;
    private LinearLayout nativeAdInnerLayout = null;
    private LinearLayout nativeAdHeaderRow = null;
    private LinearLayout nativeAdHeaderTextCol = null;
    private TextView nativeAdBadgeView = null;
    private MediaView nativeAdMediaView = null;
    private ImageView nativeAdIconView = null;
    private TextView nativeAdHeadlineView = null;
    private TextView nativeAdAdvertiserView = null;
    private TextView nativeAdBodyView = null;
    private Button nativeAdCtaView = null;

    private static final String NATIVE_AD_LIVE_UNIT_ID = "ca-app-pub-5829734517659644/6990835162";
    private static final String NATIVE_AD_TEST_UNIT_ID = "ca-app-pub-3940256099942544/2247696110";
    private static String getActiveNativeAdUnitId() {
        return BuildConfig.DEBUG ? NATIVE_AD_TEST_UNIT_ID : NATIVE_AD_LIVE_UNIT_ID;
    }
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable adRetryRunnable = this::preloadNextNativeAd;
    private volatile boolean isMobileAdsInitialized = false;
    private volatile boolean isMobileAdsInitializing = false;
    private volatile boolean isAdLoading = false;
    private volatile boolean pendingPreloadRequest = false;
    private volatile boolean userHasScrolledFeed = false;
    private volatile boolean isActivityResumed = true;
    private volatile int consecutiveAdLoadFailures = 0;
    private volatile long nextAllowedAdLoadElapsedMs = 0L;
    private volatile boolean isPremiumNativeUser = false;
    private volatile boolean umpInitStarted = false;
    private volatile boolean umpCanRequestAds = false;
    private ConsentInformation consentInformation = null;
    private FirebaseAnalytics firebaseAnalytics;
    private final Runnable umpFallbackRunnable = () -> {
        if (!umpInitStarted && !isPremiumNativeUser && !isFinishing() && !isDestroyed()) {
            initUmpConsentAndAds();
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(
            this,
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT)
        );
        super.onCreate(savedInstanceState);
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }
        if (getActionBar() != null) {
            getActionBar().hide();
        }
        View contentRoot = findViewById(android.R.id.content);
        if (contentRoot != null) {
            ViewCompat.setOnApplyWindowInsetsListener(contentRoot, (v, insets) -> insets);
        }
        try {
            firebaseAnalytics = FirebaseAnalytics.getInstance(this);
        } catch (Exception e) {
            if (BuildConfig.DEBUG) e.printStackTrace();
        }

        // Safety fallback: JS normally calls AppSigner.initAdsWithConsent(isPremium) right after RevenueCat resolves.
        // Only run UMP automatically if JS hasn't called it within 4.5s and user is not Premium.
        mainHandler.postDelayed(umpFallbackRunnable, 4500);

        Window window = getWindow();
        window.getDecorView().setBackgroundColor(Color.parseColor("#1F1D1B"));
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.parseColor("#1F1D1B")));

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
            disableLegacyFileUrlAccess(settings);

            webView.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void initAdsWithConsent(boolean isPremium) {
                    isPremiumNativeUser = isPremium;
                    if (isPremium) {
                        setPremiumStatus(true);
                        return;
                    }
                    MainActivity.this.runOnUiThread(MainActivity.this::initUmpConsentAndAds);
                }

                @JavascriptInterface
                public boolean canRequestAds() {
                    if (isPremiumNativeUser) return false;
                    if (umpCanRequestAds || isMobileAdsInitialized) return true;
                    try {
                        if (consentInformation != null && consentInformation.canRequestAds()) {
                            umpCanRequestAds = true;
                            return true;
                        }
                    } catch (Exception ignored) {}
                    return false;
                }

                @JavascriptInterface
                public boolean hasStandbyNativeAd(String slotId) {
                    if (isPremiumNativeUser) return false;
                    List<NativeAd> expiredToDestroy = new ArrayList<>();
                    boolean hasAd;
                    synchronized (MainActivity.this) {
                        pruneExpiredStandbyAdsLocked(expiredToDestroy);
                        if (slotId != null && !slotId.isEmpty() && slotId.equals(currentNativeAdSlotId) && currentNativeAd != null) {
                            hasAd = true;
                        } else {
                            hasAd = !standbyAdQueue.isEmpty();
                        }
                    }
                    destroyNativeAdsSafely(expiredToDestroy);
                    return hasAd;
                }

                @JavascriptInterface
                public void preloadNativeAd() {
                    if (isPremiumNativeUser) return;
                    userHasScrolledFeed = true;
                    MainActivity.this.runOnUiThread(() -> {
                        if (isPremiumNativeUser) return;
                        if (!isMobileAdsInitialized) {
                            pendingPreloadRequest = true;
                            return;
                        }
                        preloadNextNativeAd();
                    });
                }

                @JavascriptInterface
                public boolean isDebugBuild() {
                    return BuildConfig.DEBUG;
                }

                @JavascriptInterface
                public void requestInAppReview() {
                    MainActivity.this.runOnUiThread(() -> {
                        try {
                            ReviewManager manager = ReviewManagerFactory.create(MainActivity.this);
                            manager.requestReviewFlow().addOnCompleteListener(task -> {
                                if (task.isSuccessful()) {
                                    ReviewInfo reviewInfo = task.getResult();
                                    if (reviewInfo != null && !isFinishing() && !isDestroyed()) {
                                        manager.launchReviewFlow(MainActivity.this, reviewInfo);
                                        try {
                                            if (firebaseAnalytics != null) {
                                                Bundle b = new Bundle();
                                                firebaseAnalytics.logEvent("in_app_review_launched", b);
                                            }
                                        } catch (Exception ignored) {}
                                    }
                                }
                            });
                        } catch (Exception ignored) {}
                    });
                }

                @JavascriptInterface
                public String getNativeAdDebugStatus() {
                    int qSize;
                    synchronized (MainActivity.this) {
                        qSize = standbyAdQueue.size();
                    }
                    String mode = BuildConfig.DEBUG ? "TEST" : "LIVE";
                    String errPart = lastAdErrorCode >= 0
                        ? (" | LastErr: " + lastAdErrorCode + " (" + lastAdErrorMessage + ")")
                        : " | LastErr: none";
                    return mode
                        + " | Loaded: " + nativeAdsLoadedCount
                        + " | Failed: " + nativeAdsFailedCount
                        + " | Queue: " + qSize
                        + " | Loading: " + (isAdLoading ? "yes" : "no")
                        + errPart;
                }

                @JavascriptInterface
                public boolean activateNativeAdForSlot(String slotId) {
                    if (isPremiumNativeUser) return false;
                    userHasScrolledFeed = true;
                    List<NativeAd> expiredToDestroy = new ArrayList<>();
                    synchronized (MainActivity.this) {
                        pruneExpiredStandbyAdsLocked(expiredToDestroy);
                        if (slotId != null && !slotId.isEmpty() && slotId.equals(currentNativeAdSlotId) && currentNativeAd != null) {
                            destroyNativeAdsSafely(expiredToDestroy);
                            MainActivity.this.runOnUiThread(() -> {
                                if (isPremiumNativeUser) {
                                    hideNativeAdOverlayInternal();
                                    return;
                                }
                                if (isMobileAdsInitialized) {
                                    preloadNextNativeAd();
                                } else {
                                    pendingPreloadRequest = true;
                                }
                            });
                            return true;
                        }
                        if (!standbyAdQueue.isEmpty()) {
                            StandbyAdEntry entry = standbyAdQueue.pollFirst();
                            final NativeAd adToDisplay = entry.ad;
                            final NativeAd oldAd = currentNativeAd;
                            currentNativeAd = adToDisplay;
                            currentNativeAdSlotId = (slotId != null && !slotId.isEmpty()) ? slotId : ("slot_" + System.currentTimeMillis());
                            // Recording a real impression improves AdMob Show Rate, so clear prior NO_FILL backoff cleanly
                            consecutiveAdLoadFailures = 0;
                            nextAllowedAdLoadElapsedMs = 0L;
                            destroyNativeAdsSafely(expiredToDestroy);
                            MainActivity.this.runOnUiThread(() -> {
                                if (isPremiumNativeUser) {
                                    hideNativeAdOverlayInternal();
                                    try { adToDisplay.destroy(); } catch (Exception ignored) {}
                                    if (oldAd != null && oldAd != adToDisplay) {
                                        try { oldAd.destroy(); } catch (Exception ignored) {}
                                    }
                                    return;
                                }
                                if (oldAd != null && oldAd != adToDisplay) {
                                    if (boundNativeAd == oldAd) {
                                        if (nativeAdOverlayWrapper != null) {
                                            nativeAdOverlayWrapper.removeAllViews();
                                        }
                                        nativeAdView = null;
                                        boundNativeAd = null;
                                    }
                                    try { oldAd.destroy(); } catch (Exception ignored) {}
                                }
                                logSimpleEvent("native_ad_shown", "native");
                                if (isMobileAdsInitialized) {
                                    mainHandler.removeCallbacks(adRetryRunnable);
                                    mainHandler.postDelayed(adRetryRunnable, 1200L);
                                } else {
                                    pendingPreloadRequest = true;
                                }
                            });
                            return true;
                        }
                    }
                    destroyNativeAdsSafely(expiredToDestroy);
                    MainActivity.this.runOnUiThread(() -> {
                        if (isPremiumNativeUser) return;
                        if (isMobileAdsInitialized) preloadNextNativeAd();
                        else pendingPreloadRequest = true;
                    });
                    return false;
                }

                @JavascriptInterface
                public boolean activateNextNativeAd() {
                    return activateNativeAdForSlot(null);
                }

                @JavascriptInterface
                public void showNativeAdOverlay(float cssLeft, float cssTop, float cssWidth, float cssHeight, boolean isDarkTheme) {
                    MainActivity.this.runOnUiThread(() -> {
                        try {
                            if (isPremiumNativeUser) {
                                hideNativeAdOverlayInternal();
                                return;
                            }
                            if (isOverlayAnimatingOut || isOverlayAnimatingIn) {
                                return;
                            }
                            final NativeAd ad;
                            synchronized (MainActivity.this) {
                                ad = currentNativeAd;
                            }
                            if (ad == null || bridge == null || bridge.getWebView() == null || isFinishing() || isDestroyed()) {
                                hideNativeAdOverlayInternal();
                                return;
                            }
                            ensureNativeAdOverlayCreated();
                            if (nativeAdOverlayWrapper == null) return;

                            WebView wv = bridge.getWebView();
                            float density = getResources().getDisplayMetrics().density;
                            int[] wvLoc = new int[2];
                            wv.getLocationInWindow(wvLoc);

                            ViewGroup contentRoot = findViewById(android.R.id.content);
                            if (contentRoot == null) return;
                            int[] rootLoc = new int[2];
                            contentRoot.getLocationInWindow(rootLoc);

                            int leftPx = Math.max(0, Math.round((wvLoc[0] - rootLoc[0]) + (cssLeft * density)));
                            int topPx = Math.max(0, Math.round((wvLoc[1] - rootLoc[1]) + (cssTop * density)));
                            int widthPx = Math.max(dp(200), Math.round(cssWidth * density));
                            int heightPx = Math.max(dp(180), Math.round(cssHeight * density));

                            boolean needsNewBind = (boundNativeAd != ad || nativeAdView == null);
                            boolean wasHidden = (nativeAdOverlayWrapper.getVisibility() != View.VISIBLE);
                            boolean geomChanged = needsNewBind || wasHidden
                                || Math.abs(leftPx - lastOverlayLeftPx) > 1
                                || Math.abs(topPx - lastOverlayTopPx) > 1
                                || Math.abs(widthPx - lastOverlayWidthPx) > 1
                                || Math.abs(heightPx - lastOverlayHeightPx) > 1;

                            if (geomChanged) {
                                lastOverlayLeftPx = leftPx;
                                lastOverlayTopPx = topPx;
                                lastOverlayWidthPx = widthPx;
                                lastOverlayHeightPx = heightPx;
                                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(widthPx, heightPx);
                                lp.leftMargin = leftPx;
                                lp.topMargin = topPx;
                                nativeAdOverlayWrapper.setLayoutParams(lp);
                            }

                            if (wasHidden) {
                                nativeAdOverlayWrapper.animate().cancel();
                                nativeAdOverlayWrapper.setTranslationX(0f);
                                nativeAdOverlayWrapper.setAlpha(1.0f);
                                nativeAdOverlayWrapper.setVisibility(View.VISIBLE);
                                nativeAdOverlayWrapper.bringToFront();
                            }

                            if (needsNewBind) {
                                bindNativeAdToVisibleOverlay(ad, isDarkTheme);
                                forceMeasureAndLayoutOverlay(leftPx, topPx, widthPx, heightPx);
                            } else if (boundOverlayDarkTheme == null || boundOverlayDarkTheme.booleanValue() != isDarkTheme) {
                                applyNativeAdOverlayTheme(isDarkTheme);
                                forceMeasureAndLayoutOverlay(leftPx, topPx, widthPx, heightPx);
                            } else if (geomChanged) {
                                forceMeasureAndLayoutOverlay(leftPx, topPx, widthPx, heightPx);
                            }
                        } catch (Exception e) {
                            if (BuildConfig.DEBUG) e.printStackTrace();
                        }
                    });
                }

                @JavascriptInterface
                public void slideInNativeAdOverlay(float cssLeft, float cssTop, float cssWidth, float cssHeight, float startCssDeltaX, int durationMs, boolean isDarkTheme) {
                    MainActivity.this.runOnUiThread(() -> {
                        try {
                            if (isPremiumNativeUser) {
                                hideNativeAdOverlayInternal();
                                return;
                            }
                            final NativeAd ad;
                            synchronized (MainActivity.this) {
                                ad = currentNativeAd;
                            }
                            if (ad == null || bridge == null || bridge.getWebView() == null || isFinishing() || isDestroyed()) {
                                hideNativeAdOverlayInternal();
                                return;
                            }
                            ensureNativeAdOverlayCreated();
                            if (nativeAdOverlayWrapper == null) return;

                            WebView wv = bridge.getWebView();
                            float density = getResources().getDisplayMetrics().density;
                            int[] wvLoc = new int[2];
                            wv.getLocationInWindow(wvLoc);

                            ViewGroup contentRoot = findViewById(android.R.id.content);
                            if (contentRoot == null) return;
                            int[] rootLoc = new int[2];
                            contentRoot.getLocationInWindow(rootLoc);

                            int leftPx = Math.max(0, Math.round((wvLoc[0] - rootLoc[0]) + (cssLeft * density)));
                            int topPx = Math.max(0, Math.round((wvLoc[1] - rootLoc[1]) + (cssTop * density)));
                            int widthPx = Math.max(dp(200), Math.round(cssWidth * density));
                            int heightPx = Math.max(dp(180), Math.round(cssHeight * density));

                            boolean needsNewBind = (boundNativeAd != ad || nativeAdView == null);
                            boolean wasHidden = (nativeAdOverlayWrapper.getVisibility() != View.VISIBLE);
                            boolean geomChanged = needsNewBind || wasHidden
                                || Math.abs(leftPx - lastOverlayLeftPx) > 1
                                || Math.abs(topPx - lastOverlayTopPx) > 1
                                || Math.abs(widthPx - lastOverlayWidthPx) > 1
                                || Math.abs(heightPx - lastOverlayHeightPx) > 1;

                            if (geomChanged) {
                                lastOverlayLeftPx = leftPx;
                                lastOverlayTopPx = topPx;
                                lastOverlayWidthPx = widthPx;
                                lastOverlayHeightPx = heightPx;
                                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(widthPx, heightPx);
                                lp.leftMargin = leftPx;
                                lp.topMargin = topPx;
                                nativeAdOverlayWrapper.setLayoutParams(lp);
                            }

                            isOverlayAnimatingOut = false;
                            nativeAdOverlayWrapper.animate().cancel();
                            nativeAdOverlayWrapper.setAlpha(1.0f);
                            nativeAdOverlayWrapper.setVisibility(View.VISIBLE);
                            nativeAdOverlayWrapper.bringToFront();

                            if (needsNewBind) {
                                bindNativeAdToVisibleOverlay(ad, isDarkTheme);
                                forceMeasureAndLayoutOverlay(leftPx, topPx, widthPx, heightPx);
                            } else if (boundOverlayDarkTheme == null || boundOverlayDarkTheme.booleanValue() != isDarkTheme) {
                                applyNativeAdOverlayTheme(isDarkTheme);
                                forceMeasureAndLayoutOverlay(leftPx, topPx, widthPx, heightPx);
                            } else if (geomChanged) {
                                forceMeasureAndLayoutOverlay(leftPx, topPx, widthPx, heightPx);
                            }

                            int clampedDuration = Math.max(120, Math.min(340, durationMs));
                            float startPx = startCssDeltaX * density;
                            if (Math.abs(startPx) < 2f) {
                                isOverlayAnimatingIn = false;
                                nativeAdOverlayWrapper.setTranslationX(0f);
                            } else {
                                isOverlayAnimatingIn = true;
                                nativeAdOverlayWrapper.setTranslationX(startPx);
                                nativeAdOverlayWrapper.animate()
                                    .translationX(0f)
                                    .setDuration(clampedDuration)
                                    .setInterpolator(new DecelerateInterpolator())
                                    .withEndAction(() -> isOverlayAnimatingIn = false)
                                    .start();
                            }
                        } catch (Exception e) {
                            isOverlayAnimatingIn = false;
                            if (BuildConfig.DEBUG) e.printStackTrace();
                        }
                    });
                }

                @JavascriptInterface
                public void setNativeAdOverlayOffset(float cssDeltaX) {
                    MainActivity.this.runOnUiThread(() -> {
                        if (nativeAdOverlayWrapper != null && nativeAdOverlayWrapper.getVisibility() == View.VISIBLE && !isOverlayAnimatingOut) {
                            isOverlayAnimatingIn = false;
                            nativeAdOverlayWrapper.animate().cancel();
                            float density = getResources().getDisplayMetrics().density;
                            nativeAdOverlayWrapper.setTranslationX(cssDeltaX * density);
                        }
                    });
                }

                @JavascriptInterface
                public void finishNativeAdOverlaySwipe(int exitDirection) {
                    MainActivity.this.runOnUiThread(() -> {
                        isOverlayAnimatingIn = false;
                        if (nativeAdOverlayWrapper == null || nativeAdOverlayWrapper.getVisibility() != View.VISIBLE) {
                            isOverlayAnimatingOut = false;
                            return;
                        }
                        nativeAdOverlayWrapper.animate().cancel();
                        if (exitDirection == 0) {
                            isOverlayAnimatingOut = false;
                            nativeAdOverlayWrapper.animate()
                                .translationX(0f)
                                .setDuration(200)
                                .setInterpolator(new DecelerateInterpolator())
                                .start();
                        } else {
                            isOverlayAnimatingOut = true;
                            int screenWidthPx = getResources().getDisplayMetrics().widthPixels;
                            float targetX = exitDirection < 0 ? -screenWidthPx : screenWidthPx;
                            nativeAdOverlayWrapper.animate()
                                .translationX(targetX)
                                .setDuration(240)
                                .setInterpolator(new DecelerateInterpolator())
                                .withEndAction(MainActivity.this::hideNativeAdOverlayInternal)
                                .start();
                        }
                    });
                }

                @JavascriptInterface
                public void hideNativeAdOverlay() {
                    MainActivity.this.runOnUiThread(MainActivity.this::hideNativeAdOverlayInternal);
                }

                @JavascriptInterface
                public void setPremiumStatus(boolean isPremium) {
                    isPremiumNativeUser = isPremium;
                    if (isPremium) {
                        MainActivity.this.runOnUiThread(() -> {
                            pendingPreloadRequest = false;
                            mainHandler.removeCallbacks(adRetryRunnable);
                            hideNativeAdOverlayInternal();
                            if (nativeAdOverlayWrapper != null) {
                                nativeAdOverlayWrapper.removeAllViews();
                            }
                            nativeAdView = null;
                            boundNativeAd = null;
                            List<NativeAd> adsToDestroy = new ArrayList<>();
                            synchronized (MainActivity.this) {
                                currentNativeAdSlotId = null;
                                if (currentNativeAd != null) {
                                    adsToDestroy.add(currentNativeAd);
                                    currentNativeAd = null;
                                }
                                while (!standbyAdQueue.isEmpty()) {
                                    StandbyAdEntry entry = standbyAdQueue.pollFirst();
                                    if (entry != null && entry.ad != null) {
                                        adsToDestroy.add(entry.ad);
                                    }
                                }
                            }
                            destroyNativeAdsSafely(adsToDestroy);
                        });
                    }
                }

                @JavascriptInterface
                public boolean openExternalUrl(String url) {
                    if (url == null) return false;
                    final String trimmed = url.trim();
                    if (trimmed.isEmpty() || trimmed.contains("\n") || trimmed.contains("\r")) {
                        return false;
                    }
                    final Uri parsed;
                    try {
                        parsed = Uri.parse(trimmed);
                    } catch (Exception e) {
                        return false;
                    }
                    final String scheme = parsed.getScheme() != null ? parsed.getScheme().toLowerCase() : "";
                    if ("https".equals(scheme)) {
                        if (parsed.getHost() == null || parsed.getHost().trim().isEmpty()) return false;
                    } else if (!"mailto".equals(scheme)) {
                        return false;
                    }
                    MainActivity.this.runOnUiThread(() -> {
                        try {
                            Intent intent = new Intent(Intent.ACTION_VIEW, parsed);
                            if ("https".equals(scheme)) {
                                intent.addCategory(Intent.CATEGORY_BROWSABLE);
                            }
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(intent);
                        } catch (Exception e) {
                            if (BuildConfig.DEBUG) e.printStackTrace();
                        }
                    });
                    return true;
                }

                @JavascriptInterface
                public boolean areSystemNotificationsEnabled() {
                    try {
                        return NotificationManagerCompat.from(MainActivity.this).areNotificationsEnabled();
                    } catch (Exception e) {
                        return false;
                    }
                }

                @JavascriptInterface
                public boolean openNotificationSettings() {
                    MainActivity.this.runOnUiThread(() -> {
                        try {
                            Intent intent;
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                            } else {
                                intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", getPackageName(), null));
                            }
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(intent);
                        } catch (Exception e) {
                            try {
                                Intent fallback = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", getPackageName(), null));
                                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(fallback);
                            } catch (Exception ignored) {}
                        }
                    });
                    return true;
                }

                @JavascriptInterface
                public boolean isPrivacyOptionsRequired() {
                    try {
                        if (consentInformation == null) {
                            consentInformation = UserMessagingPlatform.getConsentInformation(MainActivity.this);
                        }
                        return consentInformation.getPrivacyOptionsRequirementStatus()
                            == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
                    } catch (Exception e) {
                        return false;
                    }
                }

                @JavascriptInterface
                public void showPrivacyOptionsForm() {
                    MainActivity.this.runOnUiThread(() -> {
                        try {
                            UserMessagingPlatform.showPrivacyOptionsForm(MainActivity.this, formError -> {
                                notifyWebViewAdPrivacy();
                                if (!isPremiumNativeUser && consentInformation != null && consentInformation.canRequestAds()) {
                                    umpCanRequestAds = true;
                                    ensureMobileAdsInitialized();
                                    notifyWebViewAdConsentReady();
                                }
                            });
                        } catch (Exception e) {
                            if (BuildConfig.DEBUG) e.printStackTrace();
                        }
                    });
                }

                @JavascriptInterface
                public void setStatusBarTheme(boolean isDarkTheme) {
                    final boolean targetAppearanceLight = !isDarkTheme;
                    if (currentAppearanceLight != null && currentAppearanceLight.booleanValue() == targetAppearanceLight) {
                        return;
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

            // Dedicated Firebase Analytics WebView bridge
            webView.addJavascriptInterface(new AnalyticsWebInterface(), "AnalyticsWebInterface");
        }

        // Android Back button: let the web app close popups / go back a screen first.
        // Only when there is nothing left to close, minimize the app (instead of killing it).
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                try {
                    if (bridge == null || bridge.getWebView() == null) {
                        moveTaskToBack(true);
                        return;
                    }
                    bridge.getWebView().evaluateJavascript(
                        "(function(){try{return (typeof window.handleAndroidBack==='function') ? !!window.handleAndroidBack() : false;}catch(e){return false;}})()",
                        value -> {
                            if (!"true".equals(value)) {
                                moveTaskToBack(true);
                            }
                        }
                    );
                } catch (Exception e) {
                    moveTaskToBack(true);
                }
            }
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /**
     * Policy-compliant touch container: passes ALL normal taps directly through to AdMob's NativeAdView
     * (zero synthetic clicks), and only intercepts clear horizontal drags so the user can swipe 1:1 to the next verse card.
     */
    private class SwipeableNativeAdFrame extends FrameLayout {
        private final float swipeSlopPx;
        private float downX = 0f;
        private float downY = 0f;
        private long downTimeMs = 0L;
        private long lastMoveEvalMs = 0L;
        private boolean isHorizontalSwipe = false;

        SwipeableNativeAdFrame(Context ctx) {
            super(ctx);
            int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            swipeSlopPx = Math.max(dp(10), slop * 1.15f);
        }

        private void notifyOverlayDragStart() {
            if (bridge != null && bridge.getWebView() != null) {
                bridge.getWebView().evaluateJavascript(
                    "if(typeof window.onNativeOverlayDragStart==='function'){window.onNativeOverlayDragStart();}",
                    null
                );
            }
        }

        private void notifyOverlayDragMove(float deltaCss) {
            if (!Float.isFinite(deltaCss)) return;
            if (bridge != null && bridge.getWebView() != null) {
                bridge.getWebView().evaluateJavascript(
                    "if(typeof window.onNativeOverlayDragMove==='function'){window.onNativeOverlayDragMove(" + deltaCss + ");}",
                    null
                );
            }
        }

        private void notifyOverlayDragEnd(float deltaCss, long elapsedMs) {
            if (!Float.isFinite(deltaCss)) deltaCss = 0f;
            if (bridge != null && bridge.getWebView() != null) {
                bridge.getWebView().evaluateJavascript(
                    "if(typeof window.onNativeOverlayDragEnd==='function'){window.onNativeOverlayDragEnd(" + deltaCss + "," + elapsedMs + ");}",
                    null
                );
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    downTimeMs = SystemClock.uptimeMillis();
                    lastMoveEvalMs = 0L;
                    isHorizontalSwipe = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float dx = Math.abs(ev.getRawX() - downX);
                    float dy = Math.abs(ev.getRawY() - downY);
                    if (dx > swipeSlopPx && dx > dy * 1.2f) {
                        isHorizontalSwipe = true;
                        notifyOverlayDragStart();
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isHorizontalSwipe = false;
                    return false;
                default:
                    return false;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float density = getResources().getDisplayMetrics().density;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    downTimeMs = SystemClock.uptimeMillis();
                    lastMoveEvalMs = 0L;
                    isHorizontalSwipe = false;
                    // Consume touch on empty non-clickable card padding without triggering accidental ad clicks,
                    // while keeping SwipeableNativeAdFrame in the gesture stream so horizontal swipes work anywhere.
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float rawDx = ev.getRawX() - downX;
                    float dx = Math.abs(rawDx);
                    float dy = Math.abs(ev.getRawY() - downY);
                    if (!isHorizontalSwipe && dx > swipeSlopPx && dx > dy * 1.2f) {
                        isHorizontalSwipe = true;
                        notifyOverlayDragStart();
                    }
                    if (isHorizontalSwipe) {
                        animate().cancel();
                        setTranslationX(rawDx);
                        long now = SystemClock.uptimeMillis();
                        if (now - lastMoveEvalMs >= 12L) {
                            lastMoveEvalMs = now;
                            notifyOverlayDragMove(rawDx / density);
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (isHorizontalSwipe) {
                        float rawDx = ev.getRawX() - downX;
                        float deltaCss = rawDx / density;
                        long elapsedMs = Math.max(1L, SystemClock.uptimeMillis() - downTimeMs);
                        isHorizontalSwipe = false;
                        notifyOverlayDragEnd(deltaCss, elapsedMs);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (isHorizontalSwipe) {
                        isHorizontalSwipe = false;
                        notifyOverlayDragEnd(0f, 999L);
                    }
                    return true;
                default:
                    return super.onTouchEvent(ev);
            }
        }
    }

    private void ensureNativeAdOverlayCreated() {
        if (nativeAdOverlayWrapper != null) return;
        ViewGroup contentRoot = findViewById(android.R.id.content);
        if (contentRoot == null) return;
        nativeAdOverlayWrapper = new SwipeableNativeAdFrame(this);
        nativeAdOverlayWrapper.setVisibility(View.GONE);
        nativeAdOverlayWrapper.setClipChildren(true);
        contentRoot.addView(nativeAdOverlayWrapper);
    }

    private void buildFreshNativeAdView(boolean isDarkTheme) {
        ensureNativeAdOverlayCreated();
        nativeAdOverlayWrapper.removeAllViews();

        nativeAdView = new NativeAdView(this);
        nativeAdView.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        nativeAdInnerLayout = new LinearLayout(this);
        nativeAdInnerLayout.setOrientation(LinearLayout.VERTICAL);
        nativeAdInnerLayout.setGravity(Gravity.CENTER);
        nativeAdInnerLayout.setPadding(dp(16), dp(28), dp(16), dp(10));
        nativeAdInnerLayout.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // Mandatory clear "Ad" attribution badge inside NativeAdView (top-left, opposite AdChoices top-right)
        nativeAdBadgeView = new TextView(this);
        nativeAdBadgeView.setText("Ad");
        nativeAdBadgeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        nativeAdBadgeView.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        nativeAdBadgeView.setPadding(dp(7), dp(2), dp(7), dp(2));
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.START
        );
        badgeLp.leftMargin = dp(10);
        badgeLp.topMargin = dp(7);
        nativeAdBadgeView.setLayoutParams(badgeLp);

        // MediaView >= 120dp height (124dp) per AdMob Native Video/Media policy
        nativeAdMediaView = new MediaView(this);
        LinearLayout.LayoutParams mediaLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(124)
        );
        mediaLp.bottomMargin = dp(8);
        nativeAdMediaView.setLayoutParams(mediaLp);
        nativeAdMediaView.setVisibility(View.GONE);
        nativeAdInnerLayout.addView(nativeAdMediaView);

        // Compact header row (Icon + Headline + Advertiser) so MediaView + Text + CTA never clip on compact phones
        nativeAdHeaderRow = new LinearLayout(this);
        nativeAdHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        nativeAdHeaderRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams headerRowLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        headerRowLp.bottomMargin = dp(8);
        nativeAdHeaderRow.setLayoutParams(headerRowLp);

        nativeAdIconView = new ImageView(this);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconLp.rightMargin = dp(10);
        nativeAdIconView.setLayoutParams(iconLp);
        nativeAdIconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        nativeAdIconView.setClipToOutline(true);
        nativeAdHeaderRow.addView(nativeAdIconView);

        nativeAdHeaderTextCol = new LinearLayout(this);
        nativeAdHeaderTextCol.setOrientation(LinearLayout.VERTICAL);
        nativeAdHeaderTextCol.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        LinearLayout.LayoutParams textColLp = new LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1.0f
        );
        nativeAdHeaderTextCol.setLayoutParams(textColLp);

        nativeAdHeadlineView = new TextView(this);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        headLp.bottomMargin = dp(2);
        nativeAdHeadlineView.setLayoutParams(headLp);
        nativeAdHeadlineView.setGravity(Gravity.START);
        nativeAdHeadlineView.setTypeface(Typeface.SERIF, Typeface.BOLD);
        nativeAdHeadlineView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        nativeAdHeadlineView.setMaxLines(2);
        nativeAdHeadlineView.setEllipsize(TextUtils.TruncateAt.END);
        nativeAdHeadlineView.setLineSpacing(dp(2), 1.0f);
        nativeAdHeaderTextCol.addView(nativeAdHeadlineView);

        nativeAdAdvertiserView = new TextView(this);
        LinearLayout.LayoutParams advLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        nativeAdAdvertiserView.setLayoutParams(advLp);
        nativeAdAdvertiserView.setGravity(Gravity.START);
        nativeAdAdvertiserView.setTypeface(Typeface.SERIF, Typeface.NORMAL);
        nativeAdAdvertiserView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        nativeAdAdvertiserView.setMaxLines(1);
        nativeAdAdvertiserView.setEllipsize(TextUtils.TruncateAt.END);
        nativeAdHeaderTextCol.addView(nativeAdAdvertiserView);

        nativeAdHeaderRow.addView(nativeAdHeaderTextCol);
        nativeAdInnerLayout.addView(nativeAdHeaderRow);

        nativeAdBodyView = new TextView(this);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        bodyLp.bottomMargin = dp(12);
        nativeAdBodyView.setLayoutParams(bodyLp);
        nativeAdBodyView.setGravity(Gravity.CENTER);
        nativeAdBodyView.setTypeface(Typeface.SERIF, Typeface.NORMAL);
        nativeAdBodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        nativeAdBodyView.setMaxLines(4);
        nativeAdBodyView.setEllipsize(TextUtils.TruncateAt.END);
        nativeAdBodyView.setLineSpacing(dp(3), 1.0f);
        nativeAdInnerLayout.addView(nativeAdBodyView);

        nativeAdCtaView = new Button(this);
        LinearLayout.LayoutParams ctaLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        nativeAdCtaView.setLayoutParams(ctaLp);
        nativeAdCtaView.setAllCaps(false);
        nativeAdCtaView.setMinHeight(dp(40));
        nativeAdCtaView.setPadding(dp(28), dp(8), dp(28), dp(8));
        nativeAdCtaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        nativeAdCtaView.setTypeface(Typeface.SERIF, Typeface.BOLD);
        nativeAdInnerLayout.addView(nativeAdCtaView);

        nativeAdView.addView(nativeAdInnerLayout);
        nativeAdView.addView(nativeAdBadgeView);
        nativeAdView.setMediaView(nativeAdMediaView);
        nativeAdView.setIconView(nativeAdIconView);
        nativeAdView.setHeadlineView(nativeAdHeadlineView);
        nativeAdView.setAdvertiserView(nativeAdAdvertiserView);
        nativeAdView.setBodyView(nativeAdBodyView);
        nativeAdView.setCallToActionView(nativeAdCtaView);

        nativeAdOverlayWrapper.addView(nativeAdView);
        applyNativeAdOverlayTheme(isDarkTheme);
    }

    private void applyNativeAdOverlayTheme(boolean isDarkTheme) {
        if (nativeAdView == null) return;
        boundOverlayDarkTheme = isDarkTheme;
        int[] bgGrad = isDarkTheme
            ? new int[] { Color.parseColor("#3E352E"), Color.parseColor("#2E2722") }
            : new int[] { Color.parseColor("#F5EFE4"), Color.parseColor("#EAE0D0") };
        int cardBorder = isDarkTheme ? Color.parseColor("#6B5D4F") : Color.parseColor("#C8B9A6");
        int primaryText = isDarkTheme ? Color.parseColor("#FAF6F0") : Color.parseColor("#1E1A16");
        int mutedText = isDarkTheme ? Color.parseColor("#D4C3AE") : Color.parseColor("#6E5F50");
        int bodyText = isDarkTheme ? Color.parseColor("#EAE2D6") : Color.parseColor("#332C26");
        int ctaBg = isDarkTheme ? Color.parseColor("#F2E8D9") : Color.parseColor("#26211C");
        int ctaText = isDarkTheme ? Color.parseColor("#231E19") : Color.parseColor("#FAF6F0");
        int badgeFill = isDarkTheme ? Color.parseColor("#29231E") : Color.parseColor("#E3D8C6");
        int badgeStroke = isDarkTheme ? Color.parseColor("#6B5D4F") : Color.parseColor("#C2B29D");
        int badgeText = isDarkTheme ? Color.parseColor("#D4C3AE") : Color.parseColor("#5C4F42");

        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, bgGrad);
        cardBg.setCornerRadius(dp(16));
        cardBg.setStroke(dp(1), cardBorder);
        nativeAdView.setBackground(cardBg);

        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setColor(Color.TRANSPARENT);
        iconBg.setCornerRadius(dp(10));
        nativeAdIconView.setBackground(iconBg);

        GradientDrawable ctaDrawable = new GradientDrawable();
        ctaDrawable.setColor(ctaBg);
        ctaDrawable.setCornerRadius(dp(24));
        nativeAdCtaView.setBackground(ctaDrawable);
        nativeAdCtaView.setTextColor(ctaText);

        nativeAdHeadlineView.setTextColor(primaryText);
        nativeAdAdvertiserView.setTextColor(mutedText);
        nativeAdBodyView.setTextColor(bodyText);

        if (nativeAdBadgeView != null) {
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(badgeFill);
            badgeBg.setCornerRadius(dp(6));
            badgeBg.setStroke(dp(1), badgeStroke);
            nativeAdBadgeView.setBackground(badgeBg);
            nativeAdBadgeView.setTextColor(badgeText);
        }
    }

    private void forceMeasureAndLayoutOverlay(int leftPx, int topPx, int widthPx, int heightPx) {
        if (nativeAdOverlayWrapper == null || widthPx <= 0 || heightPx <= 0) return;
        int wSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY);
        int hSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY);
        nativeAdOverlayWrapper.measure(wSpec, hSpec);
        nativeAdOverlayWrapper.layout(leftPx, topPx, leftPx + widthPx, topPx + heightPx);
        nativeAdOverlayWrapper.invalidate();
    }

    private void bindNativeAdToVisibleOverlay(NativeAd ad, boolean isDarkTheme) {
        if (ad == null) return;
        buildFreshNativeAdView(isDarkTheme);
        boundNativeAd = ad;

        Drawable firstImgDrawable = (ad.getImages() != null && !ad.getImages().isEmpty() && ad.getImages().get(0) != null)
            ? ad.getImages().get(0).getDrawable()
            : null;
        boolean hasMedia = ad.getMediaContent() != null && (
            ad.getMediaContent().hasVideoContent()
            || ad.getMediaContent().getMainImage() != null
            || firstImgDrawable != null
        );
        if (hasMedia && nativeAdMediaView != null) {
            if (!ad.getMediaContent().hasVideoContent() && ad.getMediaContent().getMainImage() == null && firstImgDrawable != null) {
                try { ad.getMediaContent().setMainImage(firstImgDrawable); } catch (Exception ignored) {}
            }
            nativeAdMediaView.setImageScaleType(ImageView.ScaleType.CENTER_CROP);
            nativeAdMediaView.setMediaContent(ad.getMediaContent());
            nativeAdMediaView.setVisibility(View.VISIBLE);
            nativeAdBodyView.setMaxLines(2);
        } else if (nativeAdMediaView != null) {
            nativeAdMediaView.setVisibility(View.GONE);
            nativeAdBodyView.setMaxLines(4);
        }

        boolean hasIcon = ad.getIcon() != null && ad.getIcon().getDrawable() != null;
        if (hasIcon) {
            Drawable drawable = ad.getIcon().getDrawable();
            nativeAdIconView.setImageDrawable(drawable);
            nativeAdIconView.setVisibility(View.VISIBLE);
            nativeAdHeadlineView.setGravity(Gravity.START);
            nativeAdAdvertiserView.setGravity(Gravity.START);
        } else {
            nativeAdIconView.setVisibility(View.GONE);
            nativeAdHeadlineView.setGravity(Gravity.CENTER);
            nativeAdAdvertiserView.setGravity(Gravity.CENTER);
        }

        nativeAdHeadlineView.setText(ad.getHeadline() != null ? ad.getHeadline() : "");

        String adv = ad.getAdvertiser();
        if (adv != null && !adv.trim().isEmpty()) {
            nativeAdAdvertiserView.setText("by " + adv.trim());
            nativeAdAdvertiserView.setVisibility(View.VISIBLE);
        } else if (ad.getStarRating() != null) {
            nativeAdAdvertiserView.setText(String.format("★ %.1f", ad.getStarRating()));
            nativeAdAdvertiserView.setVisibility(View.VISIBLE);
        } else {
            nativeAdAdvertiserView.setVisibility(View.GONE);
        }

        String body = ad.getBody();
        if (body != null && !body.trim().isEmpty()) {
            nativeAdBodyView.setText(body.trim());
            nativeAdBodyView.setVisibility(View.VISIBLE);
        } else {
            nativeAdBodyView.setVisibility(View.GONE);
        }

        String cta = ad.getCallToAction();
        nativeAdCtaView.setText((cta != null && !cta.trim().isEmpty()) ? cta.trim() : "Learn More");

        nativeAdView.setNativeAd(ad);
    }

    private void hideNativeAdOverlayInternal() {
        isOverlayAnimatingOut = false;
        isOverlayAnimatingIn = false;
        if (nativeAdOverlayWrapper != null) {
            nativeAdOverlayWrapper.animate().cancel();
            nativeAdOverlayWrapper.setTranslationX(0f);
            nativeAdOverlayWrapper.setVisibility(View.GONE);
        }
    }

    private void pruneExpiredStandbyAdsLocked(List<NativeAd> toDestroyOut) {
        long nowElapsed = SystemClock.elapsedRealtime();
        Iterator<StandbyAdEntry> it = standbyAdQueue.iterator();
        while (it.hasNext()) {
            StandbyAdEntry entry = it.next();
            if (entry == null || entry.ad == null || (nowElapsed - entry.loadedAtMs) >= AD_EXPIRY_MS) {
                it.remove();
                if (entry != null && entry.ad != null) {
                    toDestroyOut.add(entry.ad);
                }
            }
        }
    }

    private void destroyNativeAdsSafely(List<NativeAd> ads) {
        if (ads == null || ads.isEmpty()) return;
        Runnable task = () -> {
            for (NativeAd ad : ads) {
                if (ad != null) {
                    try { ad.destroy(); } catch (Exception ignored) {}
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            mainHandler.post(task);
        }
    }

    private void logSimpleEvent(String eventName, String format) {
        try {
            if (firebaseAnalytics == null) return;
            Bundle b = new Bundle();
            b.putString("ad_format", format);
            b.putString("ad_unit_id", NATIVE_AD_LIVE_UNIT_ID);
            firebaseAnalytics.logEvent(eventName, b);
        } catch (Exception ignored) {}
    }

    private static String sanitizeAnalyticsKey(String raw, int maxLen) {
        if (raw == null) return "";
        String cleaned = raw.trim().replaceAll("[^a-zA-Z0-9_]", "_");
        if (cleaned.isEmpty()) return "";
        if (!Character.isLetter(cleaned.charAt(0))) {
            cleaned = "e_" + cleaned;
        }
        return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
    }

    private class AnalyticsWebInterface {
        @JavascriptInterface
        public void logEvent(String name, String paramsJson) {
            try {
                if (firebaseAnalytics == null) return;
                String cleanName = sanitizeAnalyticsKey(name, 40);
                if (cleanName.isEmpty()) return;

                Bundle bundle = new Bundle();
                if (paramsJson != null && !paramsJson.trim().isEmpty()) {
                    JSONObject json = new JSONObject(paramsJson);
                    Iterator<String> keys = json.keys();
                    int paramCount = 0;
                    while (keys.hasNext() && paramCount < 25) {
                        String rawKey = keys.next();
                        String key = sanitizeAnalyticsKey(rawKey, 40);
                        if (key.isEmpty() || json.isNull(rawKey)) continue;
                        Object val = json.get(rawKey);
                        if (val instanceof Boolean) {
                            bundle.putLong(key, ((Boolean) val) ? 1L : 0L);
                        } else if (val instanceof Integer) {
                            bundle.putLong(key, ((Integer) val).longValue());
                        } else if (val instanceof Long) {
                            bundle.putLong(key, (Long) val);
                        } else if (val instanceof Number) {
                            double d = ((Number) val).doubleValue();
                            if (!Double.isNaN(d) && !Double.isInfinite(d)) {
                                bundle.putDouble(key, d);
                            }
                        } else {
                            String s = String.valueOf(val);
                            if (s.length() > 100) s = s.substring(0, 100);
                            bundle.putString(key, s);
                        }
                        paramCount++;
                    }
                }
                firebaseAnalytics.logEvent(cleanName, bundle);
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void setUserProperty(String name, String value) {
            try {
                if (firebaseAnalytics == null) return;
                String cleanName = sanitizeAnalyticsKey(name, 24);
                if (cleanName.isEmpty()) return;
                String cleanVal = value;
                if (cleanVal != null && cleanVal.length() > 36) {
                    cleanVal = cleanVal.substring(0, 36);
                }
                firebaseAnalytics.setUserProperty(cleanName, cleanVal);
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void setUserId(String userId) {
            try {
                if (firebaseAnalytics == null) return;
                firebaseAnalytics.setUserId(userId != null && !userId.trim().isEmpty() ? userId.trim() : null);
            } catch (Exception ignored) {}
        }
    }

    private void initUmpConsentAndAds() {
        if (isPremiumNativeUser) return;
        try {
            if (consentInformation == null) {
                consentInformation = UserMessagingPlatform.getConsentInformation(this);
            }
            if (consentInformation.canRequestAds()) {
                umpCanRequestAds = true;
                ensureMobileAdsInitialized();
                notifyWebViewAdConsentReady();
            }
            if (umpInitStarted) {
                notifyWebViewAdPrivacy();
                return;
            }
            umpInitStarted = true;

            ConsentRequestParameters params = new ConsentRequestParameters.Builder()
                .setTagForUnderAgeOfConsent(false)
                .build();

            consentInformation.requestConsentInfoUpdate(
                this,
                params,
                () -> {
                    notifyWebViewAdPrivacy();
                    if (isPremiumNativeUser) return;
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(this, formError -> {
                        notifyWebViewAdPrivacy();
                        if (!isPremiumNativeUser && consentInformation.canRequestAds()) {
                            umpCanRequestAds = true;
                            ensureMobileAdsInitialized();
                            notifyWebViewAdConsentReady();
                        }
                    });
                    if (!isPremiumNativeUser && consentInformation.canRequestAds()) {
                        umpCanRequestAds = true;
                        ensureMobileAdsInitialized();
                        notifyWebViewAdConsentReady();
                    }
                },
                formError -> {
                    notifyWebViewAdPrivacy();
                    if (!isPremiumNativeUser && consentInformation != null && consentInformation.canRequestAds()) {
                        umpCanRequestAds = true;
                        ensureMobileAdsInitialized();
                        notifyWebViewAdConsentReady();
                    }
                }
            );
        } catch (Exception e) {
            if (!isPremiumNativeUser) {
                umpCanRequestAds = true;
                ensureMobileAdsInitialized();
                notifyWebViewAdConsentReady();
            }
        }
    }

    private void ensureMobileAdsInitialized() {
        if (isPremiumNativeUser || isMobileAdsInitialized || isMobileAdsInitializing) return;
        isMobileAdsInitializing = true;
        try {
            MobileAds.initialize(this, initializationStatus -> {
                isMobileAdsInitialized = true;
                isMobileAdsInitializing = false;
                if (!isPremiumNativeUser) {
                    pendingPreloadRequest = false;
                    preloadNextNativeAd();
                }
            });
        } catch (Exception e) {
            isMobileAdsInitializing = false;
        }
    }

    private void notifyWebViewAdConsentReady() {
        try {
            if (bridge != null && bridge.getWebView() != null) {
                bridge.getWebView().evaluateJavascript(
                    "if(typeof window.onAdConsentReadyCallback==='function'){window.onAdConsentReadyCallback();}",
                    null
                );
            }
        } catch (Exception ignored) {}
    }

    private void notifyWebViewAdPrivacy() {
        try {
            if (bridge != null && bridge.getWebView() != null) {
                bridge.getWebView().evaluateJavascript(
                    "if(typeof window.syncAdPrivacyLinkVisibility==='function'){window.syncAdPrivacyLinkVisibility();}",
                    null
                );
            }
        } catch (Exception ignored) {}
    }

    private void preloadNextNativeAd() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(this::preloadNextNativeAd);
            return;
        }
        List<NativeAd> expiredToDestroy = new ArrayList<>();
        synchronized (MainActivity.this) {
            pruneExpiredStandbyAdsLocked(expiredToDestroy);
            if (isPremiumNativeUser || isAdLoading || !isMobileAdsInitialized || !isActivityResumed) {
                destroyNativeAdsSafely(expiredToDestroy);
                return;
            }
            int targetCap = userHasScrolledFeed ? MAX_STANDBY_ADS : 1;
            if (standbyAdQueue.size() >= targetCap) {
                destroyNativeAdsSafely(expiredToDestroy);
                return;
            }
            long nowElapsed = SystemClock.elapsedRealtime();
            long pacingFloor = (lastAdLoadCompletedElapsedMs > 0L && !standbyAdQueue.isEmpty())
                ? (lastAdLoadCompletedElapsedMs + LIVE_AD_PACING_MS)
                : 0L;
            long earliestAllowed = Math.max(nextAllowedAdLoadElapsedMs, pacingFloor);
            if (nowElapsed < earliestAllowed) {
                long delay = Math.max(150L, earliestAllowed - nowElapsed);
                mainHandler.removeCallbacks(adRetryRunnable);
                mainHandler.postDelayed(adRetryRunnable, delay);
                destroyNativeAdsSafely(expiredToDestroy);
                return;
            }
            isAdLoading = true;
            mainHandler.removeCallbacks(adRetryRunnable);
        }
        destroyNativeAdsSafely(expiredToDestroy);

        final String activeUnitId = getActiveNativeAdUnitId();
        AdLoader.Builder builder = new AdLoader.Builder(this, activeUnitId);
        builder.forNativeAd(nativeAd -> {
            if (isPremiumNativeUser) {
                try { nativeAd.destroy(); } catch (Exception ignored) {}
                isAdLoading = false;
                return;
            }
            // Track AdMob Native impression-level revenue under custom event 'native_ad_paid'
            // so it never double-counts Firebase's automatic AdMob 'ad_impression'
            nativeAd.setOnPaidEventListener((AdValue adValue) -> {
                try {
                    if (firebaseAnalytics == null || adValue == null) return;
                    double revenue = adValue.getValueMicros() / 1_000_000.0;
                    Bundle b = new Bundle();
                    b.putDouble(FirebaseAnalytics.Param.VALUE, revenue);
                    b.putString(FirebaseAnalytics.Param.CURRENCY, adValue.getCurrencyCode() != null ? adValue.getCurrencyCode() : "USD");
                    b.putString("ad_platform", "AdMob");
                    b.putString("ad_format", "native");
                    b.putString("ad_unit_id", NATIVE_AD_LIVE_UNIT_ID);
                    b.putInt("precision_type", adValue.getPrecisionType());
                    firebaseAnalytics.logEvent("native_ad_paid", b);
                } catch (Exception ignored) {}
            });
            NativeAd overflowToDestroy = null;
            boolean shouldTopUp = false;
            synchronized (MainActivity.this) {
                consecutiveAdLoadFailures = 0;
                nextAllowedAdLoadElapsedMs = 0L;
                nativeAdsLoadedCount++;
                lastAdLoadCompletedElapsedMs = SystemClock.elapsedRealtime();
                isAdLoading = false;
                if (isPremiumNativeUser) {
                    overflowToDestroy = nativeAd;
                } else {
                    standbyAdQueue.addLast(new StandbyAdEntry(nativeAd, SystemClock.elapsedRealtime()));
                    if (standbyAdQueue.size() > MAX_STANDBY_ADS) {
                        StandbyAdEntry evicted = standbyAdQueue.pollFirst();
                        overflowToDestroy = evicted != null ? evicted.ad : null;
                    }
                    int targetCap = userHasScrolledFeed ? MAX_STANDBY_ADS : 1;
                    shouldTopUp = isActivityResumed && standbyAdQueue.size() < targetCap;
                }
            }
            if (overflowToDestroy != null) {
                try { overflowToDestroy.destroy(); } catch (Exception ignored) {}
            }
            if (isPremiumNativeUser) return;
            try {
                if (bridge != null && bridge.getWebView() != null) {
                    bridge.getWebView().evaluateJavascript(
                        "if(typeof window.onNativeAdLoadedCallback==='function'){window.onNativeAdLoadedCallback();}",
                        null
                    );
                }
            } catch (Exception ignored) {}
            if (shouldTopUp) {
                mainHandler.removeCallbacks(adRetryRunnable);
                mainHandler.postDelayed(adRetryRunnable, LIVE_AD_PACING_MS);
            }
        });

        builder.withAdListener(new AdListener() {
            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                long backoffMs;
                int errCode = loadAdError != null ? loadAdError.getCode() : -1;
                String errMsg = (loadAdError != null && loadAdError.getMessage() != null)
                    ? loadAdError.getMessage()
                    : "unknown";
                synchronized (MainActivity.this) {
                    isAdLoading = false;
                    nativeAdsFailedCount++;
                    lastAdErrorCode = errCode;
                    lastAdErrorMessage = errMsg.length() > 60 ? errMsg.substring(0, 60) : errMsg;
                    consecutiveAdLoadFailures++;
                    backoffMs = consecutiveAdLoadFailures <= 1 ? 2500L
                        : (consecutiveAdLoadFailures == 2 ? 5000L : 10000L);
                    nextAllowedAdLoadElapsedMs = SystemClock.elapsedRealtime() + backoffMs;
                }
                try {
                    if (firebaseAnalytics != null) {
                        Bundle b = new Bundle();
                        b.putInt("error_code", errCode);
                        b.putString("error_message", errMsg.length() > 80 ? errMsg.substring(0, 80) : errMsg);
                        b.putString("ad_format", "native");
                        firebaseAnalytics.logEvent("native_ad_failed", b);
                    }
                } catch (Exception ignored) {}
                if (!isPremiumNativeUser && isActivityResumed) {
                    mainHandler.removeCallbacks(adRetryRunnable);
                    mainHandler.postDelayed(adRetryRunnable, backoffMs);
                }
            }

            @Override
            public void onAdClicked() {
                logSimpleEvent("native_ad_clicked", "native");
            }
        });

        builder.withNativeAdOptions(new NativeAdOptions.Builder()
            .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
            .build());
        AdLoader adLoader = builder.build();
        adLoader.loadAd(new AdRequest.Builder().build());
    }

    @Override
    public void onPause() {
        isActivityResumed = false;
        mainHandler.removeCallbacks(adRetryRunnable);
        super.onPause();
    }

    @Override
    public void onResume() {
        super.onResume();
        isActivityResumed = true;
        if (bridge != null && bridge.getWebView() != null) {
            WebSettings settings = bridge.getWebView().getSettings();
            settings.setTextZoom(100);
            try {
                bridge.getWebView().evaluateJavascript(
                    "if(typeof window.onAppResumeSyncNotifications==='function'){window.onAppResumeSyncNotifications();}",
                    null
                );
            } catch (Exception ignored) {}
        }
        if (!isPremiumNativeUser && isMobileAdsInitialized) {
            preloadNextNativeAd();
        }
    }

    @Override
    public void onDestroy() {
        isActivityResumed = false;
        mainHandler.removeCallbacks(adRetryRunnable);
        mainHandler.removeCallbacks(umpFallbackRunnable);
        hideNativeAdOverlayInternal();
        if (nativeAdOverlayWrapper != null) {
            nativeAdOverlayWrapper.removeAllViews();
        }
        nativeAdView = null;
        boundNativeAd = null;
        List<NativeAd> adsToDestroy = new ArrayList<>();
        synchronized (MainActivity.this) {
            currentNativeAdSlotId = null;
            if (currentNativeAd != null) {
                adsToDestroy.add(currentNativeAd);
                currentNativeAd = null;
            }
            while (!standbyAdQueue.isEmpty()) {
                StandbyAdEntry entry = standbyAdQueue.pollFirst();
                if (entry != null && entry.ad != null) {
                    adsToDestroy.add(entry.ad);
                }
            }
        }
        for (NativeAd ad : adsToDestroy) {
            try { ad.destroy(); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private void disableLegacyFileUrlAccess(WebSettings settings) {
        try {
            settings.setAllowFileAccessFromFileURLs(false);
            settings.setAllowUniversalAccessFromFileURLs(false);
        } catch (Exception ignored) {}
    }
}

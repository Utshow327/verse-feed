package com.verse.feed;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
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
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;
import com.google.firebase.analytics.FirebaseAnalytics;
import org.json.JSONObject;
import java.security.MessageDigest;
import java.util.Iterator;

public class MainActivity extends BridgeActivity {
    private Boolean currentAppearanceLight = null;
    private volatile NativeAd currentNativeAd = null;
    private volatile NativeAd standbyNativeAd = null;
    private volatile String currentNativeAdSlotId = null;
    private NativeAd boundNativeAd = null;
    private Boolean boundOverlayDarkTheme = null;
    private int lastOverlayLeftPx = -1;
    private int lastOverlayTopPx = -1;
    private int lastOverlayWidthPx = -1;
    private int lastOverlayHeightPx = -1;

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
    private volatile boolean isMobileAdsInitialized = false;
    private volatile boolean isMobileAdsInitializing = false;
    private volatile boolean isAdLoading = false;
    private volatile boolean pendingPreloadRequest = false;
    private volatile boolean isPremiumNativeUser = false;
    private volatile boolean umpInitStarted = false;
    private volatile boolean umpCanRequestAds = false;
    private ConsentInformation consentInformation = null;
    private FirebaseAnalytics firebaseAnalytics;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            firebaseAnalytics = FirebaseAnalytics.getInstance(this);
        } catch (Exception e) {
            e.printStackTrace();
        }

        EdgeToEdge.enable(
            this,
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT)
        );

        // Safety fallback: JS normally calls AppSigner.initAdsWithConsent(isPremium) right after RevenueCat resolves.
        // Only run UMP automatically if JS hasn't called it within 4.5s and user is not Premium.
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (!umpInitStarted && !isPremiumNativeUser) {
                initUmpConsentAndAds();
            }
        }, 4500);

        Window window = getWindow();
        window.getDecorView().setBackgroundColor(Color.parseColor("#1F1D1B"));
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.parseColor("#1F1D1B")));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }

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
                    synchronized (MainActivity.this) {
                        if (slotId != null && !slotId.isEmpty() && slotId.equals(currentNativeAdSlotId) && currentNativeAd != null) {
                            return true;
                        }
                        return standbyNativeAd != null;
                    }
                }

                @JavascriptInterface
                public void preloadNativeAd() {
                    if (isPremiumNativeUser) return;
                    MainActivity.this.runOnUiThread(() -> {
                        if (isPremiumNativeUser) return;
                        synchronized (MainActivity.this) {
                            if (standbyNativeAd != null || isAdLoading) return;
                        }
                        if (!isMobileAdsInitialized) {
                            pendingPreloadRequest = true;
                            return;
                        }
                        preloadNextNativeAd();
                    });
                }

                @JavascriptInterface
                public boolean activateNativeAdForSlot(String slotId) {
                    if (isPremiumNativeUser) return false;
                    synchronized (MainActivity.this) {
                        if (slotId != null && !slotId.isEmpty() && slotId.equals(currentNativeAdSlotId) && currentNativeAd != null) {
                            final NativeAd sameSlotAd = currentNativeAd;
                            MainActivity.this.runOnUiThread(() -> {
                                if (isPremiumNativeUser) {
                                    hideNativeAdOverlayInternal();
                                    return;
                                }
                                if (boundNativeAd != sameSlotAd) {
                                    bindNativeAdToVisibleOverlay(sameSlotAd);
                                }
                            });
                            return true;
                        }
                        if (standbyNativeAd != null) {
                            final NativeAd adToDisplay = standbyNativeAd;
                            final NativeAd oldAd = currentNativeAd;
                            standbyNativeAd = null;
                            currentNativeAd = adToDisplay;
                            currentNativeAdSlotId = (slotId != null && !slotId.isEmpty()) ? slotId : ("slot_" + System.currentTimeMillis());
                            MainActivity.this.runOnUiThread(() -> {
                                if (isPremiumNativeUser) {
                                    hideNativeAdOverlayInternal();
                                    return;
                                }
                                bindNativeAdToVisibleOverlay(adToDisplay);
                                if (oldAd != null && oldAd != adToDisplay) {
                                    try { oldAd.destroy(); } catch (Exception ignored) {}
                                }
                                logSimpleEvent("native_ad_shown", "native");
                            });
                            return true;
                        }
                    }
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
                            final NativeAd ad;
                            synchronized (MainActivity.this) {
                                ad = currentNativeAd;
                            }
                            if (ad == null || bridge == null || bridge.getWebView() == null) {
                                hideNativeAdOverlayInternal();
                                return;
                            }
                            ensureNativeAdOverlayCreated();
                            if (boundOverlayDarkTheme == null || boundOverlayDarkTheme.booleanValue() != isDarkTheme) {
                                applyNativeAdOverlayTheme(isDarkTheme);
                            }
                            if (boundNativeAd != ad) {
                                bindNativeAdToVisibleOverlay(ad);
                            }

                            WebView wv = bridge.getWebView();
                            float density = getResources().getDisplayMetrics().density;
                            int[] wvLoc = new int[2];
                            wv.getLocationInWindow(wvLoc);

                            ViewGroup contentRoot = findViewById(android.R.id.content);
                            int[] rootLoc = new int[2];
                            contentRoot.getLocationInWindow(rootLoc);

                            int leftPx = Math.max(0, Math.round((wvLoc[0] - rootLoc[0]) + (cssLeft * density)));
                            int topPx = Math.max(0, Math.round((wvLoc[1] - rootLoc[1]) + (cssTop * density)));
                            int widthPx = Math.max(dp(200), Math.round(cssWidth * density));
                            int heightPx = Math.max(dp(180), Math.round(cssHeight * density));

                            boolean geomChanged = Math.abs(leftPx - lastOverlayLeftPx) > 1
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

                            if (nativeAdOverlayWrapper.getVisibility() != View.VISIBLE) {
                                nativeAdOverlayWrapper.setAlpha(1.0f);
                                nativeAdOverlayWrapper.setVisibility(View.VISIBLE);
                                nativeAdOverlayWrapper.bringToFront();
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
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
                            hideNativeAdOverlayInternal();
                            boundNativeAd = null;
                            NativeAd curToDestroy;
                            NativeAd standbyToDestroy;
                            synchronized (MainActivity.this) {
                                currentNativeAdSlotId = null;
                                curToDestroy = currentNativeAd;
                                standbyToDestroy = standbyNativeAd;
                                currentNativeAd = null;
                                standbyNativeAd = null;
                            }
                            if (curToDestroy != null) {
                                try { curToDestroy.destroy(); } catch (Exception ignored) {}
                            }
                            if (standbyToDestroy != null) {
                                try { standbyToDestroy.destroy(); } catch (Exception ignored) {}
                            }
                        });
                    }
                }

                @JavascriptInterface
                public boolean openExternalUrl(String url) {
                    if (url == null) return false;
                    final String trimmed = url.trim();
                    if (!trimmed.startsWith("https://") && !trimmed.startsWith("mailto:")) {
                        return false;
                    }
                    MainActivity.this.runOnUiThread(() -> {
                        try {
                            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(trimmed));
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(intent);
                        } catch (Exception e) {
                            e.printStackTrace();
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
     * (zero synthetic clicks), and only intercepts clear horizontal drags so the user can swipe to the next verse card.
     */
    private class SwipeableNativeAdFrame extends FrameLayout {
        private final float swipeSlopPx;
        private float downX = 0f;
        private float downY = 0f;
        private boolean isHorizontalSwipe = false;

        SwipeableNativeAdFrame(Context ctx) {
            super(ctx);
            int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            swipeSlopPx = Math.max(dp(22), slop * 1.5f);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    isHorizontalSwipe = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float dx = Math.abs(ev.getRawX() - downX);
                    float dy = Math.abs(ev.getRawY() - downY);
                    if (dx > swipeSlopPx && dx > dy * 1.35f) {
                        isHorizontalSwipe = true;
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
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    isHorizontalSwipe = false;
                    // Consume touch on empty non-clickable card padding without triggering accidental ad clicks,
                    // while keeping SwipeableNativeAdFrame in the gesture stream so horizontal swipes work anywhere.
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!isHorizontalSwipe) {
                        float dx = Math.abs(ev.getRawX() - downX);
                        float dy = Math.abs(ev.getRawY() - downY);
                        if (dx > swipeSlopPx && dx > dy * 1.35f) {
                            isHorizontalSwipe = true;
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (isHorizontalSwipe) {
                        float deltaX = ev.getRawX() - downX;
                        isHorizontalSwipe = false;
                        if (Math.abs(deltaX) > swipeSlopPx) {
                            hideNativeAdOverlayInternal();
                            final int step = deltaX < 0 ? 1 : -1;
                            if (bridge != null && bridge.getWebView() != null) {
                                bridge.getWebView().evaluateJavascript(
                                    "if(typeof window.advanceFeedFromNative==='function'){window.advanceFeedFromNative(" + step + ");}",
                                    null
                                );
                            }
                        }
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    isHorizontalSwipe = false;
                    return true;
                default:
                    return super.onTouchEvent(ev);
            }
        }
    }

    private void ensureNativeAdOverlayCreated() {
        if (nativeAdOverlayWrapper != null && nativeAdView != null) return;

        nativeAdOverlayWrapper = new SwipeableNativeAdFrame(this);
        nativeAdOverlayWrapper.setVisibility(View.GONE);
        nativeAdOverlayWrapper.setClipChildren(true);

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

        ViewGroup contentRoot = findViewById(android.R.id.content);
        contentRoot.addView(nativeAdOverlayWrapper);
        applyNativeAdOverlayTheme(true);
    }

    private void applyNativeAdOverlayTheme(boolean isDarkTheme) {
        if (nativeAdView == null) return;
        boundOverlayDarkTheme = isDarkTheme;
        int bgColor = isDarkTheme ? Color.parseColor("#1E1D1B") : Color.parseColor("#E6E4DF");
        int primaryText = isDarkTheme ? Color.parseColor("#E6E4DF") : Color.parseColor("#1E1D1B");
        int mutedText = isDarkTheme ? Color.parseColor("#BCAE9E") : Color.parseColor("#665D55");
        int bodyText = isDarkTheme ? Color.parseColor("#D5D0C8") : Color.parseColor("#35302B");
        int ctaBg = isDarkTheme ? Color.parseColor("#2B2825") : Color.parseColor("#D8D3CA");
        int ctaStroke = isDarkTheme ? Color.parseColor("#544C44") : Color.parseColor("#BCAE9E");

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(bgColor);
        cardBg.setCornerRadius(dp(16));
        nativeAdView.setBackground(cardBg);

        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setColor(Color.TRANSPARENT);
        iconBg.setCornerRadius(dp(10));
        nativeAdIconView.setBackground(iconBg);

        GradientDrawable ctaDrawable = new GradientDrawable();
        ctaDrawable.setColor(ctaBg);
        ctaDrawable.setCornerRadius(dp(24));
        ctaDrawable.setStroke(dp(1), ctaStroke);
        nativeAdCtaView.setBackground(ctaDrawable);
        nativeAdCtaView.setTextColor(primaryText);

        nativeAdHeadlineView.setTextColor(primaryText);
        nativeAdAdvertiserView.setTextColor(mutedText);
        nativeAdBodyView.setTextColor(bodyText);

        if (nativeAdBadgeView != null) {
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(ctaBg);
            badgeBg.setCornerRadius(dp(6));
            badgeBg.setStroke(dp(1), ctaStroke);
            nativeAdBadgeView.setBackground(badgeBg);
            nativeAdBadgeView.setTextColor(mutedText);
        }
    }

    private void bindNativeAdToVisibleOverlay(NativeAd ad) {
        if (ad == null) return;
        ensureNativeAdOverlayCreated();
        boundNativeAd = ad;

        boolean hasMedia = ad.getMediaContent() != null &&
            (ad.getMediaContent().hasVideoContent() || (ad.getImages() != null && !ad.getImages().isEmpty()));
        if (hasMedia && nativeAdMediaView != null) {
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
        if (nativeAdOverlayWrapper != null) {
            nativeAdOverlayWrapper.setVisibility(View.GONE);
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
                    if (!isPremiumNativeUser && consentInformation.getConsentStatus() != ConsentInformation.ConsentStatus.REQUIRED) {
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
                if (pendingPreloadRequest && !isPremiumNativeUser) {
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
        synchronized (MainActivity.this) {
            if (isPremiumNativeUser || isAdLoading || standbyNativeAd != null || !isMobileAdsInitialized) return;
            isAdLoading = true;
        }

        AdLoader.Builder builder = new AdLoader.Builder(this, NATIVE_AD_LIVE_UNIT_ID);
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
            NativeAd replacedStandby = null;
            synchronized (MainActivity.this) {
                if (isPremiumNativeUser) {
                    replacedStandby = nativeAd;
                } else {
                    replacedStandby = standbyNativeAd;
                    standbyNativeAd = nativeAd;
                }
                isAdLoading = false;
            }
            if (replacedStandby != null) {
                try { replacedStandby.destroy(); } catch (Exception ignored) {}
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
        });

        builder.withAdListener(new AdListener() {
            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                isAdLoading = false;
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
    public void onResume() {
        super.onResume();
        if (bridge != null && bridge.getWebView() != null) {
            WebSettings settings = bridge.getWebView().getSettings();
            settings.setTextZoom(100);
        }
    }

    @Override
    public void onDestroy() {
        hideNativeAdOverlayInternal();
        boundNativeAd = null;
        NativeAd curToDestroy;
        NativeAd standbyToDestroy;
        synchronized (MainActivity.this) {
            currentNativeAdSlotId = null;
            curToDestroy = currentNativeAd;
            standbyToDestroy = standbyNativeAd;
            currentNativeAd = null;
            standbyNativeAd = null;
        }
        if (curToDestroy != null) {
            try { curToDestroy.destroy(); } catch (Exception ignored) {}
        }
        if (standbyToDestroy != null) {
            try { standbyToDestroy.destroy(); } catch (Exception ignored) {}
        }
        super.onDestroy();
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

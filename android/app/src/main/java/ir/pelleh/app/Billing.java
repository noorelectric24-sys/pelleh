package ir.pelleh.app;

import android.app.Activity;
import android.webkit.WebView;

/**
 * In-app billing hook. In this default build billing is OFF: the app is free and unlimited.
 * To turn on the Cafe Bazaar build (200 free invoices, then monthly / 6-month / yearly subscription)
 * follow BAZAAR-FA.md in the android folder.
 */
final class Billing {
    private Billing() {}

    static boolean enabled() { return false; }

    /** JSON such as {"monthly":"99,000 تومان","semi":"...","yearly":"..."} (shown on the paywall) */
    static String prices() { return "{}"; }

    static void purchase(Activity a, WebView w, String plan) {
        js(w, "window.__billingResult&&window.__billingResult({ok:false,error:'disabled'})");
    }

    static void query(Activity a, WebView w) {
        js(w, "window.__billingState&&window.__billingState([])");
    }

    static void js(final WebView w, final String code) {
        w.post(() -> w.evaluateJavascript(code, null));
    }
}

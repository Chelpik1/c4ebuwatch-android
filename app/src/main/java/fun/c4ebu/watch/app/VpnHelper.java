package fun.c4ebu.watch.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

/**
 * Fast IP-based geolocation check (RU vs Foreign IP) + pre-playback P2P dialog.
 * - RU IP -> JacRed fallback immediately.
 * - Foreign IP -> Direct tracker parsing (15s timeout), then JacRed fallback.
 */
public final class VpnHelper {

    public interface OnProceedListener {
        void onProceed();
    }

    public static class IpRegion {
        public String countryCode = "";
        public String ip = "";
        public boolean isRussian = true;
        public boolean resolved = false;
    }

    private static volatile IpRegion cachedRegion = null;
    private static volatile long cachedAt = 0L;
    private static final long CACHE_TTL_MS = 2L * 60L * 1000L;

    public static void invalidateCache() {
        cachedRegion = null;
        cachedAt = 0L;
    }

    /** Fast IP region check (must be called on a background thread). Cached for 2 minutes. */
    public static IpRegion checkIpRegion(Context ctx, boolean forceRefresh) {
        if (!forceRefresh && cachedRegion != null && (System.currentTimeMillis() - cachedAt) < CACHE_TTL_MS) {
            return cachedRegion;
        }
        IpRegion res = new IpRegion();
        Map<String, String> h = new HashMap<String, String>();
        h.put("Accept", "application/json");

        // 1. api.country.is (very fast, lightweight JSON: {"country":"DE","ip":"..."})
        try {
            HttpUtil.Response r = HttpUtil.get("https://api.country.is/", h, 2800);
            if (r.code >= 200 && r.code < 300 && r.body != null && r.body.trim().startsWith("{")) {
                JSONObject o = new JSONObject(r.body);
                String cc = o.optString("country", "").trim().toUpperCase(Locale.US);
                if (cc.length() == 2) {
                    res.countryCode = cc;
                    res.ip = o.optString("ip", "");
                    res.isRussian = "RU".equals(cc);
                    res.resolved = true;
                }
            }
        } catch (Throwable ignored) {}

        // 2. Fallback: ipwho.is
        if (!res.resolved) {
            try {
                HttpUtil.Response r = HttpUtil.get("https://ipwho.is/?fields=country_code,ip", h, 3000);
                if (r.code >= 200 && r.code < 300 && r.body != null && r.body.trim().startsWith("{")) {
                    JSONObject o = new JSONObject(r.body);
                    String cc = o.optString("country_code", "").trim().toUpperCase(Locale.US);
                    if (cc.length() == 2) {
                        res.countryCode = cc;
                        res.ip = o.optString("ip", "");
                        res.isRussian = "RU".equals(cc);
                        res.resolved = true;
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 3. Fallback: ip-api.com
        if (!res.resolved) {
            try {
                HttpUtil.Response r = HttpUtil.get("http://ip-api.com/json/?fields=countryCode,query", h, 2800);
                if (r.code >= 200 && r.code < 300 && r.body != null && r.body.trim().startsWith("{")) {
                    JSONObject o = new JSONObject(r.body);
                    String cc = o.optString("countryCode", "").trim().toUpperCase(Locale.US);
                    if (cc.length() == 2) {
                        res.countryCode = cc;
                        res.ip = o.optString("query", "");
                        res.isRussian = "RU".equals(cc);
                        res.resolved = true;
                    }
                }
            } catch (Throwable ignored) {}
        }

        // Final fallback to system VPN interface only if all IP services failed
        if (!res.resolved) {
            boolean vpnTransport = isSystemVpnTransportActive(ctx);
            res.isRussian = !vpnTransport;
            res.countryCode = vpnTransport ? "VPN" : "RU";
        }

        cachedRegion = res;
        cachedAt = System.currentTimeMillis();
        return res;
    }

    public static IpRegion getCachedRegion() {
        return cachedRegion;
    }

    public static boolean isSystemVpnTransportActive(Context context) {
        if (context == null) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network[] networks = cm.getAllNetworks();
                if (networks != null) {
                    for (Network net : networks) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                            return true;
                        }
                    }
                }
            } else {
                NetworkInfo ni = cm.getNetworkInfo(ConnectivityManager.TYPE_VPN);
                return ni != null && ni.isConnectedOrConnecting();
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean shouldWarnDisableVpnForP2P(Context ctx) {
        if (isSystemVpnTransportActive(ctx)) return true;
        IpRegion r = cachedRegion;
        return r != null && r.resolved && !r.isRussian;
    }

    /** Shows clean warning after .torrent metadata is fetched and before starting P2P playback. */
    public static void showDisableVpnForPlaybackDialog(final Activity act, final OnProceedListener onProceed) {
        if (act == null || act.isFinishing()) {
            if (onProceed != null) onProceed.onProceed();
            return;
        }
        final Dialog dlg = StyledModal.createBase(act);
        ThemeManager.Palette p = ThemeManager.current(act);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) ThemeManager.dp(act, 20);
        root.setPadding(pad, pad, pad, pad);
        root.setBackground(ThemeManager.makeModalBg(act));

        TextView tvTitle = new TextView(act);
        tvTitle.setText("Рекомендуем отключить VPN");
        tvTitle.setTextSize(17);
        tvTitle.setTextColor(p.text);
        tvTitle.setGravity(Gravity.CENTER_VERTICAL);
        FontHelper.display(tvTitle);
        UiAnim.setLeftIcon(tvTitle, R.drawable.ic_warning, 0xFFF59E0B, 20, 8);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = (int) ThemeManager.dp(act, 12);
        tvTitle.setLayoutParams(tlp);
        root.addView(tvTitle);

        TextView tvBody = new TextView(act);
        tvBody.setText("Торрент-файл уже загружен.\n\nМногие VPN-провайдеры ограничивают P2P-трафик и режут скорость. Перед началом просмотра рекомендуется отключить VPN.");
        tvBody.setTextSize(13);
        tvBody.setTextColor(p.textSecondary);
        tvBody.setLineSpacing(ThemeManager.dp(act, 3), 1f);
        FontHelper.body(tvBody);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = (int) ThemeManager.dp(act, 18);
        tvBody.setLayoutParams(blp);
        root.addView(tvBody);

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);

        TextView btnCancel = new TextView(act);
        btnCancel.setText("ОТМЕНА");
        btnCancel.setTextSize(11.5f);
        btnCancel.setGravity(Gravity.CENTER);
        btnCancel.setTextColor(p.text);
        btnCancel.setBackground(ThemeManager.makeButton(act, false));
        int bp = (int) ThemeManager.dp(act, 13);
        btnCancel.setPadding(bp, bp, bp, bp);
        FontHelper.display(btnCancel);
        UiAnim.attachPressScale(btnCancel);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = (int) ThemeManager.dp(act, 10);
        btnCancel.setLayoutParams(clp);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        btns.addView(btnCancel);

        TextView btnGo = new TextView(act);
        btnGo.setText("СМОТРЕТЬ");
        btnGo.setTextSize(11.5f);
        btnGo.setGravity(Gravity.CENTER);
        btnGo.setTextColor(p.primaryBtnText);
        btnGo.setBackground(ThemeManager.makeButton(act, true));
        btnGo.setPadding(bp, bp, bp, bp);
        FontHelper.display(btnGo);
        UiAnim.attachPressScale(btnGo);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
        btnGo.setLayoutParams(glp);
        btnGo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dlg.dismiss();
                if (onProceed != null) onProceed.onProceed();
            }
        });
        btns.addView(btnGo);

        root.addView(btns);
        StyledModal.showCentered(dlg, root, 440);
    }
}

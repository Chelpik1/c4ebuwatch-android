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

public final class VpnHelper {

    public interface OnProceedListener {
        void onProceed();
    }

    /** Returns true if the device currently has an active VPN transport. */
    public static boolean isVpnActive(Context context) {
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

    /** Shows warning after .torrent metadata is fetched and before starting P2P playback. */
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
        FontHelper.display(tvTitle);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = (int) ThemeManager.dp(act, 10);
        tvTitle.setLayoutParams(tlp);
        root.addView(tvTitle);

        TextView tvBody = new TextView(act);
        tvBody.setText("Торрент-файл уже загружен!\n\nМногие VPN-провайдеры ограничивают P2P-трафик или режут скорость. Перед началом просмотра рекомендуется отключить VPN.");
        tvBody.setTextSize(13);
        tvBody.setTextColor(p.textSecondary);
        tvBody.setLineSpacing(ThemeManager.dp(act, 3), 1f);
        FontHelper.body(tvBody);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = (int) ThemeManager.dp(act, 16);
        tvBody.setLayoutParams(blp);
        root.addView(tvBody);

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);

        TextView btnCancel = new TextView(act);
        btnCancel.setText("ОТМЕНА");
        btnCancel.setTextSize(12);
        btnCancel.setGravity(Gravity.CENTER);
        btnCancel.setTextColor(p.text);
        btnCancel.setBackground(ThemeManager.makeButton(act, false));
        int bp = (int) ThemeManager.dp(act, 12);
        btnCancel.setPadding(bp, bp, bp, bp);
        FontHelper.bold(btnCancel);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = (int) ThemeManager.dp(act, 8);
        btnCancel.setLayoutParams(clp);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        btns.addView(btnCancel);

        TextView btnGo = new TextView(act);
        btnGo.setText("СМОТРЕТЬ");
        btnGo.setTextSize(12);
        btnGo.setGravity(Gravity.CENTER);
        btnGo.setTextColor(p.primaryBtnText);
        btnGo.setBackground(ThemeManager.makeButton(act, true));
        btnGo.setPadding(bp, bp, bp, bp);
        FontHelper.bold(btnGo);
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

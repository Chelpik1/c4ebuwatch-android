package fun.c4ebu.watch.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class StyledModal {

    public interface OnPickListener { void onPick(int index); }

    public static Dialog createBase(Activity act) {
        Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return d;
    }

    public static void showCentered(Dialog dlg, View content, int widthDp) {
        dlg.setContentView(content);
        if (dlg.getWindow() != null) {
            int maxW = (int) (dlg.getContext().getResources().getDisplayMetrics().widthPixels * 0.92f);
            int w = Math.min(maxW, (int) ThemeManager.dp(dlg.getContext(), widthDp));
            dlg.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    public static void showChoice(final Activity act, String title, final String[] items, int selectedIdx, int[] swatches, final OnPickListener listener) {
        final Dialog dlg = createBase(act);
        ThemeManager.Palette p = ThemeManager.current(act);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) ThemeManager.dp(act, 18);
        root.setPadding(pad, pad, pad, pad);
        root.setBackground(ThemeManager.makeModalBg(act));

        TextView tvTitle = new TextView(act);
        tvTitle.setText(title);
        tvTitle.setTextSize(17);
        tvTitle.setTextColor(p.text);
        FontHelper.display(tvTitle);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = (int) ThemeManager.dp(act, 12);
        tvTitle.setLayoutParams(tlp);
        root.addView(tvTitle);

        ScrollView sv = new ScrollView(act);
        int maxH = (int) (act.getResources().getDisplayMetrics().heightPixels * 0.58f);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            items.length > 6 ? maxH : ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.addView(sv);

        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean sel = (i == selectedIdx);
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int rp = (int) ThemeManager.dp(act, 12);
            row.setPadding(rp, rp, rp, rp);
            row.setBackground(ThemeManager.makePill(act, sel));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = (int) ThemeManager.dp(act, 7);
            row.setLayoutParams(rlp);

            if (swatches != null && i < swatches.length) {
                View dot = new View(act);
                int sz = (int) ThemeManager.dp(act, 12);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(sz, sz);
                dlp.rightMargin = (int) ThemeManager.dp(act, 10);
                dot.setLayoutParams(dlp);
                GradientDrawable gd = new GradientDrawable();
                gd.setShape(GradientDrawable.OVAL);
                gd.setColor(swatches[i]);
                dot.setBackground(gd);
                row.addView(dot);
            }

            TextView tv = new TextView(act);
            tv.setText(items[i]);
            tv.setTextSize(13);
            tv.setTextColor(sel ? p.accentText : p.text);
            FontHelper.bold(tv);
            row.addView(tv);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dlg.dismiss();
                    if (listener != null) listener.onPick(idx);
                }
            });
            list.addView(row);
        }
        showCentered(dlg, root, 460);
    }
}

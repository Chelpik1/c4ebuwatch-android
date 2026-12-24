package fun.c4ebu.watch.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DetailActivity extends Activity {

    private FrameLayout detailRoot;
    private RoundedFrameLayout detailPosterFrame;
    private ImageView detailBackdrop, ivDetailPoster;
    private View detailScrim;
    private TextView btnBack, tvDetailBrand, tvDetailTitle, tvDetailOrig, tvDetailExtra, tvDetailDesc;
    private LinearLayout metaChipsRow, torrentsContainer, onlineSection, sourcesContainer;
    private TextView btnResume, btnPlay, btnDownload, tvStreamStatus, tabTorrents, tabOnline, btnVoice, btnEpisode;
    private BouncingDotsView detailDots;

    private TitleItem item;
    private WatchHistoryStore.Entry saved;
    private final List<JacRedClient.TorrentItem> torrents = new ArrayList<JacRedClient.TorrentItem>();
    private final List<OnlineFallbackResolver.OnlineSource> onlineSources = new ArrayList<OnlineFallbackResolver.OnlineSource>();
    private boolean showTorrents = true;
    private int selectedEpisode = 1;

    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FontHelper.init(this);
        setContentView(R.layout.activity_detail);
        item = (TitleItem) getIntent().getSerializableExtra("item");
        if (item == null) { finish(); return; }

        detailRoot = (FrameLayout) findViewById(R.id.detailRoot);
        detailPosterFrame = (RoundedFrameLayout) findViewById(R.id.detailPosterFrame);
        detailPosterFrame.setCornerRadiusDp(12f);
        detailBackdrop = (ImageView) findViewById(R.id.detailBackdrop);
        detailScrim = findViewById(R.id.detailScrim);
        ivDetailPoster = (ImageView) findViewById(R.id.ivDetailPoster);
        btnBack = (TextView) findViewById(R.id.btnBack);
        tvDetailBrand = (TextView) findViewById(R.id.tvDetailBrand);
        tvDetailTitle = (TextView) findViewById(R.id.tvDetailTitle);
        tvDetailOrig = (TextView) findViewById(R.id.tvDetailOrig);
        metaChipsRow = (LinearLayout) findViewById(R.id.metaChipsRow);
        tvDetailExtra = (TextView) findViewById(R.id.tvDetailExtra);
        tvDetailDesc = (TextView) findViewById(R.id.tvDetailDesc);
        btnResume = (TextView) findViewById(R.id.btnResume);
        btnPlay = (TextView) findViewById(R.id.btnPlay);
        btnDownload = (TextView) findViewById(R.id.btnDownload);
        detailDots = (BouncingDotsView) findViewById(R.id.detailDots);
        tvStreamStatus = (TextView) findViewById(R.id.tvStreamStatus);
        tabTorrents = (TextView) findViewById(R.id.tabTorrents);
        tabOnline = (TextView) findViewById(R.id.tabOnline);
        torrentsContainer = (LinearLayout) findViewById(R.id.torrentsContainer);
        onlineSection = (LinearLayout) findViewById(R.id.onlineSection);
        sourcesContainer = (LinearLayout) findViewById(R.id.sourcesContainer);
        btnVoice = (TextView) findViewById(R.id.btnVoice);
        btnEpisode = (TextView) findViewById(R.id.btnEpisode);

        FontHelper.bold(btnBack); FontHelper.brand(tvDetailBrand); FontHelper.display(tvDetailTitle);
        FontHelper.body(tvDetailOrig); FontHelper.mono(tvDetailExtra); FontHelper.body(tvDetailDesc);
        FontHelper.bold(btnResume); FontHelper.bold(btnPlay); FontHelper.bold(btnDownload);
        FontHelper.mono(tvStreamStatus); FontHelper.bold(tabTorrents); FontHelper.bold(tabOnline);
        FontHelper.bold(btnVoice); FontHelper.bold(btnEpisode);

        btnBack.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        btnResume.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { resumeSaved(); } });
        btnPlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (showTorrents && !torrents.isEmpty()) startTorrent(torrents.get(0), false);
                else if (!onlineSources.isEmpty()) openOnline(onlineSources.get(0));
            }
        });
        btnDownload.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!torrents.isEmpty()) startTorrent(torrents.get(0), true);
                else Toast.makeText(DetailActivity.this, "Выбери раздачу для скачивания", Toast.LENGTH_SHORT).show();
            }
        });
        tabTorrents.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showTorrents = true; refreshTabs(); } });
        tabOnline.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showTorrents = false; refreshTabs(); } });

        applyTheme();
        bindInfo();
        refreshResume();
        loadAll();
    }

    @Override
    protected void onResume() { super.onResume(); refreshResume(); }

    private void applyTheme() {
        ThemeManager.Palette p = ThemeManager.current(this);
        detailRoot.setBackgroundColor(p.bg);
        detailScrim.setBackground(ThemeManager.makeDetailScrim(this));
        btnBack.setBackground(ThemeManager.makePill(this, false)); btnBack.setTextColor(p.text);
        tvDetailBrand.setText(ThemeManager.makeBrandSpannable(this));
        tvDetailTitle.setTextColor(p.text); tvDetailOrig.setTextColor(p.muted);
        tvDetailExtra.setTextColor(p.muted); tvDetailDesc.setTextColor(p.textSecondary);
        btnResume.setBackground(ThemeManager.makePill(this, true)); btnResume.setTextColor(p.accentText);
        btnPlay.setBackground(ThemeManager.makeButton(this, true)); btnPlay.setTextColor(p.primaryBtnText);
        btnDownload.setBackground(ThemeManager.makeButton(this, false)); btnDownload.setTextColor(p.text);
        detailDots.setDotColor(p.accent); tvStreamStatus.setTextColor(p.accent);
        btnVoice.setBackground(ThemeManager.makeButton(this, false)); btnVoice.setTextColor(p.text);
        btnEpisode.setBackground(ThemeManager.makeButton(this, false)); btnEpisode.setTextColor(p.text);
        refreshTabs();
    }

    private void refreshTabs() {
        ThemeManager.Palette p = ThemeManager.current(this);
        tabTorrents.setBackground(ThemeManager.makePill(this, showTorrents)); tabTorrents.setTextColor(showTorrents ? p.accentText : p.text);
        tabOnline.setBackground(ThemeManager.makePill(this, !showTorrents)); tabOnline.setTextColor(!showTorrents ? p.accentText : p.text);
        torrentsContainer.setVisibility(showTorrents ? View.VISIBLE : View.GONE);
        onlineSection.setVisibility(showTorrents ? View.GONE : View.VISIBLE);
    }

    private void refreshResume() {
        saved = WatchHistoryStore.find(this, item.getUniqueKey());
        if (saved != null && saved.currentTime >= 5) {
            btnResume.setVisibility(View.VISIBLE);
            btnResume.setText("▶  ПРОДОЛЖИТЬ С " + WatchHistoryStore.fmtSec(saved.currentTime));
        } else btnResume.setVisibility(View.GONE);
    }

    private void bindInfo() {
        tvDetailTitle.setText(item.title);
        tvDetailOrig.setText(item.origTitle);
        tvDetailOrig.setVisibility(item.origTitle.isEmpty() || item.origTitle.equalsIgnoreCase(item.title) ? View.GONE : View.VISIBLE);
        metaChipsRow.removeAllViews();
        if (item.year > 0) addMeta(String.valueOf(item.year), false);
        if (item.rating > 0.1) addMeta(String.format(Locale.US, "★ %.1f", item.rating), true);
        addMeta(item.getKindLabel(), false);
        if (!item.duration.isEmpty()) addMeta(item.duration, false);
        tvDetailExtra.setText(item.genres + (item.countries.isEmpty() ? "" : " • " + item.countries));
        tvDetailDesc.setText(item.description.isEmpty() ? "Загружаем описание..." : item.description);
        ImageLoader.load(ivDetailPoster, null, item.poster, 400);
        ImageLoader.load(detailBackdrop, null, item.backdrop.isEmpty() ? item.poster : item.backdrop, 760);
    }

    private void addMeta(String t, boolean hi) {
        ThemeManager.Palette p = ThemeManager.current(this);
        TextView tv = new TextView(this);
        tv.setText(t); tv.setTextSize(10.5f); FontHelper.mono(tv);
        tv.setPadding((int) ThemeManager.dp(this, 8), (int) ThemeManager.dp(this, 4), (int) ThemeManager.dp(this, 8), (int) ThemeManager.dp(this, 4));
        tv.setBackground(ThemeManager.makeBadge(this, hi)); tv.setTextColor(hi ? p.accentText : p.text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) ThemeManager.dp(this, 6); tv.setLayoutParams(lp); metaChipsRow.addView(tv);
    }

    private void loadAll() {
        detailDots.setVisibility(View.VISIBLE); detailDots.setAnimating(true);
        tvStreamStatus.setText("Ищем торренты напрямую с устройства (JacRed)...");
        executor.execute(new Runnable() {
            @Override public void run() {
                CatalogApi.enrichDetails(item);
                ui.post(new Runnable() { @Override public void run() { bindInfo(); } });
                final List<JacRedClient.TorrentItem> jr = JacRedClient.search(
                    item.title, item.origTitle, item.year, item.isSeriesLike(), Config.isAllow4kHevc(DetailActivity.this));
                ui.post(new Runnable() {
                    @Override public void run() {
                        torrents.clear(); torrents.addAll(jr);
                        tabTorrents.setText("ТОРРЕНТЫ (" + torrents.size() + ")");
                        renderTorrents();
                        detailDots.setAnimating(false); detailDots.setVisibility(View.GONE);
                        if (!torrents.isEmpty()) {
                            tvStreamStatus.setText("Найдено локально: " + torrents.size() + " раздач (100% P2P с телефона)");
                            tvStreamStatus.setTextColor(ThemeManager.current(DetailActivity.this).okColor);
                            showTorrents = true; refreshTabs();
                        } else {
                            tvStreamStatus.setText("Раздач не найдено — смотри вкладку «Онлайн»");
                            showTorrents = false; refreshTabs();
                        }
                    }
                });
                final List<OnlineFallbackResolver.OnlineSource> on = OnlineFallbackResolver.resolve(item, selectedEpisode);
                ui.post(new Runnable() {
                    @Override public void run() {
                        onlineSources.clear(); onlineSources.addAll(on);
                        tabOnline.setText("ОНЛАЙН (" + onlineSources.size() + ")");
                        renderOnline();
                    }
                });
            }
        });
    }

    private void renderTorrents() {
        torrentsContainer.removeAllViews();
        ThemeManager.Palette p = ThemeManager.current(this);
        if (torrents.isEmpty()) {
            TextView em = new TextView(this);
            em.setText("В JacRed пока нет активных раздач с сидами.");
            em.setTextColor(p.muted); em.setTextSize(12); FontHelper.body(em);
            torrentsContainer.addView(em);
            return;
        }
        int pad = (int) ThemeManager.dp(this, 12);
        for (final JacRedClient.TorrentItem t : torrents) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(pad, pad, pad, pad);
            card.setBackground(ThemeManager.makeCard(this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) ThemeManager.dp(this, 8);
            card.setLayoutParams(lp);

            LinearLayout badges = new LinearLayout(this);
            badges.setOrientation(LinearLayout.HORIZONTAL);
            badges.setGravity(Gravity.CENTER_VERTICAL);
            addBadge(badges, t.quality, p.accent, p.accentText);
            addBadge(badges, t.codec, t.isHevc ? 0xFFB45309 : 0xFF15803D, Color.WHITE);
            addBadge(badges, t.size, p.surfaceFocus, p.text);
            addBadge(badges, "▲ " + t.seeds, t.seeds >= 20 ? 0xFF15803D : 0xFFB45309, Color.WHITE);
            card.addView(badges);

            TextView tvT = new TextView(this);
            tvT.setText(t.title); tvT.setTextSize(12); tvT.setMaxLines(2); tvT.setTextColor(p.text); FontHelper.body(tvT);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = (int) ThemeManager.dp(this, 6);
            tvT.setLayoutParams(tlp);
            card.addView(tvT);

            TextView tvV = new TextView(this);
            tvV.setText(t.voice + " • " + t.tracker); tvV.setTextSize(10.5f); tvV.setTextColor(p.muted); FontHelper.mono(tvV);
            card.addView(tvV);

            card.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startTorrent(t, false); } });
            torrentsContainer.addView(card);
        }
    }

    private void addBadge(LinearLayout r, String txt, int bg, int fg) {
        TextView tv = new TextView(this);
        tv.setText(txt); tv.setTextSize(10); tv.setTextColor(fg); FontHelper.mono(tv);
        tv.setPadding((int) ThemeManager.dp(this, 7), (int) ThemeManager.dp(this, 3), (int) ThemeManager.dp(this, 7), (int) ThemeManager.dp(this, 3));
        GradientDrawable gd = new GradientDrawable(); gd.setColor(bg); gd.setCornerRadius(ThemeManager.dp(this, 6)); tv.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) ThemeManager.dp(this, 6); tv.setLayoutParams(lp); r.addView(tv);
    }

    private void renderOnline() {
        sourcesContainer.removeAllViews();
        ThemeManager.Palette p = ThemeManager.current(this);
        for (final OnlineFallbackResolver.OnlineSource s : onlineSources) {
            TextView tv = new TextView(this);
            tv.setText(s.label); tv.setTextSize(12); FontHelper.bold(tv);
            tv.setPadding((int) ThemeManager.dp(this, 14), (int) ThemeManager.dp(this, 9), (int) ThemeManager.dp(this, 14), (int) ThemeManager.dp(this, 9));
            tv.setBackground(ThemeManager.makePill(this, false)); tv.setTextColor(p.text);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) ThemeManager.dp(this, 8); tv.setLayoutParams(lp);
            tv.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openOnline(s); } });
            sourcesContainer.addView(tv);
        }
    }

    private void startTorrent(final JacRedClient.TorrentItem t, final boolean keepPermanent) {
        detailDots.setVisibility(View.VISIBLE); detailDots.setAnimating(true);
        tvStreamStatus.setText("P2P: получаем список файлов с пиров (локально)...");
        executor.execute(new Runnable() {
            @Override public void run() {
                final LocalTorrentEngine.PrepareResult res = LocalTorrentEngine.prepareMagnet(
                    DetailActivity.this, t.magnet, item.title, keepPermanent);
                ui.post(new Runnable() {
                    @Override public void run() {
                        detailDots.setAnimating(false); detailDots.setVisibility(View.GONE);
                        if (!res.ok) {
                            tvStreamStatus.setText(res.error);
                            tvStreamStatus.setTextColor(ThemeManager.current(DetailActivity.this).errColor);
                            Toast.makeText(DetailActivity.this, res.error, Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (res.files.size() == 1) {
                            launchTorrentFile(t, res.key, res.files.get(0), keepPermanent, 0, -1);
                        } else {
                            String[] names = new String[res.files.size()];
                            for (int i = 0; i < names.length; i++) {
                                names[i] = (i + 1) + ". " + res.files.get(i).name + " (" + JacRedClient.formatBytes(res.files.get(i).length) + ")";
                            }
                            StyledModal.showChoice(DetailActivity.this, "Выбери серию / файл", names, 0, null,
                                new StyledModal.OnPickListener() {
                                    @Override public void onPick(int idx) {
                                        launchTorrentFile(t, res.key, res.files.get(idx), keepPermanent, 0, -1);
                                    }
                                });
                        }
                    }
                });
            }
        });
    }

    private void launchTorrentFile(JacRedClient.TorrentItem t, String key, LocalTorrentEngine.TorrentFileEntry f, boolean keepPermanent, int resumeMs, int audioIdx) {
        LocalTorrentEngine.activateFile(key, f.index);
        WatchHistoryStore.Entry h = new WatchHistoryStore.Entry();
        h.id = item.getUniqueKey(); h.title = item.title; h.poster = item.poster;
        h.type = item.isSeriesLike() ? "series" : "movie";
        h.magnet = t.magnet; h.fileIdx = f.index; h.episodeTitle = item.isSeriesLike() ? f.name : "";
        h.voice = t.voice; h.audioTrackIndex = audioIdx;
        h.kpId = item.kpId; h.imdbId = item.imdbId; h.tmdbId = item.tmdbId; h.year = item.year;

        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("title", item.title + (item.isSeriesLike() ? " • " + f.name : ""));
        i.putExtra("torrKey", key);
        i.putExtra("fileIdx", f.index);
        i.putExtra("streamUrl", f.streamUrl);
        i.putExtra("keepPermanent", keepPermanent);
        i.putExtra("resumeMs", resumeMs);
        i.putExtra("audioTrackIndex", audioIdx);
        i.putExtra("history", h);
        startActivity(i);
    }

    private void resumeSaved() {
        if (saved == null || saved.magnet.isEmpty()) return;
        JacRedClient.TorrentItem t = new JacRedClient.TorrentItem();
        t.magnet = saved.magnet; t.voice = saved.voice;
        detailDots.setVisibility(View.VISIBLE); detailDots.setAnimating(true);
        tvStreamStatus.setText("Возобновляем P2P поток...");
        executor.execute(new Runnable() {
            @Override public void run() {
                final LocalTorrentEngine.PrepareResult res = LocalTorrentEngine.prepareMagnet(
                    DetailActivity.this, saved.magnet, item.title, false);
                ui.post(new Runnable() {
                    @Override public void run() {
                        detailDots.setAnimating(false); detailDots.setVisibility(View.GONE);
                        if (!res.ok) { Toast.makeText(DetailActivity.this, res.error, Toast.LENGTH_LONG).show(); return; }
                        LocalTorrentEngine.TorrentFileEntry chosen = res.files.get(0);
                        for (LocalTorrentEngine.TorrentFileEntry f : res.files) if (f.index == saved.fileIdx) { chosen = f; break; }
                        launchTorrentFile(t, res.key, chosen, false, (int) (saved.currentTime * 1000L), saved.audioTrackIndex);
                    }
                });
            }
        });
    }

    private void openOnline(OnlineFallbackResolver.OnlineSource s) {
        Intent i = new Intent(this, WebPlayerActivity.class);
        i.putExtra("title", item.title + " • " + s.label);
        i.putExtra("url", s.url);
        i.putExtra("referer", s.referer);
        startActivity(i);
    }
}

package fun.c4ebu.watch.app;

import android.app.Activity;
import android.app.Dialog;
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
import android.widget.HorizontalScrollView;
import android.widget.EditText;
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
    private TextView btnResume, btnPlay, btnDownload, btnWaitRelease, tvStreamStatus, tvVpnBanner;
    private TextView tabTorrents, tabOnline, btnVoice, btnEpisode;
    private BouncingDotsView detailDots;

    private TitleItem item;
    private WatchHistoryStore.Entry saved;
    private VpnHelper.IpRegion ipRegion = null;
    private final List<JacRedClient.TorrentItem> torrents = new ArrayList<JacRedClient.TorrentItem>();
    private final List<KodikClient.KodikTranslation> kodikList = new ArrayList<KodikClient.KodikTranslation>();
    private final List<OnlineFallbackResolver.OnlineSource> onlineSources = new ArrayList<OnlineFallbackResolver.OnlineSource>();

    private boolean showTorrents = false; // Kodik is PRIMARY by default
    private int selectedKodikIdx = 0;
    private int selectedEpisodeIdx = 0;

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
        btnWaitRelease = (TextView) findViewById(R.id.btnWaitRelease);
        detailDots = (BouncingDotsView) findViewById(R.id.detailDots);
        tvStreamStatus = (TextView) findViewById(R.id.tvStreamStatus);
        tvVpnBanner = (TextView) findViewById(R.id.tvVpnBanner);
        tabTorrents = (TextView) findViewById(R.id.tabTorrents);
        tabOnline = (TextView) findViewById(R.id.tabOnline);
        torrentsContainer = (LinearLayout) findViewById(R.id.torrentsContainer);
        onlineSection = (LinearLayout) findViewById(R.id.onlineSection);
        sourcesContainer = (LinearLayout) findViewById(R.id.sourcesContainer);
        btnVoice = (TextView) findViewById(R.id.btnVoice);
        btnEpisode = (TextView) findViewById(R.id.btnEpisode);

        // Unbounded on primary action buttons and headers
        FontHelper.display(btnBack);
        FontHelper.brand(tvDetailBrand);
        FontHelper.display(tvDetailTitle);
        FontHelper.body(tvDetailOrig);
        FontHelper.mono(tvDetailExtra);
        FontHelper.body(tvDetailDesc);
        FontHelper.display(btnResume);
        FontHelper.display(btnPlay);
        FontHelper.display(btnDownload);
        FontHelper.display(btnWaitRelease);
        FontHelper.body(tvVpnBanner);
        FontHelper.mono(tvStreamStatus);
        FontHelper.display(tabTorrents);
        FontHelper.display(tabOnline);
        FontHelper.bold(btnVoice);
        FontHelper.bold(btnEpisode);

        UiAnim.attachPressScale(btnBack);
        UiAnim.attachPressScale(btnResume);
        UiAnim.attachPressScale(btnPlay);
        UiAnim.attachPressScale(btnDownload);
        UiAnim.attachPressScale(btnWaitRelease);
        UiAnim.attachPressScale(tabTorrents);
        UiAnim.attachPressScale(tabOnline);
        UiAnim.attachPressScale(btnVoice);
        UiAnim.attachPressScale(btnEpisode);

        btnBack.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        btnResume.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { resumeSaved(); } });
        btnPlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!showTorrents && !kodikList.isEmpty()) {
                    playKodik(kodikList.get(selectedKodikIdx), selectedEpisodeIdx, 0);
                } else if (showTorrents && !torrents.isEmpty()) {
                    startTorrent(torrents.get(0), false);
                } else if (!kodikList.isEmpty()) {
                    playKodik(kodikList.get(selectedKodikIdx), selectedEpisodeIdx, 0);
                } else if (!onlineSources.isEmpty()) {
                    openOnline(onlineSources.get(0));
                } else if (!torrents.isEmpty()) {
                    startTorrent(torrents.get(0), false);
                } else {
                    Toast.makeText(DetailActivity.this, "Источники ещё загружаются...", Toast.LENGTH_SHORT).show();
                }
            }
        });
        btnDownload.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!torrents.isEmpty()) startTorrent(torrents.get(0), true);
                else Toast.makeText(DetailActivity.this, "Выбери раздачу для скачивания", Toast.LENGTH_SHORT).show();
            }
        });
        btnWaitRelease.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean watching = ReleaseWatchStore.toggle(DetailActivity.this, item);
                refreshWaitButton();
                Toast.makeText(DetailActivity.this,
                    watching ? "Уведомим, когда появится раздача" : "Убрано из ожидания",
                    Toast.LENGTH_SHORT).show();
            }
        });

        btnVoice.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickKodikVoice(); } });
        btnEpisode.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickKodikEpisode(); } });

        tabTorrents.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTorrents = true; refreshTabs(true); }
        });
        tabOnline.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTorrents = false; refreshTabs(true); }
        });

        applyTheme();
        bindInfo();
        refreshWaitButton();
        refreshResume();
        loadAll();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshResume();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, R.anim.fade_out_fast);
    }

    private void applyTheme() {
        ThemeManager.Palette p = ThemeManager.current(this);
        detailRoot.setBackgroundColor(p.bg);
        detailScrim.setBackground(ThemeManager.makeDetailScrim(this));
        btnBack.setBackground(ThemeManager.makePill(this, false)); btnBack.setTextColor(p.text);
        UiAnim.setLeftIcon(btnBack, R.drawable.ic_back, p.text, 16, 4);

        tvDetailBrand.setText(ThemeManager.makeBrandSpannable(this));
        tvDetailTitle.setTextColor(p.text); tvDetailOrig.setTextColor(p.muted);
        tvDetailExtra.setTextColor(p.muted); tvDetailDesc.setTextColor(p.textSecondary);

        btnResume.setBackground(ThemeManager.makePill(this, true)); btnResume.setTextColor(p.accentText);
        UiAnim.setLeftIcon(btnResume, R.drawable.ic_play, p.accentText, 16, 6);

        btnPlay.setBackground(ThemeManager.makeButton(this, true)); btnPlay.setTextColor(p.primaryBtnText);
        UiAnim.setLeftIcon(btnPlay, R.drawable.ic_play, p.primaryBtnText, 17, 6);

        btnDownload.setBackground(ThemeManager.makeButton(this, false)); btnDownload.setTextColor(p.text);
        UiAnim.setLeftIcon(btnDownload, R.drawable.ic_download, p.text, 17, 6);

        detailDots.setDotColor(p.accent); tvStreamStatus.setTextColor(p.accent);
        btnVoice.setBackground(ThemeManager.makeButton(this, false)); btnVoice.setTextColor(p.text);
        btnEpisode.setBackground(ThemeManager.makeButton(this, false)); btnEpisode.setTextColor(p.text);
        refreshTabs(false);
        refreshVpnBanner();
    }

    private void refreshWaitButton() {
        boolean w = ReleaseWatchStore.isWatching(this, item.getUniqueKey());
        ThemeManager.Palette p = ThemeManager.current(this);
        btnWaitRelease.setBackground(ThemeManager.makePill(this, w));
        btnWaitRelease.setTextColor(w ? p.accentText : p.text);
        btnWaitRelease.setText(w ? "В СПИСКЕ ОЖИДАНИЯ РЕЛИЗА" : "ЖДУ РЕЛИЗ НА ТОРРЕНТАХ");
        UiAnim.setLeftIcon(btnWaitRelease, w ? R.drawable.ic_bell_check : R.drawable.ic_bell, w ? p.accentText : p.accent, 16, 8);
    }

    private void refreshVpnBanner() {
        ThemeManager.Palette p = ThemeManager.current(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(ThemeManager.dp(this, 12));
        if (ipRegion == null) {
            gd.setColor(0x22818CF8);
            gd.setStroke((int) ThemeManager.dp(this, 1), p.border);
            tvVpnBanner.setTextColor(p.text);
            tvVpnBanner.setText("Определяем регион IP для выбора прямого парсинга или JacRed...");
            UiAnim.setLeftIcon(tvVpnBanner, R.drawable.ic_globe, p.accent, 18, 10);
        } else if (!ipRegion.isRussian) {
            gd.setColor(0x2415803D);
            gd.setStroke((int) ThemeManager.dp(this, 1), 0xFF34D399);
            tvVpnBanner.setTextColor(p.text);
            String cc = ipRegion.countryCode.isEmpty() ? "VPN" : ipRegion.countryCode;
            tvVpnBanner.setText("Зарубежный IP (" + cc + ") — прямой парсинг Rutor / NNM-Club / RuTracker (таймаут 15с, затем резерв JacRed).");
            UiAnim.setLeftIcon(tvVpnBanner, R.drawable.ic_shield, 0xFF34D399, 18, 10);
        } else {
            gd.setColor(0x26B45309);
            gd.setStroke((int) ThemeManager.dp(this, 1), 0xFFF59E0B);
            tvVpnBanner.setTextColor(p.text);
            tvVpnBanner.setText("Обнаружен РФ IP — прямой поиск торрентов работает только с VPN. Сейчас подключён JacRed (может занять больше времени).");
            UiAnim.setLeftIcon(tvVpnBanner, R.drawable.ic_warning, 0xFFF59E0B, 18, 10);
        }
        tvVpnBanner.setBackground(gd);
        tvVpnBanner.setVisibility(showTorrents ? View.VISIBLE : View.GONE);
    }

    private void refreshTabs(boolean animate) {
        ThemeManager.Palette p = ThemeManager.current(this);
        tabTorrents.setBackground(ThemeManager.makePill(this, showTorrents));
        tabTorrents.setTextColor(showTorrents ? p.accentText : p.text);
        tabOnline.setBackground(ThemeManager.makePill(this, !showTorrents));
        tabOnline.setTextColor(!showTorrents ? p.accentText : p.text);
        if (animate) {
            if (showTorrents) {
                UiAnim.crossfadeShow(torrentsContainer, onlineSection);
            } else {
                UiAnim.crossfadeShow(onlineSection, torrentsContainer);
            }
        } else {
            torrentsContainer.setVisibility(showTorrents ? View.VISIBLE : View.GONE);
            onlineSection.setVisibility(showTorrents ? View.GONE : View.VISIBLE);
        }
        refreshVpnBanner();
    }

    private void refreshResume() {
        saved = WatchHistoryStore.find(this, item.getUniqueKey());
        if (saved != null && saved.currentTime >= 5) {
            btnResume.setVisibility(View.VISIBLE);
            String v = (saved.voice != null && !saved.voice.isEmpty()) ? (" · " + saved.voice) : "";
            btnResume.setText("ПРОДОЛЖИТЬ С " + WatchHistoryStore.fmtSec(saved.currentTime) + v);
        } else {
            btnResume.setVisibility(View.GONE);
        }
    }

    private void bindInfo() {
        tvDetailTitle.setText(item.title);
        tvDetailOrig.setText(item.origTitle);
        tvDetailOrig.setVisibility(item.origTitle.isEmpty() || item.origTitle.equalsIgnoreCase(item.title) ? View.GONE : View.VISIBLE);
        metaChipsRow.removeAllViews();
        if (item.year > 0) addMeta(String.valueOf(item.year), false, 0);
        if (item.rating > 0.1) addMeta(String.format(Locale.US, "%.1f", item.rating), true, R.drawable.ic_star);
        addMeta(item.getKindLabel(), false, 0);
        if (!item.duration.isEmpty()) addMeta(item.duration, false, 0);
        tvDetailExtra.setText(item.genres + (item.countries.isEmpty() ? "" : " · " + item.countries));
        tvDetailDesc.setText(item.description.isEmpty() ? "Загружаем описание..." : item.description);
        ImageLoader.load(ivDetailPoster, null, item.poster, 400);
        ImageLoader.load(detailBackdrop, null, item.backdrop.isEmpty() ? item.poster : item.backdrop, 760);
    }

    private void addMeta(String t, boolean hi, int iconRes) {
        ThemeManager.Palette p = ThemeManager.current(this);
        TextView tv = new TextView(this);
        tv.setText(t); tv.setTextSize(10.5f); tv.setGravity(Gravity.CENTER_VERTICAL); FontHelper.mono(tv);
        tv.setPadding((int) ThemeManager.dp(this, 9), (int) ThemeManager.dp(this, 4), (int) ThemeManager.dp(this, 9), (int) ThemeManager.dp(this, 4));
        tv.setBackground(ThemeManager.makeBadge(this, hi));
        int fg = hi ? p.accentText : p.text;
        tv.setTextColor(fg);
        if (iconRes != 0) UiAnim.setLeftIcon(tv, iconRes, fg, 12, 4);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) ThemeManager.dp(this, 6); tv.setLayoutParams(lp); metaChipsRow.addView(tv);
    }

    private void loadAll() {
        detailDots.setVisibility(View.VISIBLE); detailDots.setAnimating(true);
        tvStreamStatus.setText("Ищем Kodik (строгое совпадение) и проверяем IP...");
        executor.execute(new Runnable() {
            @Override public void run() {
                CatalogApi.enrichDetails(item);
                ui.post(new Runnable() { @Override public void run() { bindInfo(); } });

                // 1. PRIMARY: Strict Kodik search (ported from film.js)
                final List<KodikClient.KodikTranslation> kList = KodikClient.search(item);
                ui.post(new Runnable() {
                    @Override public void run() {
                        kodikList.clear();
                        kodikList.addAll(kList);
                        selectedKodikIdx = 0;
                        selectedEpisodeIdx = 0;
                        updateKodikControls();
                        tabOnline.setText("KODIK / ОНЛАЙН (" + kodikList.size() + ")");
                        if (!kodikList.isEmpty()) {
                            tvStreamStatus.setText("Kodik готов: " + kodikList.size() + " озвучек");
                            tvStreamStatus.setTextColor(ThemeManager.current(DetailActivity.this).okColor);
                            showTorrents = false;
                            refreshTabs(false);
                        }
                    }
                });

                // 2. Online fallback balancers
                final List<OnlineFallbackResolver.OnlineSource> on = OnlineFallbackResolver.resolve(item, 1);
                ui.post(new Runnable() {
                    @Override public void run() {
                        onlineSources.clear();
                        onlineSources.addAll(on);
                        renderOnline();
                    }
                });

                // 3. Fast IP check: RU IP -> JacRed; Foreign IP -> DirectTrackerClient (15s timeout) -> fallback JacRed
                final VpnHelper.IpRegion region = VpnHelper.checkIpRegion(DetailActivity.this, false);
                ui.post(new Runnable() {
                    @Override public void run() {
                        ipRegion = region;
                        refreshVpnBanner();
                    }
                });

                final boolean allow4k = Config.isAllow4kHevc(DetailActivity.this);
                final String sourceLabel;
                List<JacRedClient.TorrentItem> foundTorrents;
                if (!region.isRussian) {
                    foundTorrents = DirectTrackerClient.searchAll(item.title, item.origTitle, item.year, allow4k);
                    if (foundTorrents.isEmpty()) {
                        foundTorrents = JacRedClient.search(item.title, item.origTitle, item.year, item.isSeriesLike(), allow4k);
                        sourceLabel = "JacRed (таймаут 15с)";
                    } else {
                        String sum = DirectTrackerClient.getLastSummary();
                        sourceLabel = sum.isEmpty()
                            ? ("прямой парсинг (" + region.countryCode + ")")
                            : ("прямой: " + sum);
                    }
                } else {
                    foundTorrents = JacRedClient.search(item.title, item.origTitle, item.year, item.isSeriesLike(), allow4k);
                    sourceLabel = "JacRed (РФ IP)";
                }

                final List<JacRedClient.TorrentItem> finalTorrents = foundTorrents;
                ui.post(new Runnable() {
                    @Override public void run() {
                        torrents.clear();
                        torrents.addAll(finalTorrents);
                        tabTorrents.setText("ТОРРЕНТЫ (" + torrents.size() + ")");
                        renderTorrents();
                        detailDots.setAnimating(false);
                        detailDots.setVisibility(View.GONE);
                        if (kodikList.isEmpty() && !torrents.isEmpty()) {
                            showTorrents = true;
                            refreshTabs(true);
                            tvStreamStatus.setText("Найдено раздач: " + torrents.size() + " · " + sourceLabel);
                            tvStreamStatus.setTextColor(ThemeManager.current(DetailActivity.this).okColor);
                        } else if (!kodikList.isEmpty()) {
                            tvStreamStatus.setText("Kodik: " + kodikList.size() + " · Торренты: " + torrents.size() + " (" + sourceLabel + ")");
                        } else {
                            tvStreamStatus.setText("Раздач пока нет — добавь в «Жду релиз»");
                        }
                    }
                });
            }
        });
    }

    private void updateKodikControls() {
        if (kodikList.isEmpty()) {
            btnVoice.setText("Озвучка: нет в Kodik");
            btnEpisode.setVisibility(View.GONE);
            return;
        }
        KodikClient.KodikTranslation kt = kodikList.get(Math.min(selectedKodikIdx, kodikList.size() - 1));
        btnVoice.setText("Озвучка: " + kt.voiceTitle);
        if (!kt.episodes.isEmpty()) {
            btnEpisode.setVisibility(View.VISIBLE);
            int safeEp = Math.min(selectedEpisodeIdx, kt.episodes.size() - 1);
            btnEpisode.setText("Серия: " + kt.episodes.get(safeEp));
        } else {
            btnEpisode.setVisibility(View.GONE);
        }
    }

    private void pickKodikVoice() {
        if (kodikList.isEmpty()) return;
        String[] labels = new String[kodikList.size()];
        for (int i = 0; i < kodikList.size(); i++) {
            KodikClient.KodikTranslation kt = kodikList.get(i);
            labels[i] = kt.voiceTitle + (kt.episodesCount > 1 ? " (" + kt.episodesCount + " сер.)" : "");
        }
        StyledModal.showChoice(this, "Выбери озвучку (Kodik)", labels, selectedKodikIdx, null,
            new StyledModal.OnPickListener() {
                @Override public void onPick(int idx) {
                    selectedKodikIdx = idx;
                    selectedEpisodeIdx = 0;
                    updateKodikControls();
                }
            });
    }

    private void pickKodikEpisode() {
        if (kodikList.isEmpty()) return;
        KodikClient.KodikTranslation kt = kodikList.get(selectedKodikIdx);
        if (kt.episodes.isEmpty()) return;
        StyledModal.showChoice(this, "Выбери серию", kt.episodes.toArray(new String[0]), selectedEpisodeIdx, null,
            new StyledModal.OnPickListener() {
                @Override public void onPick(int idx) {
                    selectedEpisodeIdx = idx;
                    updateKodikControls();
                }
            });
    }

    private void renderTorrents() {
        torrentsContainer.removeAllViews();
        ThemeManager.Palette p = ThemeManager.current(this);
        if (torrents.isEmpty()) {
            TextView em = new TextView(this);
            em.setText("Активных раздач с сидами пока не найдено.");
            em.setTextColor(p.muted); em.setTextSize(12); FontHelper.body(em);
            torrentsContainer.addView(em);

            TextView btnRetry = new TextView(this);
            btnRetry.setText("ПОВТОРИТЬ ПОИСК РАЗДАЧ");
            btnRetry.setTextSize(10.5f);
            btnRetry.setGravity(Gravity.CENTER);
            int bp = (int) ThemeManager.dp(this, 11);
            btnRetry.setPadding(bp + 6, bp, bp + 6, bp);
            btnRetry.setBackground(ThemeManager.makeButton(this, false));
            btnRetry.setTextColor(p.text);
            FontHelper.display(btnRetry);
            UiAnim.attachPressScale(btnRetry);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = (int) ThemeManager.dp(this, 10);
            btnRetry.setLayoutParams(rlp);
            btnRetry.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    VpnHelper.invalidateCache();
                    loadAll();
                }
            });
            torrentsContainer.addView(btnRetry);
            return;
        }
        int pad = (int) ThemeManager.dp(this, 13);
        int idx = 0;
        for (final JacRedClient.TorrentItem t : torrents) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(pad, pad, pad, pad);
            card.setBackground(ThemeManager.makeCard(this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) ThemeManager.dp(this, 10);
            card.setLayoutParams(lp);
            UiAnim.attachPressScale(card);

            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout badges = new LinearLayout(this);
            badges.setOrientation(LinearLayout.HORIZONTAL);
            badges.setGravity(Gravity.CENTER_VERTICAL);
            addBadge(badges, t.quality, p.accent, p.accentText, 0);
            addBadge(badges, t.codec, t.isHevc ? 0xFFB45309 : 0xFF15803D, Color.WHITE, 0);
            addBadge(badges, t.size, p.surfaceFocus, p.text, 0);
            addBadge(badges, t.seeds + " / " + t.peers, t.seeds >= 20 ? 0xFF15803D : 0xFFB45309, Color.WHITE, R.drawable.ic_seed);
            if (t.adWarning != null && !t.adWarning.isEmpty()) {
                addBadge(badges, t.adWarning, 0xFFB91C1C, Color.WHITE, R.drawable.ic_warning);
            }
            hsv.addView(badges);
            card.addView(hsv);

            TextView tvT = new TextView(this);
            tvT.setText(t.title); tvT.setTextSize(12.5f); tvT.setMaxLines(2); tvT.setTextColor(p.text); FontHelper.body(tvT);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = (int) ThemeManager.dp(this, 8);
            tvT.setLayoutParams(tlp);
            card.addView(tvT);

            TextView tvV = new TextView(this);
            tvV.setText(t.voice + " · " + t.tracker); tvV.setTextSize(10.5f); tvV.setTextColor(p.muted); FontHelper.mono(tvV);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.topMargin = (int) ThemeManager.dp(this, 4);
            tvV.setLayoutParams(vlp);
            card.addView(tvV);

            card.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startTorrent(t, false); } });
            torrentsContainer.addView(card);
            if (idx < 8) UiAnim.fadeSlideIn(card, idx * 35);
            idx++;
        }
    }

    private void addBadge(LinearLayout r, String txt, int bg, int fg, int iconRes) {
        TextView tv = new TextView(this);
        tv.setText(txt); tv.setTextSize(9.5f); tv.setTextColor(fg); tv.setGravity(Gravity.CENTER_VERTICAL); FontHelper.mono(tv);
        tv.setPadding((int) ThemeManager.dp(this, 7), (int) ThemeManager.dp(this, 4), (int) ThemeManager.dp(this, 7), (int) ThemeManager.dp(this, 4));
        if (iconRes != 0) UiAnim.setLeftIcon(tv, iconRes, fg, 12, 4);
        GradientDrawable gd = new GradientDrawable(); gd.setColor(bg); gd.setCornerRadius(ThemeManager.dp(this, 6)); tv.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) ThemeManager.dp(this, 6); tv.setLayoutParams(lp); r.addView(tv);
    }

    private void renderOnline() {
        sourcesContainer.removeAllViews();
        ThemeManager.Palette p = ThemeManager.current(this);
        if (!kodikList.isEmpty()) {
            TextView kBtn = new TextView(this);
            kBtn.setText("Kodik (без рекламы)"); kBtn.setTextSize(11.5f); FontHelper.display(kBtn);
            kBtn.setPadding((int) ThemeManager.dp(this, 14), (int) ThemeManager.dp(this, 10), (int) ThemeManager.dp(this, 14), (int) ThemeManager.dp(this, 10));
            kBtn.setBackground(ThemeManager.makePill(this, true)); kBtn.setTextColor(p.accentText);
            UiAnim.setLeftIcon(kBtn, R.drawable.ic_play, p.accentText, 14, 6);
            UiAnim.attachPressScale(kBtn);
            LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            klp.rightMargin = (int) ThemeManager.dp(this, 8); kBtn.setLayoutParams(klp);
            kBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { playKodik(kodikList.get(selectedKodikIdx), selectedEpisodeIdx, 0); }
            });
            sourcesContainer.addView(kBtn);
        }
        for (final OnlineFallbackResolver.OnlineSource s : onlineSources) {
            TextView tv = new TextView(this);
            tv.setText(s.label); tv.setTextSize(11.5f); FontHelper.bold(tv);
            tv.setPadding((int) ThemeManager.dp(this, 14), (int) ThemeManager.dp(this, 10), (int) ThemeManager.dp(this, 14), (int) ThemeManager.dp(this, 10));
            tv.setBackground(ThemeManager.makePill(this, false)); tv.setTextColor(p.text);
            UiAnim.attachPressScale(tv);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) ThemeManager.dp(this, 8); tv.setLayoutParams(lp);
            tv.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openOnline(s); } });
            sourcesContainer.addView(tv);
        }
    }

    private void playKodik(final KodikClient.KodikTranslation kt, final int epIdx, final int resumeMs) {
        String link = kt.link;
        String epLabel = "";
        if (!kt.episodes.isEmpty() && epIdx >= 0 && epIdx < kt.episodes.size()) {
            epLabel = kt.episodes.get(epIdx);
            String el = kt.episodeLinks.get(epLabel);
            if (el != null && !el.isEmpty()) link = el;
        }
        final String targetLink = link;
        final String finalEpLabel = epLabel;

        detailDots.setVisibility(View.VISIBLE); detailDots.setAnimating(true);
        tvStreamStatus.setText("Kodik: извлекаем прямой поток без рекламы...");
        executor.execute(new Runnable() {
            @Override public void run() {
                final KodikClient.ExtractResult res = KodikClient.extractStream(targetLink, "");
                ui.post(new Runnable() {
                    @Override public void run() {
                        detailDots.setAnimating(false); detailDots.setVisibility(View.GONE);
                        if (!res.ok) {
                            tvStreamStatus.setText(res.error);
                            tvStreamStatus.setTextColor(ThemeManager.current(DetailActivity.this).errColor);
                            Toast.makeText(DetailActivity.this, res.error + " — открываю резервный плеер", Toast.LENGTH_SHORT).show();
                            OnlineFallbackResolver.OnlineSource fb = new OnlineFallbackResolver.OnlineSource();
                            fb.label = "Kodik"; fb.url = targetLink; fb.referer = "https://shikimori.io/";
                            openOnline(fb);
                            return;
                        }
                        WatchHistoryStore.Entry h = new WatchHistoryStore.Entry();
                        h.id = item.getUniqueKey(); h.title = item.title; h.poster = item.poster;
                        h.type = item.isSeriesLike() ? "series" : "movie";
                        h.voice = kt.voiceTitle; h.episodeTitle = finalEpLabel;
                        h.kpId = item.kpId; h.imdbId = item.imdbId; h.tmdbId = item.tmdbId; h.year = item.year;
                        h.sourceType = "kodik"; h.kodikLink = targetLink; h.fileIdx = epIdx;

                        Intent i = new Intent(DetailActivity.this, PlayerActivity.class);
                        i.putExtra("title", item.title + (finalEpLabel.isEmpty() ? "" : " · " + finalEpLabel) + " (" + kt.voiceTitle + ")");
                        i.putExtra("streamUrl", res.streamUrl);
                        i.putExtra("referer", res.referer);
                        i.putExtra("fileIdx", epIdx);
                        i.putExtra("resumeMs", resumeMs);
                        i.putExtra("history", h);
                        i.putExtra("skipSegments", new ArrayList<AdSkipStore.SkipSegment>(res.skipSegments));
                        startActivity(i);
                        overridePendingTransition(R.anim.slide_in_up, R.anim.fade_out_fast);
                    }
                });
            }
        });
    }

    private void startTorrent(final JacRedClient.TorrentItem t, final boolean keepPermanent) {
        final boolean useServer = TorrServerClient.isConfigured(DetailActivity.this) && !keepPermanent;
        if (useServer) {
            executeTorrentPrepare(t, null, keepPermanent, true);
            return;
        }
        // Step 1: Quickly fetch .torrent over HTTPS (or keep magnet) while VPN may still be ON
        detailDots.setVisibility(View.VISIBLE); detailDots.setAnimating(true);
        tvStreamStatus.setText("Загружаем .torrent файл / магнет-ссылку...");
        executor.execute(new Runnable() {
            @Override public void run() {
                final byte[] prefetched = LocalTorrentEngine.fetchTorrentBytesOverHttps(t.magnet, t.torrentUrl);
                final boolean hasFile = prefetched != null && prefetched.length > 200;
                ui.post(new Runnable() {
                    @Override public void run() {
                        detailDots.setAnimating(false); detailDots.setVisibility(View.GONE);
                        if (VpnHelper.shouldWarnDisableVpnForP2P(DetailActivity.this)) {
                            VpnHelper.showDisableVpnForPlaybackDialog(
                                DetailActivity.this,
                                hasFile,
                                new VpnHelper.OnProceedListener() {
                                    @Override public void onProceed() {
                                        executeTorrentPrepare(t, prefetched, keepPermanent, false);
                                    }
                                },
                                new VpnHelper.OnProceedListener() {
                                    @Override public void onProceed() {
                                        showServerKeyDialog(t, keepPermanent);
                                    }
                                });
                        } else {
                            executeTorrentPrepare(t, prefetched, keepPermanent, false);
                        }
                    }
                });
            }
        });
    }

    private void executeTorrentPrepare(
            final JacRedClient.TorrentItem t, final byte[] prefetched, final boolean keepPermanent, final boolean useServer) {
        detailDots.setVisibility(View.VISIBLE); detailDots.setAnimating(true);
        tvStreamStatus.setText(useServer ? "Сервер: подключаем раздачу..." : "P2P: подключаемся к пирам...");
        executor.execute(new Runnable() {
            @Override public void run() {
                final LocalTorrentEngine.PrepareResult res = useServer
                    ? TorrServerClient.prepareOnServer(DetailActivity.this, t.magnet, item.title, item.poster)
                    : LocalTorrentEngine.prepareMagnet(DetailActivity.this, t.magnet, t.torrentUrl, prefetched, item.title, keepPermanent);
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

    private void showServerKeyDialog(final JacRedClient.TorrentItem t, final boolean keepPermanent) {
        final Dialog dlg = StyledModal.createBase(this);
        ThemeManager.Palette p = ThemeManager.current(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) ThemeManager.dp(this, 18);
        root.setPadding(pad, pad, pad, pad);
        root.setBackground(ThemeManager.makeModalBg(this));

        TextView tvT = new TextView(this);
        tvT.setText("Ключ для сервера");
        tvT.setTextSize(17);
        tvT.setTextColor(p.text);
        FontHelper.display(tvT);
        root.addView(tvT);

        TextView tvH = new TextView(this);
        tvH.setText("Введи адрес сервера (TorrServer) и ключ доступа (покупается отдельно).");
        tvH.setTextSize(12);
        tvH.setTextColor(p.textSecondary);
        FontHelper.body(tvH);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = (int) ThemeManager.dp(this, 8);
        hlp.bottomMargin = (int) ThemeManager.dp(this, 12);
        tvH.setLayoutParams(hlp);
        root.addView(tvH);

        int ep = (int) ThemeManager.dp(this, 11);
        final EditText etUrl = new EditText(this);
        etUrl.setHint("http://server:8090");
        etUrl.setText(Config.getTorrServerUrl(this));
        etUrl.setSingleLine(true);
        etUrl.setTextSize(13);
        etUrl.setTextColor(p.text);
        etUrl.setHintTextColor(p.muted);
        etUrl.setBackground(ThemeManager.makeInput(this));
        etUrl.setPadding(ep, ep, ep, ep);
        FontHelper.mono(etUrl);
        root.addView(etUrl);

        final EditText etKey = new EditText(this);
        etKey.setHint("Ключ доступа (логин:пароль)");
        etKey.setText(Config.getTorrServerAuth(this));
        etKey.setSingleLine(true);
        etKey.setTextSize(13);
        etKey.setTextColor(p.text);
        etKey.setHintTextColor(p.muted);
        etKey.setBackground(ThemeManager.makeInput(this));
        etKey.setPadding(ep, ep, ep, ep);
        FontHelper.mono(etKey);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.topMargin = (int) ThemeManager.dp(this, 8);
        klp.bottomMargin = (int) ThemeManager.dp(this, 14);
        etKey.setLayoutParams(klp);
        root.addView(etKey);

        int bp = (int) ThemeManager.dp(this, 12);
        TextView btnSave = new TextView(this);
        btnSave.setText("ПОДКЛЮЧИТЬ И СМОТРЕТЬ");
        btnSave.setTextSize(11f);
        btnSave.setGravity(Gravity.CENTER);
        btnSave.setTextColor(p.primaryBtnText);
        btnSave.setBackground(ThemeManager.makeButton(this, true));
        btnSave.setPadding(bp, bp, bp, bp);
        FontHelper.display(btnSave);
        UiAnim.attachPressScale(btnSave);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String u = etUrl.getText().toString().trim();
                String k = etKey.getText().toString().trim();
                if (!u.startsWith("http://") && !u.startsWith("https://")) {
                    Toast.makeText(DetailActivity.this, "Укажи корректный URL сервера (http://...)", Toast.LENGTH_SHORT).show();
                    return;
                }
                Config.setTorrServerUrl(DetailActivity.this, u);
                Config.setTorrServerAuth(DetailActivity.this, k);
                dlg.dismiss();
                executeTorrentPrepare(t, null, keepPermanent, true);
            }
        });
        root.addView(btnSave);
        StyledModal.showCentered(dlg, root, 440);
    }

    private void confirmVpnAndLaunchTorrent(
            final JacRedClient.TorrentItem t, final String key, final LocalTorrentEngine.TorrentFileEntry f,
            final boolean keepPermanent, final int resumeMs, final int audioIdx) {
        if (key != null && !key.isEmpty() && VpnHelper.shouldWarnDisableVpnForP2P(this)) {
            VpnHelper.showDisableVpnForPlaybackDialog(this, true, new VpnHelper.OnProceedListener() {
                @Override public void onProceed() {
                    launchTorrentFile(t, key, f, keepPermanent, resumeMs, audioIdx);
                }
            }, new VpnHelper.OnProceedListener() {
                @Override public void onProceed() {
                    showServerKeyDialog(t, keepPermanent);
                }
            });
        } else {
            launchTorrentFile(t, key, f, keepPermanent, resumeMs, audioIdx);
        }
    }

    private void launchTorrentFile(JacRedClient.TorrentItem t, String key, LocalTorrentEngine.TorrentFileEntry f, boolean keepPermanent, int resumeMs, int audioIdx) {
        if (key != null && !key.isEmpty()) LocalTorrentEngine.activateFile(key, f.index);
        WatchHistoryStore.Entry h = new WatchHistoryStore.Entry();
        h.id = item.getUniqueKey(); h.title = item.title; h.poster = item.poster;
        h.type = item.isSeriesLike() ? "series" : "movie";
        h.magnet = t.magnet; h.fileIdx = f.index; h.episodeTitle = item.isSeriesLike() ? f.name : "";
        h.voice = t.voice; h.audioTrackIndex = audioIdx;
        h.kpId = item.kpId; h.imdbId = item.imdbId; h.tmdbId = item.tmdbId; h.year = item.year;
        h.sourceType = "torrent";

        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("title", item.title + (item.isSeriesLike() ? " · " + f.name : ""));
        i.putExtra("torrKey", key);
        i.putExtra("fileIdx", f.index);
        i.putExtra("streamUrl", f.streamUrl);
        i.putExtra("keepPermanent", keepPermanent);
        i.putExtra("resumeMs", resumeMs);
        i.putExtra("audioTrackIndex", audioIdx);
        i.putExtra("history", h);
        startActivity(i);
        overridePendingTransition(R.anim.slide_in_up, R.anim.fade_out_fast);
    }

    private void resumeSaved() {
        if (saved == null) return;
        if ("kodik".equals(saved.sourceType) && saved.kodikLink != null && !saved.kodikLink.isEmpty()) {
            KodikClient.KodikTranslation kt = new KodikClient.KodikTranslation();
            kt.link = saved.kodikLink;
            kt.voiceTitle = saved.voice != null && !saved.voice.isEmpty() ? saved.voice : "Kodik";
            playKodik(kt, saved.fileIdx, (int) (saved.currentTime * 1000L));
            return;
        }
        if (saved.magnet == null || saved.magnet.isEmpty()) return;
        final JacRedClient.TorrentItem t = new JacRedClient.TorrentItem();
        t.magnet = saved.magnet; t.voice = saved.voice;
        detailDots.setVisibility(View.VISIBLE); detailDots.setAnimating(true);
        tvStreamStatus.setText("Возобновляем P2P поток...");
        executor.execute(new Runnable() {
            @Override public void run() {
                final LocalTorrentEngine.PrepareResult res = TorrServerClient.isConfigured(DetailActivity.this)
                    ? TorrServerClient.prepareOnServer(DetailActivity.this, saved.magnet, item.title, item.poster)
                    : LocalTorrentEngine.prepareMagnet(DetailActivity.this, saved.magnet, "", item.title, false);
                ui.post(new Runnable() {
                    @Override public void run() {
                        detailDots.setAnimating(false); detailDots.setVisibility(View.GONE);
                        if (!res.ok) { Toast.makeText(DetailActivity.this, res.error, Toast.LENGTH_LONG).show(); return; }
                        LocalTorrentEngine.TorrentFileEntry chosen = res.files.get(0);
                        for (LocalTorrentEngine.TorrentFileEntry f : res.files) {
                            if (f.index == saved.fileIdx) { chosen = f; break; }
                        }
                        confirmVpnAndLaunchTorrent(t, res.key, chosen, false, (int) (saved.currentTime * 1000L), saved.audioTrackIndex);
                    }
                });
            }
        });
    }

    private void openOnline(OnlineFallbackResolver.OnlineSource s) {
        Intent i = new Intent(this, WebPlayerActivity.class);
        i.putExtra("title", item.title + " · " + s.label);
        i.putExtra("url", s.url);
        i.putExtra("referer", s.referer);
        startActivity(i);
        overridePendingTransition(R.anim.slide_in_up, R.anim.fade_out_fast);
    }
}

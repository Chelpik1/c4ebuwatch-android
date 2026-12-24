package fun.c4ebu.watch.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String[][] TABS = new String[][] {
        { "all", "ВСЕ" }, { "movie", "ФИЛЬМЫ" }, { "serial", "СЕРИАЛЫ" },
        { "cartoon", "МУЛЬТЫ" }, { "anime", "АНИМЕ" }, { "turkish", "ТУРКИ" }, { "downloads", "ЗАГРУЗКИ" }
    };
    private static final String[][] SORTS = new String[][] { { "new", "Новые" }, { "popular", "Популярные" }, { "rating", "Рейтинг" } };
    private static final String[][] GENRES = new String[][] {
        { "0", "Все" }, { "28", "Боевик" }, { "35", "Комедия" }, { "18", "Драма" }, { "10749", "Мелодрама" },
        { "878", "Фантастика" }, { "14", "Фэнтези" }, { "53", "Триллер" }, { "27", "Ужасы" }, { "80", "Криминал" }
    };
    private static final String[][] COUNTRIES = new String[][] {
        { "", "Все" }, { "US", "США" }, { "RU", "Россия" }, { "TR", "Турция" }, { "JP", "Япония" }, { "KR", "Корея" }
    };

    private LinearLayout rootLayout, headerBar, tabsContainer, centerLoader;
    private View headerDivider;
    private TextView tvEyebrow, tvBrand, btnSearchToggle, btnTheme, tvCenterStatus;
    private BouncingDotsView centerDots;
    private ListView catalogList;

    private View headerView, footerView;
    private RoundedFrameLayout heroCard, heroPosterFrame;
    private ImageView heroBackdrop, heroPoster;
    private View heroScrim;
    private LinearLayout heroSlideContent, heroDots, continueSection, continueContainer, filterBar;
    private TextView heroBadge, heroMeta, heroTitle, heroDesc, btnHeroWatch, tvContinueTitle;
    private EditText etSearch;
    private TextView btnSearchGo, btnFilters, tvSectionInfo, tvFooterText;
    private BouncingDotsView footerDots;

    private final List<TextView> tabButtons = new ArrayList<TextView>();
    private final List<TitleItem> items = new ArrayList<TitleItem>();
    private final Set<String> loadedKeys = new HashSet<String>();
    private final List<TitleItem> heroItems = new ArrayList<TitleItem>();
    private int heroIndex = 0;
    private String currentTab = "all";
    private String currentSearch = "";
    private final CatalogApi.FilterState filterState = new CatalogApi.FilterState();
    private int currentPage = 1;
    private boolean isLoading = false, hasMore = true;
    private int columns = 2;
    private int lastAnimatedRow = -1;
    private long requestSeq = 0;

    private RowsAdapter rowsAdapter;
    private DownloadsAdapter dlAdapter;
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable heroTick = new Runnable() {
        @Override
        public void run() {
            if (!"downloads".equals(currentTab) && heroItems.size() > 1) {
                heroIndex = (heroIndex + 1) % heroItems.size();
                bindHero(heroItems.get(heroIndex), true);
            }
            ui.postDelayed(this, 3600);
        }
    };

    private final Runnable dlRefreshTick = new Runnable() {
        @Override
        public void run() {
            if ("downloads".equals(currentTab) && dlAdapter != null) {
                for (LocalTorrentEngine.DownloadEntry de : LocalTorrentEngine.getAllDownloads()) {
                    LocalTorrentEngine.refreshStats(de.key);
                }
                dlAdapter.notifyDataSetChanged();
            }
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final ResourceIntegrityChecker.CheckReport resReport = ResourceIntegrityChecker.runOnceIfNeeded(this);
        FontHelper.init(this);
        setContentView(R.layout.activity_main);

        rootLayout = (LinearLayout) findViewById(R.id.rootLayout);
        headerBar = (LinearLayout) findViewById(R.id.headerBar);
        headerDivider = findViewById(R.id.headerDivider);
        tvEyebrow = (TextView) findViewById(R.id.tvEyebrow);
        tvBrand = (TextView) findViewById(R.id.tvBrand);
        btnSearchToggle = (TextView) findViewById(R.id.btnSearchToggle);
        btnTheme = (TextView) findViewById(R.id.btnTheme);
        tabsContainer = (LinearLayout) findViewById(R.id.tabsContainer);
        catalogList = (ListView) findViewById(R.id.catalogList);
        centerLoader = (LinearLayout) findViewById(R.id.centerLoader);
        centerDots = (BouncingDotsView) findViewById(R.id.centerDots);
        tvCenterStatus = (TextView) findViewById(R.id.tvCenterStatus);

        FontHelper.mono(tvEyebrow);
        FontHelper.brand(tvBrand);
        FontHelper.mono(btnTheme);
        FontHelper.body(tvCenterStatus);

        int widthDp = (int) (getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density);
        columns = widthDp >= 900 ? 5 : (widthDp >= 640 ? 4 : (widthDp >= 480 ? 3 : 2));

        buildTabs();
        setupHeaderFooter();

        btnTheme.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showSettingsModal(); } });
        btnSearchToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                catalogList.smoothScrollToPosition(0);
                etSearch.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT);
            }
        });

        applyTheme();
        loadCatalog(true);
        if (savedInstanceState == null) {
            showLaunchSplash();
        }
        if (resReport.ran && !resReport.ok) {
            Toast.makeText(this, "Проверка ресурсов: подключены резервные фолбэки", Toast.LENGTH_LONG).show();
        }
        executor.execute(new Runnable() {
            @Override public void run() {
                ReleaseWatchStore.checkPendingReleases(MainActivity.this);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshContinueShelf();
        ui.removeCallbacks(heroTick);
        ui.postDelayed(heroTick, 3600);
        ui.removeCallbacks(dlRefreshTick);
        ui.postDelayed(dlRefreshTick, 1000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(heroTick);
        ui.removeCallbacks(dlRefreshTick);
    }

    private void buildTabs() {
        tabsContainer.removeAllViews();
        tabButtons.clear();
        int ph = (int) ThemeManager.dp(this, 13);
        int pv = (int) ThemeManager.dp(this, 7);
        int mr = (int) ThemeManager.dp(this, 7);
        for (final String[] t : TABS) {
            final TextView tv = new TextView(this);
            tv.setText(t[1]);
            tv.setTextSize(11);
            tv.setPadding(ph, pv, ph, pv);
            FontHelper.bold(tv);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = mr;
            tv.setLayoutParams(lp);
            tv.setTag(t[0]);
            tv.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { selectTab(t[0]); } });
            tabsContainer.addView(tv);
            tabButtons.add(tv);
        }
    }

    private void setupHeaderFooter() {
        LayoutInflater inf = LayoutInflater.from(this);
        headerView = inf.inflate(R.layout.header_catalog, catalogList, false);
        footerView = inf.inflate(R.layout.footer_loading, catalogList, false);

        heroCard = (RoundedFrameLayout) headerView.findViewById(R.id.heroCard);
        heroCard.setCornerRadiusDp(18f);
        heroPosterFrame = (RoundedFrameLayout) headerView.findViewById(R.id.heroPosterFrame);
        heroPosterFrame.setCornerRadiusDp(12f);
        heroBackdrop = (ImageView) headerView.findViewById(R.id.heroBackdrop);
        heroScrim = headerView.findViewById(R.id.heroScrim);
        heroPoster = (ImageView) headerView.findViewById(R.id.heroPoster);
        heroSlideContent = (LinearLayout) headerView.findViewById(R.id.heroSlideContent);
        heroBadge = (TextView) headerView.findViewById(R.id.heroBadge);
        heroMeta = (TextView) headerView.findViewById(R.id.heroMeta);
        heroTitle = (TextView) headerView.findViewById(R.id.heroTitle);
        heroDesc = (TextView) headerView.findViewById(R.id.heroDesc);
        btnHeroWatch = (TextView) headerView.findViewById(R.id.btnHeroWatch);
        heroDots = (LinearLayout) headerView.findViewById(R.id.heroDots);
        continueSection = (LinearLayout) headerView.findViewById(R.id.continueSection);
        continueContainer = (LinearLayout) headerView.findViewById(R.id.continueContainer);
        tvContinueTitle = (TextView) headerView.findViewById(R.id.tvContinueTitle);
        filterBar = (LinearLayout) headerView.findViewById(R.id.filterBar);
        etSearch = (EditText) headerView.findViewById(R.id.etSearch);
        btnSearchGo = (TextView) headerView.findViewById(R.id.btnSearchGo);
        btnFilters = (TextView) headerView.findViewById(R.id.btnFilters);
        tvSectionInfo = (TextView) headerView.findViewById(R.id.tvSectionInfo);
        footerDots = (BouncingDotsView) footerView.findViewById(R.id.footerDots);
        tvFooterText = (TextView) footerView.findViewById(R.id.tvFooterText);

        FontHelper.mono(heroBadge); FontHelper.mono(heroMeta); FontHelper.display(heroTitle);
        FontHelper.body(heroDesc); FontHelper.bold(btnHeroWatch); FontHelper.mono(tvContinueTitle);
        FontHelper.body(etSearch); FontHelper.bold(btnSearchGo); FontHelper.bold(btnFilters);
        FontHelper.mono(tvSectionInfo); FontHelper.mono(tvFooterText);

        btnHeroWatch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (!heroItems.isEmpty()) openDetail(heroItems.get(heroIndex)); }
        });
        etSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) { triggerSearch(); return true; }
                return false;
            }
        });
        btnSearchGo.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { triggerSearch(); } });
        btnFilters.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showFiltersModal(); } });

        catalogList.addHeaderView(headerView, null, false);
        catalogList.addFooterView(footerView, null, false);
        rowsAdapter = new RowsAdapter();
        dlAdapter = new DownloadsAdapter();
        catalogList.setAdapter(rowsAdapter);

        catalogList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int s) {}
            @Override public void onScroll(AbsListView view, int first, int vis, int total) {
                if (!"downloads".equals(currentTab) && !isLoading && hasMore && total > 2 && first + vis >= total - 3) {
                    loadCatalog(false);
                }
            }
        });
    }

    private void selectTab(String tab) {
        if (tab.equals(currentTab)) return;
        currentTab = tab;
        currentSearch = "";
        etSearch.setText("");
        applyTheme();
        if ("downloads".equals(tab)) {
            heroCard.setVisibility(View.GONE);
            continueSection.setVisibility(View.GONE);
            filterBar.setVisibility(View.GONE);
            footerView.setVisibility(View.GONE);
            tvSectionInfo.setText("ЛОКАЛЬНЫЕ P2P ЗАГРУЗКИ • " + LocalTorrentEngine.getAllDownloads().size());
            catalogList.setAdapter(dlAdapter);
            dlAdapter.notifyDataSetChanged();
        } else {
            heroCard.setVisibility(View.VISIBLE);
            filterBar.setVisibility(View.VISIBLE);
            footerView.setVisibility(View.VISIBLE);
            catalogList.setAdapter(rowsAdapter);
            loadCatalog(true);
        }
    }

    private void triggerSearch() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        currentSearch = etSearch.getText().toString().trim();
        heroCard.setVisibility(currentSearch.isEmpty() ? View.VISIBLE : View.GONE);
        continueSection.setVisibility(currentSearch.isEmpty() ? View.VISIBLE : View.GONE);
        if ("downloads".equals(currentTab)) { currentTab = "all"; filterBar.setVisibility(View.VISIBLE); catalogList.setAdapter(rowsAdapter); applyTheme(); }
        loadCatalog(true);
    }

    private void loadCatalog(final boolean reset) {
        if (isLoading && !reset) return;
        isLoading = true;
        final long seq = ++requestSeq;
        if (reset) {
            currentPage = 1; hasMore = true; lastAnimatedRow = -1;
            items.clear(); loadedKeys.clear(); heroItems.clear(); heroIndex = 0;
            rowsAdapter.notifyDataSetChanged();
            centerLoader.setVisibility(View.VISIBLE);
            centerDots.setAnimating(true);
            footerView.setVisibility(View.GONE);
        } else {
            footerView.setVisibility(View.VISIBLE);
            footerDots.setAnimating(true);
            tvFooterText.setText("Загружаем ещё...");
        }
        final String tab = currentTab, q = currentSearch;
        final int page = currentPage;
        final CatalogApi.FilterState snap = new CatalogApi.FilterState();
        snap.sort = filterState.sort; snap.genreId = filterState.genreId;
        snap.yearFrom = filterState.yearFrom; snap.yearTo = filterState.yearTo;
        snap.minRating = filterState.minRating; snap.country = filterState.country;

        executor.execute(new Runnable() {
            @Override
            public void run() {
                final List<TitleItem> res = !q.isEmpty() ? CatalogApi.search(q, page) : CatalogApi.fetchCatalog(tab, snap, page);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != requestSeq) return;
                        isLoading = false;
                        centerLoader.setVisibility(View.GONE);
                        centerDots.setAnimating(false);
                        int added = 0;
                        for (TitleItem it : res) {
                            if (loadedKeys.add(it.getUniqueKey())) { items.add(it); added++; }
                        }
                        if (reset && q.isEmpty()) {
                            heroItems.clear();
                            for (int i = 0; i < Math.min(6, items.size()); i++) heroItems.add(items.get(i));
                            if (!heroItems.isEmpty()) {
                                heroCard.setVisibility(View.VISIBLE);
                                bindHero(heroItems.get(0), false);
                            } else heroCard.setVisibility(View.GONE);
                        }
                        if (added == 0) {
                            hasMore = false; footerDots.setAnimating(false); footerDots.setVisibility(View.GONE);
                            tvFooterText.setText(items.isEmpty() ? "Ничего не найдено" : "Все тайтлы показаны (" + items.size() + ")");
                        } else {
                            currentPage++; hasMore = true; footerDots.setVisibility(View.VISIBLE); footerDots.setAnimating(true);
                            tvFooterText.setText("Листай вниз для подгрузки...");
                        }
                        footerView.setVisibility(View.VISIBLE);
                        tvSectionInfo.setText(!q.isEmpty() ? ("ПОИСК // " + items.size()) : (tab.toUpperCase(Locale.ROOT) + " // " + items.size() + " ТАЙТЛОВ"));
                        rowsAdapter.notifyDataSetChanged();
                    }
                });
            }
        });
    }

    private void bindHero(TitleItem it, boolean animate) {
        if (it == null) return;
        ThemeManager.Palette p = ThemeManager.current(this);
        if (animate) {
            heroSlideContent.animate().cancel();
            heroSlideContent.setAlpha(0f);
            heroSlideContent.setTranslationX(ThemeManager.dp(this, 24));
            heroSlideContent.animate().alpha(1f).translationX(0f).setDuration(320).setInterpolator(new DecelerateInterpolator(1.6f)).start();
        }
        heroBadge.setText(it.getKindLabel());
        heroMeta.setText((it.year > 0 ? it.year + " • " : "") + (it.rating > 0.1 ? String.format(Locale.US, "★ %.1f", it.rating) : ""));
        heroTitle.setText(it.title);
        heroDesc.setText(it.description.isEmpty() ? "Открой карточку для выбора раздачи или онлайн-источника." : it.description);
        ImageLoader.load(heroBackdrop, null, it.backdrop.isEmpty() ? it.poster : it.backdrop, 720);
        ImageLoader.load(heroPoster, null, it.poster, 280);

        heroDots.removeAllViews();
        int sz = (int) ThemeManager.dp(this, 6);
        int aw = (int) ThemeManager.dp(this, 18);
        for (int i = 0; i < heroItems.size(); i++) {
            final int idx = i;
            View dot = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(i == heroIndex ? aw : sz, sz);
            lp.rightMargin = (int) ThemeManager.dp(this, 5);
            dot.setLayoutParams(lp);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(sz);
            gd.setColor(i == heroIndex ? p.accent : p.muted);
            dot.setBackground(gd);
            dot.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { heroIndex = idx; bindHero(heroItems.get(idx), true); } });
            heroDots.addView(dot);
        }
    }

    private void refreshContinueShelf() {
        if (continueSection == null) return;
        if ("downloads".equals(currentTab) || !currentSearch.isEmpty()) { continueSection.setVisibility(View.GONE); return; }
        List<WatchHistoryStore.Entry> list = WatchHistoryStore.getAll(this);
        if (list.isEmpty()) { continueSection.setVisibility(View.GONE); return; }
        continueSection.setVisibility(View.VISIBLE);
        continueContainer.removeAllViews();
        ThemeManager.Palette p = ThemeManager.current(this);
        int pad = (int) ThemeManager.dp(this, 10);
        int cw = (int) ThemeManager.dp(this, 210);
        for (final WatchHistoryStore.Entry h : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setPadding(pad, pad, pad, pad);
            card.setBackground(ThemeManager.makeCard(this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cw, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) ThemeManager.dp(this, 10);
            card.setLayoutParams(lp);

            RoundedFrameLayout pf = new RoundedFrameLayout(this);
            pf.setCornerRadiusDp(8f);
            LinearLayout.LayoutParams pflp = new LinearLayout.LayoutParams((int) ThemeManager.dp(this, 52), (int) ThemeManager.dp(this, 76));
            pflp.rightMargin = (int) ThemeManager.dp(this, 10);
            pf.setLayoutParams(pflp);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            pf.addView(iv);
            ImageLoader.load(iv, null, h.poster, 140);
            card.addView(pf);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView tt = new TextView(this);
            tt.setText(h.title); tt.setTextSize(12); tt.setMaxLines(2); tt.setTextColor(p.text); FontHelper.bold(tt);
            info.addView(tt);
            TextView ts = new TextView(this);
            ts.setText((h.episodeTitle.isEmpty() ? "" : h.episodeTitle + " • ") + h.getRemaining());
            ts.setTextSize(10); ts.setTextColor(p.muted); FontHelper.mono(ts);
            info.addView(ts);
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(100); pb.setProgress(h.getPercent());
            LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) ThemeManager.dp(this, 5));
            pblp.topMargin = (int) ThemeManager.dp(this, 6);
            pb.setLayoutParams(pblp);
            info.addView(pb);
            card.addView(info);

            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    TitleItem t = new TitleItem();
                    t.title = h.title; t.poster = h.poster; t.kpId = h.kpId; t.imdbId = h.imdbId;
                    t.tmdbId = h.tmdbId; t.year = h.year; t.kind = "series".equals(h.type) ? "serial" : "movie";
                    openDetail(t);
                }
            });
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    WatchHistoryStore.remove(MainActivity.this, h.id);
                    refreshContinueShelf();
                    Toast.makeText(MainActivity.this, "Убрано из «Продолжить просмотр»", Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
            continueContainer.addView(card);
        }
    }

    private void applyTheme() {
        ThemeManager.Palette p = ThemeManager.current(this);
        rootLayout.setBackgroundColor(p.bg);
        headerBar.setBackgroundColor(p.headerBg);
        headerDivider.setBackgroundColor(p.border);
        tvEyebrow.setTextColor(p.accent);
        tvBrand.setText(ThemeManager.makeBrandSpannable(this));
        btnSearchToggle.setBackground(ThemeManager.makePill(this, false));
        btnSearchToggle.setTextColor(p.text);
        btnTheme.setBackground(ThemeManager.makePill(this, false));
        btnTheme.setTextColor(p.text);
        tvCenterStatus.setTextColor(p.muted);
        centerDots.setDotColor(p.accent);
        footerDots.setDotColor(p.accent);
        tvFooterText.setTextColor(p.muted);
        for (TextView tv : tabButtons) {
            boolean sel = currentTab.equals(tv.getTag());
            tv.setBackground(ThemeManager.makePill(this, sel));
            tv.setTextColor(sel ? p.accentText : p.text);
        }
        heroCard.setBackgroundColor(p.surface);
        heroScrim.setBackground(ThemeManager.makeHeroScrim(this));
        heroBadge.setBackground(ThemeManager.makeBadge(this, true));
        heroBadge.setTextColor(p.accentText);
        heroMeta.setTextColor(p.accent);
        heroTitle.setTextColor(p.text);
        heroDesc.setTextColor(p.textSecondary);
        btnHeroWatch.setBackground(ThemeManager.makeButton(this, true));
        btnHeroWatch.setTextColor(p.primaryBtnText);
        tvContinueTitle.setTextColor(p.accent);
        etSearch.setBackground(ThemeManager.makeInput(this));
        etSearch.setTextColor(p.text);
        etSearch.setHintTextColor(p.muted);
        btnSearchGo.setBackground(ThemeManager.makeButton(this, true));
        btnSearchGo.setTextColor(p.primaryBtnText);
        btnFilters.setBackground(ThemeManager.makeButton(this, filterState.activeCount() > 0));
        btnFilters.setTextColor(filterState.activeCount() > 0 ? p.primaryBtnText : p.text);
        tvSectionInfo.setTextColor(p.muted);
        refreshContinueShelf();
        if (rowsAdapter != null) rowsAdapter.notifyDataSetChanged();
        if (dlAdapter != null) dlAdapter.notifyDataSetChanged();
    }

    private void showLaunchSplash() {
        try {
            final ViewGroup decor = (ViewGroup) getWindow().getDecorView();
            final ThemeManager.Palette p = ThemeManager.current(this);
            final LinearLayout splash = new LinearLayout(this);
            splash.setOrientation(LinearLayout.VERTICAL);
            splash.setGravity(Gravity.CENTER);
            splash.setBackgroundColor(p.bg);
            splash.setClickable(true);
            splash.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            final TextView logo = new TextView(this);
            logo.setText(ThemeManager.makeBrandSpannable(this));
            logo.setTextSize(34);
            logo.setAlpha(0f);
            logo.setScaleX(0.82f);
            logo.setScaleY(0.82f);
            FontHelper.brand(logo);
            splash.addView(logo);

            final TextView sub = new TextView(this);
            sub.setText("KODIK • P2P • БЕЗ ЛИМИТОВ");
            sub.setTextSize(10.5f);
            sub.setLetterSpacing(0.18f);
            sub.setTextColor(p.muted);
            sub.setAlpha(0f);
            sub.setTranslationY(ThemeManager.dp(this, 10));
            FontHelper.mono(sub);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = (int) ThemeManager.dp(this, 10);
            sub.setLayoutParams(slp);
            splash.addView(sub);

            final BouncingDotsView dots = new BouncingDotsView(this);
            dots.setDotColor(p.accent);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                (int) ThemeManager.dp(this, 60), (int) ThemeManager.dp(this, 18));
            dlp.topMargin = (int) ThemeManager.dp(this, 22);
            dots.setLayoutParams(dlp);
            dots.setAnimating(true);
            splash.addView(dots);

            decor.addView(splash);

            logo.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(420)
                .setInterpolator(new OvershootInterpolator(1.4f))
                .start();
            sub.animate().alpha(1f).translationY(0f)
                .setStartDelay(160)
                .setDuration(320)
                .setInterpolator(new DecelerateInterpolator())
                .start();

            ui.postDelayed(new Runnable() {
                @Override public void run() {
                    splash.animate().alpha(0f).scaleX(1.04f).scaleY(1.04f)
                        .setDuration(280)
                        .withEndAction(new Runnable() {
                            @Override public void run() {
                                dots.setAnimating(false);
                                decor.removeView(splash);
                            }
                        }).start();
                }
            }, 950);
        } catch (Throwable ignored) {}
    }

    private void showSettingsModal() {
        final int n = ThemeManager.THEMES.length;
        String[] opts = new String[n + 4];
        int[] sw = new int[n + 4];
        for (int i = 0; i < n; i++) { opts[i] = ThemeManager.THEMES[i].name; sw[i] = ThemeManager.THEMES[i].accent; }
        boolean allow4k = Config.isAllow4kHevc(this);
        boolean autoSkip = AdSkipStore.isAutoSkipEnabled(this);
        opts[n] = "Показывать 4K / HEVC: " + (allow4k ? "ВКЛ" : "ВЫКЛ");
        sw[n] = allow4k ? 0xFF34D399 : 0xFF64748B;
        opts[n + 1] = "Автоскип меток рекламы: " + (autoSkip ? "ВКЛ" : "ВЫКЛ");
        sw[n + 1] = autoSkip ? 0xFF34D399 : 0xFF64748B;
        opts[n + 2] = "Анонсы и новости (КП + Shikimori)";
        sw[n + 2] = 0xFF818CF8;
        opts[n + 3] = "Проверить зеркала (пинг)";
        sw[n + 3] = 0xFFF59E0B;

        StyledModal.showChoice(this, "Оформление и функции", opts, ThemeManager.getIndex(this), sw,
            new StyledModal.OnPickListener() {
                @Override public void onPick(int idx) {
                    if (idx == n) {
                        Config.setAllow4kHevc(MainActivity.this, !Config.isAllow4kHevc(MainActivity.this));
                        Toast.makeText(MainActivity.this, "Сохранено", Toast.LENGTH_SHORT).show();
                    } else if (idx == n + 1) {
                        boolean next = !AdSkipStore.isAutoSkipEnabled(MainActivity.this);
                        AdSkipStore.setAutoSkipEnabled(MainActivity.this, next);
                        Toast.makeText(MainActivity.this, next ? "Автоскип включён" : "Автоскип выключен", Toast.LENGTH_SHORT).show();
                    } else if (idx == n + 2) {
                        showNewsModal();
                    } else if (idx == n + 3) {
                        Toast.makeText(MainActivity.this, "Проверяем зеркала...", Toast.LENGTH_SHORT).show();
                        executor.execute(new Runnable() {
                            @Override public void run() {
                                final String report = DirectTrackerClient.pingMirrors();
                                ui.post(new Runnable() {
                                    @Override public void run() {
                                        showSimpleInfoDialog("Пинг зеркал", report);
                                    }
                                });
                            }
                        });
                    } else {
                        ThemeManager.setIndex(MainActivity.this, idx);
                        applyTheme();
                    }
                }
            });
    }

    private void showSimpleInfoDialog(String title, String body) {
        final Dialog dlg = StyledModal.createBase(this);
        ThemeManager.Palette p = ThemeManager.current(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) ThemeManager.dp(this, 18);
        root.setPadding(pad, pad, pad, pad);
        root.setBackground(ThemeManager.makeModalBg(this));

        TextView tvT = new TextView(this);
        tvT.setText(title); tvT.setTextSize(17); tvT.setTextColor(p.text); FontHelper.display(tvT);
        root.addView(tvT);

        TextView tvB = new TextView(this);
        tvB.setText(body); tvB.setTextSize(12.5f); tvB.setTextColor(p.textSecondary);
        tvB.setLineSpacing(ThemeManager.dp(this, 4), 1f);
        FontHelper.mono(tvB);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = (int) ThemeManager.dp(this, 12);
        blp.bottomMargin = (int) ThemeManager.dp(this, 14);
        tvB.setLayoutParams(blp);
        root.addView(tvB);

        TextView btnOk = new TextView(this);
        btnOk.setText("ГОТОВО"); btnOk.setTextSize(12); btnOk.setGravity(Gravity.CENTER);
        btnOk.setTextColor(p.primaryBtnText); btnOk.setBackground(ThemeManager.makeButton(this, true));
        int bp = (int) ThemeManager.dp(this, 10);
        btnOk.setPadding(bp, bp, bp, bp); FontHelper.bold(btnOk);
        btnOk.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { dlg.dismiss(); } });
        root.addView(btnOk);

        StyledModal.showCentered(dlg, root, 420);
    }

    private void showNewsModal() {
        final Dialog dlg = StyledModal.createBase(this);
        final ThemeManager.Palette p = ThemeManager.current(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) ThemeManager.dp(this, 18);
        root.setPadding(pad, pad, pad, pad);
        root.setBackground(ThemeManager.makeModalBg(this));

        TextView tvT = new TextView(this);
        tvT.setText("Анонсы и новости"); tvT.setTextSize(17); tvT.setTextColor(p.text); FontHelper.display(tvT);
        root.addView(tvT);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int) (getResources().getDisplayMetrics().heightPixels * 0.56f)));
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        TextView loading = new TextView(this);
        loading.setText("Загружаем премьеры Кинопоиска и новости Shikimori...");
        loading.setTextColor(p.muted); loading.setTextSize(12); FontHelper.body(loading);
        loading.setPadding(0, (int) ThemeManager.dp(this, 12), 0, 0);
        list.addView(loading);
        sv.addView(list);
        root.addView(sv);

        StyledModal.showCentered(dlg, root, 480);

        executor.execute(new Runnable() {
            @Override public void run() {
                final List<NewsFeedClient.NewsItem> news = NewsFeedClient.fetchAll();
                ui.post(new Runnable() {
                    @Override public void run() {
                        list.removeAllViews();
                        if (news.isEmpty()) {
                            TextView em = new TextView(MainActivity.this);
                            em.setText("Не удалось загрузить ленту. Попробуй позже.");
                            em.setTextColor(p.muted); em.setTextSize(12); FontHelper.body(em);
                            list.addView(em);
                            return;
                        }
                        int cp = (int) ThemeManager.dp(MainActivity.this, 11);
                        for (final NewsFeedClient.NewsItem n : news) {
                            LinearLayout card = new LinearLayout(MainActivity.this);
                            card.setOrientation(LinearLayout.VERTICAL);
                            card.setPadding(cp, cp, cp, cp);
                            card.setBackground(ThemeManager.makeCard(MainActivity.this));
                            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            clp.topMargin = (int) ThemeManager.dp(MainActivity.this, 8);
                            card.setLayoutParams(clp);

                            TextView b = new TextView(MainActivity.this);
                            b.setText(n.badge + (n.date.isEmpty() ? "" : " • " + n.date));
                            b.setTextSize(9.5f); b.setTextColor(p.accent); FontHelper.mono(b);
                            card.addView(b);

                            TextView nt = new TextView(MainActivity.this);
                            nt.setText(n.title); nt.setTextSize(13); nt.setTextColor(p.text); FontHelper.bold(nt);
                            card.addView(nt);

                            if (!n.subtitle.isEmpty()) {
                                TextView ns = new TextView(MainActivity.this);
                                ns.setText(n.subtitle); ns.setTextSize(11.5f); ns.setTextColor(p.textSecondary); FontHelper.body(ns);
                                card.addView(ns);
                            }

                            if (!n.kpId.isEmpty()) {
                                card.setOnClickListener(new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        dlg.dismiss();
                                        Intent i = new Intent(MainActivity.this, DetailActivity.class);
                                        i.putExtra("item", NewsFeedClient.toTitleItem(n));
                                        startActivity(i);
                                    }
                                });
                            }
                            list.addView(card);
                        }
                    }
                });
            }
        });
    }

    private void showFiltersModal() {
        final Dialog dlg = StyledModal.createBase(this);
        final ThemeManager.Palette p = ThemeManager.current(this);
        final CatalogApi.FilterState d = new CatalogApi.FilterState();
        d.sort = filterState.sort; d.genreId = filterState.genreId; d.country = filterState.country;
        d.yearFrom = filterState.yearFrom; d.yearTo = filterState.yearTo; d.minRating = filterState.minRating;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) ThemeManager.dp(this, 18);
        root.setPadding(pad, pad, pad, pad);
        root.setBackground(ThemeManager.makeModalBg(this));
        TextView title = new TextView(this);
        title.setText("Фильтры и сортировка"); title.setTextSize(17); title.setTextColor(p.text); FontHelper.display(title);
        root.addView(title);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (getResources().getDisplayMetrics().heightPixels * 0.48f)));
        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);
        root.addView(sv);

        final Runnable[] rb = new Runnable[1];
        rb[0] = new Runnable() {
            @Override public void run() {
                body.removeAllViews();
                addLbl(body, "СОРТИРОВКА");
                LinearLayout sr = addRow(body);
                for (final String[] s : SORTS) addChip(sr, s[1], s[0].equals(d.sort), new View.OnClickListener() { @Override public void onClick(View v) { d.sort = s[0]; rb[0].run(); } });
                addLbl(body, "ЖАНР");
                LinearLayout gr = addRow(body);
                for (final String[] g : GENRES) { final int gid = Integer.parseInt(g[0]); addChip(gr, g[1], d.genreId == gid, new View.OnClickListener() { @Override public void onClick(View v) { d.genreId = gid; rb[0].run(); } }); }
                addLbl(body, "ГОД");
                int cy = Calendar.getInstance().get(Calendar.YEAR);
                LinearLayout yr = addRow(body);
                int[][] ys = new int[][] { {0,0},{2024,cy},{2020,2023},{2010,2019},{2000,2009} };
                String[] yl = new String[] { "Все","2024+","2020–23","2010–19","2000–09" };
                for (int i = 0; i < ys.length; i++) {
                    final int yf = ys[i][0], yt = ys[i][1];
                    addChip(yr, yl[i], d.yearFrom == yf && d.yearTo == yt, new View.OnClickListener() { @Override public void onClick(View v) { d.yearFrom = yf; d.yearTo = yt; rb[0].run(); } });
                }
                addLbl(body, "СТРАНА");
                LinearLayout cr = addRow(body);
                for (final String[] c : COUNTRIES) addChip(cr, c[1], c[0].equals(d.country), new View.OnClickListener() { @Override public void onClick(View v) { d.country = c[0]; rb[0].run(); } });
            }
        };
        rb[0].run();

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.RIGHT);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = (int) ThemeManager.dp(this, 12);
        acts.setLayoutParams(alp);
        TextView bReset = new TextView(this);
        bReset.setText("СБРОСИТЬ"); bReset.setTextSize(12); FontHelper.bold(bReset);
        int bp = (int) ThemeManager.dp(this, 12);
        bReset.setPadding(bp + 4, bp, bp + 4, bp); bReset.setBackground(ThemeManager.makeButton(this, false)); bReset.setTextColor(p.text);
        bReset.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.reset(); rb[0].run(); } });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.rightMargin = (int) ThemeManager.dp(this, 8);
        bReset.setLayoutParams(rlp);
        acts.addView(bReset);

        TextView bApply = new TextView(this);
        bApply.setText("ПРИМЕНИТЬ"); bApply.setTextSize(12); FontHelper.bold(bApply);
        bApply.setPadding(bp + 8, bp, bp + 8, bp); bApply.setBackground(ThemeManager.makeButton(this, true)); bApply.setTextColor(p.primaryBtnText);
        bApply.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                filterState.sort = d.sort; filterState.genreId = d.genreId; filterState.country = d.country;
                filterState.yearFrom = d.yearFrom; filterState.yearTo = d.yearTo; filterState.minRating = d.minRating;
                dlg.dismiss(); applyTheme(); loadCatalog(true);
            }
        });
        acts.addView(bApply);
        root.addView(acts);
        StyledModal.showCentered(dlg, root, 520);
    }

    private void addLbl(LinearLayout p, String t) {
        TextView tv = new TextView(this); tv.setText(t); tv.setTextSize(10); tv.setTextColor(ThemeManager.current(this).muted); FontHelper.mono(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) ThemeManager.dp(this, 10); lp.bottomMargin = (int) ThemeManager.dp(this, 5); tv.setLayoutParams(lp);
        p.addView(tv);
    }

    private LinearLayout addRow(LinearLayout p) {
        HorizontalScrollView hsv = new HorizontalScrollView(this); hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); hsv.addView(r); p.addView(hsv); return r;
    }

    private void addChip(LinearLayout r, String lbl, boolean sel, View.OnClickListener c) {
        ThemeManager.Palette p = ThemeManager.current(this);
        TextView tv = new TextView(this); tv.setText(lbl); tv.setTextSize(12); FontHelper.bold(tv);
        tv.setPadding((int) ThemeManager.dp(this, 12), (int) ThemeManager.dp(this, 7), (int) ThemeManager.dp(this, 12), (int) ThemeManager.dp(this, 7));
        tv.setBackground(ThemeManager.makePill(this, sel)); tv.setTextColor(sel ? p.accentText : p.text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) ThemeManager.dp(this, 6); tv.setLayoutParams(lp); tv.setOnClickListener(c); r.addView(tv);
    }

    private void openDetail(TitleItem item) {
        Intent i = new Intent(this, DetailActivity.class);
        i.putExtra("item", item);
        startActivity(i);
        overridePendingTransition(R.anim.slide_in_up, R.anim.fade_out_fast);
    }

    private class RowsAdapter extends BaseAdapter {
        @Override public int getCount() { return (items.size() + columns - 1) / columns; }
        @Override public Object getItem(int pos) { return pos; }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int rowPos, View cv, ViewGroup parent) {
            LinearLayout row;
            if (cv instanceof LinearLayout && ((LinearLayout) cv).getChildCount() == columns) {
                row = (LinearLayout) cv;
            } else {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                int ph = (int) ThemeManager.dp(MainActivity.this, 10);
                row.setPadding(ph, 0, ph, 0);
                LayoutInflater inf = LayoutInflater.from(MainActivity.this);
                for (int c = 0; c < columns; c++) row.addView(inf.inflate(R.layout.item_card, row, false));
            }
            ThemeManager.Palette p = ThemeManager.current(MainActivity.this);
            for (int c = 0; c < columns; c++) {
                final View card = row.getChildAt(c);
                int idx = rowPos * columns + c;
                if (idx >= items.size()) { card.setVisibility(View.INVISIBLE); continue; }
                final TitleItem it = items.get(idx);
                card.setVisibility(View.VISIBLE);
                card.setBackground(ThemeManager.makeCard(MainActivity.this));
                ImageView iv = (ImageView) card.findViewById(R.id.ivPoster);
                TextView fb = (TextView) card.findViewById(R.id.tvPosterFallback);
                TextView tr = (TextView) card.findViewById(R.id.tvRating);
                TextView ty = (TextView) card.findViewById(R.id.tvTypeBadge);
                TextView tt = (TextView) card.findViewById(R.id.tvTitle);
                TextView ts = (TextView) card.findViewById(R.id.tvSub);
                FontHelper.bold(tt); FontHelper.mono(ts); FontHelper.mono(tr); FontHelper.mono(ty);
                fb.setText(it.title); fb.setTextColor(p.muted);
                tt.setText(it.title); tt.setTextColor(p.text);
                ts.setText((it.year > 0 ? it.year + " • " : "") + it.getKindLabel()); ts.setTextColor(p.muted);
                if (it.rating > 0.1) {
                    tr.setVisibility(View.VISIBLE);
                    tr.setText(String.format(Locale.US, "★ %.1f", it.rating));
                    tr.setBackground(ThemeManager.makeBadge(MainActivity.this, false));
                    tr.setTextColor(it.rating >= 7.0 ? p.okColor : p.badgeText);
                } else tr.setVisibility(View.GONE);
                ty.setText(it.getKindLabel());
                ty.setBackground(ThemeManager.makeBadge(MainActivity.this, true));
                ty.setTextColor(p.accentText);
                ImageLoader.load(iv, fb, it.poster, 340);

                card.setOnTouchListener(new View.OnTouchListener() {
                    @Override public boolean onTouch(View v, MotionEvent e) {
                        if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                        else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                            v.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(new OvershootInterpolator(1.2f)).start();
                        return false;
                    }
                });
                card.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openDetail(it); } });
            }
            if (rowPos > lastAnimatedRow) {
                lastAnimatedRow = rowPos;
                row.setAlpha(0f);
                row.setTranslationY(ThemeManager.dp(MainActivity.this, 18));
                row.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
            }
            return row;
        }
    }

    private class DownloadsAdapter extends BaseAdapter {
        @Override public int getCount() { return LocalTorrentEngine.getAllDownloads().size(); }
        @Override public Object getItem(int pos) { return LocalTorrentEngine.getAllDownloads().get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            if (cv == null) cv = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_download, parent, false);
            ThemeManager.Palette p = ThemeManager.current(MainActivity.this);
            final LocalTorrentEngine.DownloadEntry d = LocalTorrentEngine.getAllDownloads().get(pos);
            cv.findViewById(R.id.dlRowRoot).setBackground(ThemeManager.makeCard(MainActivity.this));
            TextView tt = (TextView) cv.findViewById(R.id.tvDlTitle);
            TextView ts = (TextView) cv.findViewById(R.id.tvDlStatus);
            ProgressBar pb = (ProgressBar) cv.findViewById(R.id.pbDl);
            TextView bPlay = (TextView) cv.findViewById(R.id.btnDlPlay);
            TextView bPause = (TextView) cv.findViewById(R.id.btnDlPause);
            TextView bDel = (TextView) cv.findViewById(R.id.btnDlDelete);
            FontHelper.bold(tt); FontHelper.mono(ts); FontHelper.bold(bPlay); FontHelper.bold(bPause); FontHelper.bold(bDel);
            tt.setText(d.title); tt.setTextColor(p.text);
            ts.setText(d.status); ts.setTextColor(d.progress >= 100 ? p.okColor : p.muted);
            pb.setProgress(d.progress);
            bPlay.setBackground(ThemeManager.makeButton(MainActivity.this, true)); bPlay.setTextColor(p.primaryBtnText);
            bPause.setBackground(ThemeManager.makeButton(MainActivity.this, false)); bPause.setTextColor(p.text);
            bPause.setText(d.paused ? "ПРОДОЛЖИТЬ" : "ПАУЗА");
            bDel.setBackground(ThemeManager.makeButton(MainActivity.this, false)); bDel.setTextColor(p.errColor);
            bPlay.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                    i.putExtra("title", d.title);
                    i.putExtra("torrKey", d.key);
                    i.putExtra("fileIdx", d.selectedFileIdx);
                    i.putExtra("keepPermanent", true);
                    startActivity(i);
                }
            });
            bPause.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { LocalTorrentEngine.togglePause(d.key); notifyDataSetChanged(); } });
            bDel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { LocalTorrentEngine.removeDownload(d.key, true); notifyDataSetChanged(); } });
            return cv;
        }
    }
}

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
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String[][] TABS = new String[][] {
        { "all", "ВСЕ" },
        { "movie", "ФИЛЬМЫ" },
        { "serial", "СЕРИАЛЫ" },
        { "cartoon", "МУЛЬТЫ" },
        { "anime", "АНИМЕ" },
        { "downloads", "ЗАГРУЗКИ" }
    };

    private static final String[][] SORTS = new String[][] {
        { "new", "Новые" },
        { "popular", "Популярные" },
        { "rating", "Рейтинг" }
    };

    private static final String[][] GENRES = new String[][] {
        { "0", "Все" },
        { "28", "Боевик" },
        { "12", "Приключения" },
        { "35", "Комедия" },
        { "18", "Драма" },
        { "10749", "Мелодрама" },
        { "878", "Фантастика" },
        { "14", "Фэнтези" },
        { "53", "Триллер" },
        { "27", "Ужасы" },
        { "80", "Криминал" },
        { "9648", "Детектив" },
        { "16", "Анимация" },
        { "10751", "Семейный" },
        { "10752", "Военный" },
        { "36", "История" },
        { "99", "Документальный" },
        { "10402", "Музыка" }
    };

    private static final String[][] COUNTRIES = new String[][] {
        { "", "Все" },
        { "US", "США" },
        { "RU", "Россия" },
        { "GB", "Великобритания" },
        { "FR", "Франция" },
        { "DE", "Германия" },
        { "JP", "Япония" },
        { "KR", "Корея" },
        { "ES", "Испания" },
        { "IT", "Италия" },
        { "CA", "Канада" },
        { "AU", "Австралия" },
        { "CN", "Китай" },
        { "IN", "Индия" },
        { "SE", "Швеция" },
        { "DK", "Дания" },
        { "PL", "Польша" },
        { "TR", "Турция" }
    };

    private static final String NAV_HOME = "home";
    private static final String NAV_ANNOUNCE = "announce";
    private static final String NAV_NEWS = "news";
    private static final String NAV_SETTINGS = "settings";

    private LinearLayout rootLayout, headerBar, tabsContainer, centerLoader, bottomNavBar;
    private HorizontalScrollView tabsScroll;
    private View headerDivider, bottomNavDivider;
    private TextView tvEyebrow, tvBrand, btnTheme, tvCenterStatus;
    private BouncingDotsView centerDots;
    private FrameLayout homeContainer;
    private ListView catalogList;

    private ScrollView announceScroll, newsScroll, settingsScroll;
    private LinearLayout announceList, newsList, settingsList;
    private LinearLayout navHome, navAnnounce, navNews, navSettings;
    private ImageView ivNavHome, ivNavAnnounce, ivNavNews, ivNavSettings;
    private TextView tvNavHome, tvNavAnnounce, tvNavNews, tvNavSettings;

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
    private String currentNav = NAV_HOME;
    private String currentTab = "all";
    private String currentSearch = "";
    private final CatalogApi.FilterState filterState = new CatalogApi.FilterState();
    private int currentPage = 1;
    private boolean isLoading = false, hasMore = true;
    private int columns = 2;
    private int lastAnimatedRow = -1;
    private long requestSeq = 0;

    private boolean announceLoaded = false;
    private boolean newsLoaded = false;
    private List<NewsFeedClient.NewsItem> cachedAnnouncements = new ArrayList<NewsFeedClient.NewsItem>();
    private List<NewsFeedClient.NewsItem> cachedNews = new ArrayList<NewsFeedClient.NewsItem>();
    private VpnHelper.IpRegion lastIpRegion = null;

    private RowsAdapter rowsAdapter;
    private DownloadsAdapter dlAdapter;
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable heroTick = new Runnable() {
        @Override
        public void run() {
            if (NAV_HOME.equals(currentNav) && !"downloads".equals(currentTab) && heroItems.size() > 1) {
                heroIndex = (heroIndex + 1) % heroItems.size();
                bindHero(heroItems.get(heroIndex), true);
            }
            ui.postDelayed(this, 3800);
        }
    };

    private final Runnable dlRefreshTick = new Runnable() {
        @Override
        public void run() {
            if (NAV_HOME.equals(currentNav) && "downloads".equals(currentTab) && dlAdapter != null) {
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
        tabsScroll = (HorizontalScrollView) findViewById(R.id.tabsScroll);
        headerDivider = findViewById(R.id.headerDivider);
        bottomNavDivider = findViewById(R.id.bottomNavDivider);
        bottomNavBar = (LinearLayout) findViewById(R.id.bottomNavBar);
        tvEyebrow = (TextView) findViewById(R.id.tvEyebrow);
        tvBrand = (TextView) findViewById(R.id.tvBrand);
        btnTheme = (TextView) findViewById(R.id.btnTheme);
        tabsContainer = (LinearLayout) findViewById(R.id.tabsContainer);
        homeContainer = (FrameLayout) findViewById(R.id.homeContainer);
        catalogList = (ListView) findViewById(R.id.catalogList);
        centerLoader = (LinearLayout) findViewById(R.id.centerLoader);
        centerDots = (BouncingDotsView) findViewById(R.id.centerDots);
        tvCenterStatus = (TextView) findViewById(R.id.tvCenterStatus);

        announceScroll = (ScrollView) findViewById(R.id.announceScroll);
        announceList = (LinearLayout) findViewById(R.id.announceList);
        newsScroll = (ScrollView) findViewById(R.id.newsScroll);
        newsList = (LinearLayout) findViewById(R.id.newsList);
        settingsScroll = (ScrollView) findViewById(R.id.settingsScroll);
        settingsList = (LinearLayout) findViewById(R.id.settingsList);

        navHome = (LinearLayout) findViewById(R.id.navHome);
        navAnnounce = (LinearLayout) findViewById(R.id.navAnnounce);
        navNews = (LinearLayout) findViewById(R.id.navNews);
        navSettings = (LinearLayout) findViewById(R.id.navSettings);
        ivNavHome = (ImageView) findViewById(R.id.ivNavHome);
        ivNavAnnounce = (ImageView) findViewById(R.id.ivNavAnnounce);
        ivNavNews = (ImageView) findViewById(R.id.ivNavNews);
        ivNavSettings = (ImageView) findViewById(R.id.ivNavSettings);
        tvNavHome = (TextView) findViewById(R.id.tvNavHome);
        tvNavAnnounce = (TextView) findViewById(R.id.tvNavAnnounce);
        tvNavNews = (TextView) findViewById(R.id.tvNavNews);
        tvNavSettings = (TextView) findViewById(R.id.tvNavSettings);

        FontHelper.mono(tvEyebrow);
        FontHelper.brand(tvBrand);
        FontHelper.display(btnTheme);
        FontHelper.body(tvCenterStatus);
        FontHelper.bold(tvNavHome);
        FontHelper.bold(tvNavAnnounce);
        FontHelper.bold(tvNavNews);
        FontHelper.bold(tvNavSettings);

        int widthDp = (int) (getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density);
        columns = widthDp >= 900 ? 5 : (widthDp >= 640 ? 4 : (widthDp >= 480 ? 3 : 2));

        buildTabs();
        setupHeaderFooter();
        setupBottomNav();

        UiAnim.attachPressScale(btnTheme);
        btnTheme.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showQuickThemeModal(); }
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
                LocalTorrentEngine.ensureStarted();
                lastIpRegion = VpnHelper.checkIpRegion(MainActivity.this, false);
                ReleaseWatchStore.checkPendingReleases(MainActivity.this);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshContinueShelf();
        if (NAV_SETTINGS.equals(currentNav)) renderSettingsScreen();
        ui.removeCallbacks(heroTick);
        ui.postDelayed(heroTick, 3800);
        ui.removeCallbacks(dlRefreshTick);
        ui.postDelayed(dlRefreshTick, 1000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(heroTick);
        ui.removeCallbacks(dlRefreshTick);
    }

    private void setupBottomNav() {
        UiAnim.attachPressScale(navHome);
        UiAnim.attachPressScale(navAnnounce);
        UiAnim.attachPressScale(navNews);
        UiAnim.attachPressScale(navSettings);

        navHome.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchBottomNav(NAV_HOME); }
        });
        navAnnounce.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchBottomNav(NAV_ANNOUNCE); }
        });
        navNews.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchBottomNav(NAV_NEWS); }
        });
        navSettings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchBottomNav(NAV_SETTINGS); }
        });
    }

    private void switchBottomNav(String nav) {
        if (nav.equals(currentNav)) return;
        currentNav = nav;
        tabsScroll.setVisibility(NAV_HOME.equals(nav) ? View.VISIBLE : View.GONE);
        updateBottomNavStyles();

        if (NAV_HOME.equals(nav)) {
            UiAnim.crossfadeShow(homeContainer, announceScroll, newsScroll, settingsScroll);
        } else if (NAV_ANNOUNCE.equals(nav)) {
            UiAnim.crossfadeShow(announceScroll, homeContainer, newsScroll, settingsScroll);
            if (!announceLoaded) loadAnnouncements(false);
        } else if (NAV_NEWS.equals(nav)) {
            UiAnim.crossfadeShow(newsScroll, homeContainer, announceScroll, settingsScroll);
            if (!newsLoaded) loadNews(false);
        } else if (NAV_SETTINGS.equals(nav)) {
            UiAnim.crossfadeShow(settingsScroll, homeContainer, announceScroll, newsScroll);
            renderSettingsScreen();
        }
    }

    private void updateBottomNavStyles() {
        ThemeManager.Palette p = ThemeManager.current(this);
        styleNavItem(ivNavHome, tvNavHome, R.drawable.ic_home, NAV_HOME.equals(currentNav), p);
        styleNavItem(ivNavAnnounce, tvNavAnnounce, R.drawable.ic_announce, NAV_ANNOUNCE.equals(currentNav), p);
        styleNavItem(ivNavNews, tvNavNews, R.drawable.ic_news, NAV_NEWS.equals(currentNav), p);
        styleNavItem(ivNavSettings, tvNavSettings, R.drawable.ic_settings, NAV_SETTINGS.equals(currentNav), p);
    }

    private void styleNavItem(ImageView iv, TextView tv, int iconRes, boolean active, ThemeManager.Palette p) {
        int col = active ? p.accent : p.muted;
        UiAnim.setIconOnly(iv, iconRes, col);
        tv.setTextColor(col);
        iv.animate().scaleX(active ? 1.12f : 1f).scaleY(active ? 1.12f : 1f).setDuration(180).start();
    }

    private void buildTabs() {
        tabsContainer.removeAllViews();
        tabButtons.clear();
        int ph = (int) ThemeManager.dp(this, 14);
        int pv = (int) ThemeManager.dp(this, 8);
        int mr = (int) ThemeManager.dp(this, 8);
        for (final String[] t : TABS) {
            final TextView tv = new TextView(this);
            tv.setText(t[1]);
            tv.setTextSize(10.5f);
            tv.setPadding(ph, pv, ph, pv);
            FontHelper.display(tv);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = mr;
            tv.setLayoutParams(lp);
            tv.setTag(t[0]);
            UiAnim.attachPressScale(tv);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTab(t[0]); }
            });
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

        FontHelper.mono(heroBadge);
        FontHelper.mono(heroMeta);
        FontHelper.display(heroTitle);
        FontHelper.body(heroDesc);
        FontHelper.display(btnHeroWatch);
        FontHelper.mono(tvContinueTitle);
        FontHelper.body(etSearch);
        FontHelper.display(btnSearchGo);
        FontHelper.display(btnFilters);
        FontHelper.mono(tvSectionInfo);
        FontHelper.mono(tvFooterText);

        UiAnim.attachPressScale(btnHeroWatch);
        UiAnim.attachPressScale(btnSearchGo);
        UiAnim.attachPressScale(btnFilters);

        btnHeroWatch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!heroItems.isEmpty()) openDetail(heroItems.get(heroIndex));
            }
        });
        etSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) { triggerSearch(); return true; }
                return false;
            }
        });
        btnSearchGo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { triggerSearch(); }
        });
        btnFilters.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showFiltersModal(); }
        });

        catalogList.addHeaderView(headerView, null, false);
        catalogList.addFooterView(footerView, null, false);
        rowsAdapter = new RowsAdapter();
        dlAdapter = new DownloadsAdapter();
        catalogList.setAdapter(rowsAdapter);

        catalogList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int s) {}
            @Override public void onScroll(AbsListView view, int first, int vis, int total) {
                if (NAV_HOME.equals(currentNav) && !"downloads".equals(currentTab)
                        && !isLoading && hasMore && total > 2 && first + vis >= total - 3) {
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
        if ("downloads".equals(currentTab)) {
            currentTab = "all";
            filterBar.setVisibility(View.VISIBLE);
            catalogList.setAdapter(rowsAdapter);
            applyTheme();
        }
        loadCatalog(true);
    }

    private void loadCatalog(final boolean reset) {
        if (isLoading && !reset) return;
        isLoading = true;
        final long seq = ++requestSeq;
        if (reset) {
            currentPage = 1;
            hasMore = true;
            lastAnimatedRow = -1;
            items.clear();
            loadedKeys.clear();
            heroItems.clear();
            heroIndex = 0;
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
        snap.sort = filterState.sort;
        snap.genreId = filterState.genreId;
        snap.yearFrom = filterState.yearFrom;
        snap.yearTo = filterState.yearTo;
        snap.minRating = filterState.minRating;
        snap.country = filterState.country;

        executor.execute(new Runnable() {
            @Override
            public void run() {
                final List<TitleItem> res = !q.isEmpty()
                    ? CatalogApi.search(q, page)
                    : CatalogApi.fetchCatalog(tab, snap, page);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != requestSeq) return;
                        isLoading = false;
                        centerLoader.setVisibility(View.GONE);
                        centerDots.setAnimating(false);
                        int added = 0;
                        for (TitleItem it : res) {
                            if (loadedKeys.add(it.getUniqueKey())) {
                                items.add(it);
                                added++;
                            }
                        }
                        if (reset && q.isEmpty()) {
                            heroItems.clear();
                            for (int i = 0; i < Math.min(6, items.size()); i++) heroItems.add(items.get(i));
                            if (!heroItems.isEmpty()) {
                                heroCard.setVisibility(View.VISIBLE);
                                bindHero(heroItems.get(0), false);
                            } else {
                                heroCard.setVisibility(View.GONE);
                            }
                        }
                        if (added == 0) {
                            hasMore = false;
                            footerDots.setAnimating(false);
                            footerDots.setVisibility(View.GONE);
                            tvFooterText.setText(items.isEmpty()
                                ? "Ничего не найдено"
                                : "Все тайтлы показаны (" + items.size() + ")");
                        } else {
                            currentPage++;
                            hasMore = true;
                            footerDots.setVisibility(View.VISIBLE);
                            footerDots.setAnimating(true);
                            tvFooterText.setText("Листай вниз для подгрузки...");
                        }
                        footerView.setVisibility(View.VISIBLE);
                        tvSectionInfo.setText(!q.isEmpty()
                            ? ("ПОИСК // " + items.size())
                            : (tab.toUpperCase(Locale.ROOT) + " // " + items.size() + " ТАЙТЛОВ"));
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
            heroSlideContent.animate().alpha(1f).translationX(0f)
                .setDuration(320).setInterpolator(new DecelerateInterpolator(1.6f)).start();
        }
        heroBadge.setText(it.getKindLabel());
        String meta = (it.year > 0 ? String.valueOf(it.year) : "");
        if (it.rating > 0.1) {
            meta += (meta.isEmpty() ? "" : " · ") + String.format(Locale.US, "КП %.1f", it.rating);
        }
        heroMeta.setText(meta);
        heroTitle.setText(it.title);
        heroDesc.setText(it.description.isEmpty()
            ? "Открой карточку для выбора раздачи или онлайн-источника."
            : it.description);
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
            dot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    heroIndex = idx;
                    bindHero(heroItems.get(idx), true);
                }
            });
            heroDots.addView(dot);
        }
    }

    private void refreshContinueShelf() {
        if (continueSection == null) return;
        if ("downloads".equals(currentTab) || !currentSearch.isEmpty()) {
            continueSection.setVisibility(View.GONE);
            return;
        }
        List<WatchHistoryStore.Entry> list = WatchHistoryStore.getAll(this);
        if (list.isEmpty()) {
            continueSection.setVisibility(View.GONE);
            return;
        }
        continueSection.setVisibility(View.VISIBLE);
        continueContainer.removeAllViews();
        ThemeManager.Palette p = ThemeManager.current(this);
        int pad = (int) ThemeManager.dp(this, 10);
        int cw = (int) ThemeManager.dp(this, 224);
        for (final WatchHistoryStore.Entry h : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setPadding(pad, pad, pad, pad);
            card.setBackground(ThemeManager.makeCard(this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cw, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) ThemeManager.dp(this, 10);
            card.setLayoutParams(lp);
            UiAnim.attachPressScale(card);

            RoundedFrameLayout pf = new RoundedFrameLayout(this);
            pf.setCornerRadiusDp(8f);
            LinearLayout.LayoutParams pflp = new LinearLayout.LayoutParams(
                (int) ThemeManager.dp(this, 52), (int) ThemeManager.dp(this, 76));
            pflp.rightMargin = (int) ThemeManager.dp(this, 10);
            pf.setLayoutParams(pflp);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            pf.addView(iv);
            ImageLoader.load(iv, null, h.poster, 140);
            card.addView(pf);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView tt = new TextView(this);
            tt.setText(h.title);
            tt.setTextSize(12);
            tt.setMaxLines(2);
            tt.setTextColor(p.text);
            FontHelper.bold(tt);
            info.addView(tt);

            TextView ts = new TextView(this);
            String voice = (h.voice != null && !h.voice.isEmpty()) ? (h.voice + " · ") : "";
            ts.setText(voice + (h.episodeTitle.isEmpty() ? "" : h.episodeTitle + " · ") + h.getRemaining());
            ts.setTextSize(10);
            ts.setTextColor(p.muted);
            FontHelper.mono(ts);
            info.addView(ts);

            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(100);
            pb.setProgress(h.getPercent());
            LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) ThemeManager.dp(this, 5));
            pblp.topMargin = (int) ThemeManager.dp(this, 6);
            pb.setLayoutParams(pblp);
            info.addView(pb);
            card.addView(info);

            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    TitleItem t = new TitleItem();
                    t.title = h.title;
                    t.poster = h.poster;
                    t.kpId = h.kpId;
                    t.imdbId = h.imdbId;
                    t.tmdbId = h.tmdbId;
                    t.year = h.year;
                    t.kind = "series".equals(h.type) ? "serial" : "movie";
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

    // ==================== DEDICATED ANNOUNCEMENTS TAB ====================
    private void loadAnnouncements(boolean force) {
        if (announceLoaded && !force) {
            renderAnnouncements();
            return;
        }
        announceList.removeAllViews();
        addSectionHeader(announceList, "Анонсы премьер", "Скоро в кино и на торрентах", new View.OnClickListener() {
            @Override public void onClick(View v) { loadAnnouncements(true); }
        });
        addLoadingNote(announceList, "Загружаем премьеры Кинопоиска...");
        executor.execute(new Runnable() {
            @Override public void run() {
                final List<NewsFeedClient.NewsItem> data = NewsFeedClient.fetchAnnouncements();
                ui.post(new Runnable() {
                    @Override public void run() {
                        cachedAnnouncements = data;
                        announceLoaded = true;
                        renderAnnouncements();
                    }
                });
            }
        });
    }

    private void renderAnnouncements() {
        announceList.removeAllViews();
        ThemeManager.Palette p = ThemeManager.current(this);
        addSectionHeader(announceList, "Анонсы премьер", "Кинопоиск · ближайшие 2 месяца", new View.OnClickListener() {
            @Override public void onClick(View v) { loadAnnouncements(true); }
        });
        if (cachedAnnouncements.isEmpty()) {
            addLoadingNote(announceList, "Не удалось загрузить анонсы. Нажми «Обновить» позже.");
            return;
        }
        int cp = (int) ThemeManager.dp(this, 12);
        for (int idx = 0; idx < cachedAnnouncements.size(); idx++) {
            final NewsFeedClient.NewsItem n = cachedAnnouncements.get(idx);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setPadding(cp, cp, cp, cp);
            card.setBackground(ThemeManager.makeCard(this));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = (int) ThemeManager.dp(this, 10);
            card.setLayoutParams(clp);
            UiAnim.attachPressScale(card);

            RoundedFrameLayout pf = new RoundedFrameLayout(this);
            pf.setCornerRadiusDp(10f);
            LinearLayout.LayoutParams pflp = new LinearLayout.LayoutParams(
                (int) ThemeManager.dp(this, 70), (int) ThemeManager.dp(this, 102));
            pflp.rightMargin = (int) ThemeManager.dp(this, 12);
            pf.setLayoutParams(pflp);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            pf.addView(iv);
            ImageLoader.load(iv, null, n.poster, 200);
            card.addView(pf);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = new TextView(this);
            badge.setText(n.badge + (n.date.isEmpty() ? "" : " · " + n.date));
            badge.setTextSize(10);
            badge.setTextColor(p.accent);
            FontHelper.mono(badge);
            info.addView(badge);

            TextView tt = new TextView(this);
            tt.setText(n.title);
            tt.setTextSize(14.5f);
            tt.setTextColor(p.text);
            tt.setMaxLines(2);
            FontHelper.display(tt);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = (int) ThemeManager.dp(this, 4);
            tt.setLayoutParams(tlp);
            info.addView(tt);

            if (!n.subtitle.isEmpty()) {
                TextView sub = new TextView(this);
                sub.setText(n.subtitle);
                sub.setTextSize(11.5f);
                sub.setTextColor(p.textSecondary);
                FontHelper.body(sub);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.topMargin = (int) ThemeManager.dp(this, 4);
                sub.setLayoutParams(slp);
                info.addView(sub);
            }

            final TitleItem titleObj = NewsFeedClient.toTitleItem(n);
            final boolean watched = ReleaseWatchStore.isWatching(this, titleObj.getUniqueKey());
            final TextView btnWatch = new TextView(this);
            btnWatch.setText(watched ? "ОТСЛЕЖИВАЕТСЯ" : "ЖДУ РЕЛИЗ");
            btnWatch.setTextSize(10);
            btnWatch.setGravity(Gravity.CENTER_VERTICAL);
            btnWatch.setPadding((int) ThemeManager.dp(this, 11), (int) ThemeManager.dp(this, 6),
                (int) ThemeManager.dp(this, 12), (int) ThemeManager.dp(this, 6));
            btnWatch.setBackground(ThemeManager.makePill(this, watched));
            btnWatch.setTextColor(watched ? p.accentText : p.text);
            FontHelper.display(btnWatch);
            UiAnim.setLeftIcon(btnWatch, watched ? R.drawable.ic_bell_check : R.drawable.ic_bell,
                watched ? p.accentText : p.accent, 13, 6);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlp.topMargin = (int) ThemeManager.dp(this, 9);
            btnWatch.setLayoutParams(wlp);
            UiAnim.attachPressScale(btnWatch);
            btnWatch.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (ReleaseWatchStore.isWatching(MainActivity.this, titleObj.getUniqueKey())) {
                        ReleaseWatchStore.remove(MainActivity.this, titleObj.getUniqueKey());
                        Toast.makeText(MainActivity.this, "Убрано из ожидания", Toast.LENGTH_SHORT).show();
                    } else {
                        ReleaseWatchStore.toggle(MainActivity.this, titleObj);
                        Toast.makeText(MainActivity.this, "Уведомим, когда выйдет на торрентах", Toast.LENGTH_SHORT).show();
                    }
                    renderAnnouncements();
                }
            });
            info.addView(btnWatch);

            card.addView(info);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openDetail(titleObj); }
            });
            announceList.addView(card);
            UiAnim.fadeSlideIn(card, Math.min(idx * 35, 280));
        }
    }

    // ==================== DEDICATED NEWS TAB ====================
    private void loadNews(boolean force) {
        if (newsLoaded && !force) {
            renderNews();
            return;
        }
        newsList.removeAllViews();
        addSectionHeader(newsList, "Новости кино и аниме", "Film.ru · KinoNews · Shikimori", new View.OnClickListener() {
            @Override public void onClick(View v) { loadNews(true); }
        });
        addLoadingNote(newsList, "Загружаем свежие новости...");
        executor.execute(new Runnable() {
            @Override public void run() {
                final List<NewsFeedClient.NewsItem> data = NewsFeedClient.fetchNews();
                ui.post(new Runnable() {
                    @Override public void run() {
                        cachedNews = data;
                        newsLoaded = true;
                        renderNews();
                    }
                });
            }
        });
    }

    private void renderNews() {
        newsList.removeAllViews();
        ThemeManager.Palette p = ThemeManager.current(this);
        addSectionHeader(newsList, "Новости кино и аниме", "Film.ru · KinoNews · Shikimori", new View.OnClickListener() {
            @Override public void onClick(View v) { loadNews(true); }
        });
        if (cachedNews.isEmpty()) {
            addLoadingNote(newsList, "Не удалось загрузить новости. Попробуй обновить позже.");
            return;
        }
        int cp = (int) ThemeManager.dp(this, 14);
        for (int idx = 0; idx < cachedNews.size(); idx++) {
            final NewsFeedClient.NewsItem n = cachedNews.get(idx);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(cp, cp, cp, cp);
            card.setBackground(ThemeManager.makeCard(this));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = (int) ThemeManager.dp(this, 10);
            card.setLayoutParams(clp);
            UiAnim.attachPressScale(card);

            TextView badge = new TextView(this);
            badge.setText(n.badge + (n.date.isEmpty() ? "" : " · " + n.date));
            badge.setTextSize(9.5f);
            badge.setTextColor(p.accent);
            FontHelper.mono(badge);
            card.addView(badge);

            TextView tt = new TextView(this);
            tt.setText(n.title);
            tt.setTextSize(14);
            tt.setTextColor(p.text);
            FontHelper.bold(tt);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = (int) ThemeManager.dp(this, 5);
            tt.setLayoutParams(tlp);
            card.addView(tt);

            if (!n.subtitle.isEmpty()) {
                TextView sub = new TextView(this);
                sub.setText(n.subtitle);
                sub.setTextSize(12);
                sub.setTextColor(p.textSecondary);
                sub.setLineSpacing(ThemeManager.dp(this, 2), 1f);
                FontHelper.body(sub);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.topMargin = (int) ThemeManager.dp(this, 5);
                sub.setLayoutParams(slp);
                card.addView(sub);
            }

            if (n.link != null && !n.link.isEmpty()) {
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Intent i = new Intent(MainActivity.this, WebPlayerActivity.class);
                        i.putExtra("url", n.link);
                        i.putExtra("title", n.title);
                        startActivity(i);
                    }
                });
            }
            newsList.addView(card);
            UiAnim.fadeSlideIn(card, Math.min(idx * 30, 260));
        }
    }

    // ==================== DEDICATED SETTINGS TAB ====================
    private void renderSettingsScreen() {
        settingsList.removeAllViews();
        final ThemeManager.Palette p = ThemeManager.current(this);
        int cp = (int) ThemeManager.dp(this, 14);

        addSectionHeader(settingsList, "Настройки", "Оформление, плеер и сеть", null);

        // 1. Themes Card
        addSettingsLabel(settingsList, "ТЕМА ОФОРМЛЕНИЯ");
        LinearLayout themeCard = new LinearLayout(this);
        themeCard.setOrientation(LinearLayout.VERTICAL);
        themeCard.setPadding(cp, cp, cp, cp);
        themeCard.setBackground(ThemeManager.makeCard(this));
        int curTheme = ThemeManager.getIndex(this);
        for (int i = 0; i < ThemeManager.THEMES.length; i++) {
            final int idx = i;
            ThemeManager.Palette tp = ThemeManager.THEMES[i];
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int rp = (int) ThemeManager.dp(this, 10);
            row.setPadding(rp, rp, rp, rp);
            row.setBackground(ThemeManager.makePill(this, i == curTheme));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) rlp.topMargin = (int) ThemeManager.dp(this, 7);
            row.setLayoutParams(rlp);
            UiAnim.attachPressScale(row);

            View swatch = new View(this);
            int sw = (int) ThemeManager.dp(this, 14);
            LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(sw, sw);
            swlp.rightMargin = (int) ThemeManager.dp(this, 10);
            swatch.setLayoutParams(swlp);
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.OVAL);
            gd.setColor(tp.accent);
            swatch.setBackground(gd);
            row.addView(swatch);

            TextView name = new TextView(this);
            name.setText(tp.name);
            name.setTextSize(12.5f);
            name.setTextColor(i == curTheme ? p.accentText : p.text);
            FontHelper.bold(name);
            row.addView(name);

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ThemeManager.setIndex(MainActivity.this, idx);
                    applyTheme();
                    renderSettingsScreen();
                }
            });
            themeCard.addView(row);
        }
        settingsList.addView(themeCard);

        // 2. Playback & Skipper Card
        addSettingsLabel(settingsList, "ПЛЕЕР И ТОРРЕНТЫ");
        LinearLayout playCard = new LinearLayout(this);
        playCard.setOrientation(LinearLayout.VERTICAL);
        playCard.setPadding(cp, cp, cp, cp);
        playCard.setBackground(ThemeManager.makeCard(this));

        final boolean allow4k = Config.isAllow4kHevc(this);
        playCard.addView(makeToggleRow("Показывать 4K / HEVC раздачи",
            allow4k ? "ВКЛ" : "ВЫКЛ", allow4k, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Config.setAllow4kHevc(MainActivity.this, !allow4k);
                    renderSettingsScreen();
                }
            }));

        final boolean autoSkip = AdSkipStore.isAutoSkipEnabled(this);
        View skipRow = makeToggleRow("Автоскип меток рекламы в торрентах",
            autoSkip ? "ВКЛ" : "ВЫКЛ", autoSkip, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    AdSkipStore.setAutoSkipEnabled(MainActivity.this, !autoSkip);
                    renderSettingsScreen();
                }
            });
        LinearLayout.LayoutParams srlp = (LinearLayout.LayoutParams) skipRow.getLayoutParams();
        srlp.topMargin = (int) ThemeManager.dp(this, 8);
        playCard.addView(skipRow);

        final String tsUrl = Config.getTorrServerUrl(this);
        View tsRow = makeToggleRow("TorrServer VPS (опционально)",
            tsUrl.isEmpty() ? "Встроенный P2P" : tsUrl.replace("http://", "").replace("https://", ""),
            !tsUrl.isEmpty(), new View.OnClickListener() {
                @Override public void onClick(View v) { showTorrServerDialog(); }
            });
        LinearLayout.LayoutParams tslp = (LinearLayout.LayoutParams) tsRow.getLayoutParams();
        tslp.topMargin = (int) ThemeManager.dp(this, 8);
        playCard.addView(tsRow);
        settingsList.addView(playCard);

        // 3. IP Region & Mirrors Card
        addSettingsLabel(settingsList, "СЕТЬ, IP И ЗЕРКАЛА");
        LinearLayout netCard = new LinearLayout(this);
        netCard.setOrientation(LinearLayout.VERTICAL);
        netCard.setPadding(cp, cp, cp, cp);
        netCard.setBackground(ThemeManager.makeCard(this));

        String ipText;
        if (lastIpRegion == null) {
            ipText = "IP-регион ещё проверяется...";
        } else if (lastIpRegion.isRussian) {
            ipText = "Регион IP: " + lastIpRegion.countryCode + " (" + lastIpRegion.ip
                + ")\nТорренты: используется резервный JacRed (включи VPN для прямого парсинга).";
        } else {
            ipText = "Регион IP: " + lastIpRegion.countryCode + " (" + lastIpRegion.ip
                + ")\nТорренты: прямой парсинг Rutor + NNMClub + RuTracker (15с), затем JacRed.";
        }
        TextView tvIp = new TextView(this);
        tvIp.setText(ipText);
        tvIp.setTextSize(12);
        tvIp.setTextColor(p.textSecondary);
        tvIp.setLineSpacing(ThemeManager.dp(this, 3), 1f);
        FontHelper.mono(tvIp);
        UiAnim.setLeftIcon(tvIp, R.drawable.ic_globe, p.accent, 16, 8);
        netCard.addView(tvIp);

        LinearLayout netBtns = new LinearLayout(this);
        netBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams nblp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nblp.topMargin = (int) ThemeManager.dp(this, 12);
        netBtns.setLayoutParams(nblp);

        TextView btnRecheckIp = makeActionBtn("ПРОВЕРИТЬ IP", false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.rightMargin = (int) ThemeManager.dp(this, 8);
        btnRecheckIp.setLayoutParams(ilp);
        btnRecheckIp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(MainActivity.this, "Проверяем IP...", Toast.LENGTH_SHORT).show();
                executor.execute(new Runnable() {
                    @Override public void run() {
                        lastIpRegion = VpnHelper.checkIpRegion(MainActivity.this, true);
                        ui.post(new Runnable() {
                            @Override public void run() { renderSettingsScreen(); }
                        });
                    }
                });
            }
        });
        netBtns.addView(btnRecheckIp);

        TextView btnPing = makeActionBtn("ПИНГ ЗЕРКАЛ", true);
        btnPing.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnPing.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(MainActivity.this, "Проверяем зеркала...", Toast.LENGTH_SHORT).show();
                executor.execute(new Runnable() {
                    @Override public void run() {
                        final String report = DirectTrackerClient.pingMirrors();
                        ui.post(new Runnable() {
                            @Override public void run() { showSimpleInfoDialog("Пинг зеркал", report); }
                        });
                    }
                });
            }
        });
        netBtns.addView(btnPing);
        netCard.addView(netBtns);
        settingsList.addView(netCard);

        // 4. Awaited Releases Card
        List<ReleaseWatchStore.WaitItem> watches = ReleaseWatchStore.getAll(this);
        addSettingsLabel(settingsList, "ОЖИДАЕМЫЕ РЕЛИЗЫ (" + watches.size() + ")");
        LinearLayout watchCard = new LinearLayout(this);
        watchCard.setOrientation(LinearLayout.VERTICAL);
        watchCard.setPadding(cp, cp, cp, cp);
        watchCard.setBackground(ThemeManager.makeCard(this));
        if (watches.isEmpty()) {
            TextView em = new TextView(this);
            em.setText("Список пуст. Нажми «Жду релиз» в анонсах или карточке фильма.");
            em.setTextSize(12);
            em.setTextColor(p.muted);
            FontHelper.body(em);
            watchCard.addView(em);
        } else {
            for (int i = 0; i < watches.size(); i++) {
                final ReleaseWatchStore.WaitItem w = watches.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                if (i > 0) {
                    LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    wlp.topMargin = (int) ThemeManager.dp(this, 8);
                    row.setLayoutParams(wlp);
                }
                TextView wt = new TextView(this);
                wt.setText(w.title + (w.year > 0 ? " (" + w.year + ")" : ""));
                wt.setTextSize(12.5f);
                wt.setTextColor(p.text);
                FontHelper.bold(wt);
                wt.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(wt);

                TextView wDel = new TextView(this);
                wDel.setText("УБРАТЬ");
                wDel.setTextSize(10);
                wDel.setTextColor(p.errColor);
                FontHelper.mono(wDel);
                wDel.setPadding((int) ThemeManager.dp(this, 10), (int) ThemeManager.dp(this, 6),
                    (int) ThemeManager.dp(this, 10), (int) ThemeManager.dp(this, 6));
                wDel.setBackground(ThemeManager.makePill(this, false));
                wDel.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ReleaseWatchStore.remove(MainActivity.this, w.id);
                        renderSettingsScreen();
                    }
                });
                row.addView(wDel);
                watchCard.addView(row);
            }
        }
        settingsList.addView(watchCard);
    }

    private View makeToggleRow(String label, String stateText, boolean on, View.OnClickListener click) {
        ThemeManager.Palette p = ThemeManager.current(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int rp = (int) ThemeManager.dp(this, 10);
        row.setPadding(rp, rp, rp, rp);
        row.setBackground(ThemeManager.makePill(this, false));
        row.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        UiAnim.attachPressScale(row);

        TextView tvL = new TextView(this);
        tvL.setText(label);
        tvL.setTextSize(12.5f);
        tvL.setTextColor(p.text);
        FontHelper.body(tvL);
        tvL.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvL);

        TextView tvS = new TextView(this);
        tvS.setText(stateText);
        tvS.setTextSize(10);
        tvS.setTextColor(on ? p.okColor : p.muted);
        FontHelper.mono(tvS);
        row.addView(tvS);

        row.setOnClickListener(click);
        return row;
    }

    private TextView makeActionBtn(String label, boolean primary) {
        ThemeManager.Palette p = ThemeManager.current(this);
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(10.5f);
        btn.setGravity(Gravity.CENTER);
        int bp = (int) ThemeManager.dp(this, 10);
        btn.setPadding(bp, bp, bp, bp);
        btn.setBackground(ThemeManager.makeButton(this, primary));
        btn.setTextColor(primary ? p.primaryBtnText : p.text);
        FontHelper.display(btn);
        UiAnim.attachPressScale(btn);
        return btn;
    }

    private void addSectionHeader(LinearLayout parent, String title, String subtitle, View.OnClickListener onRefresh) {
        ThemeManager.Palette p = ThemeManager.current(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) ThemeManager.dp(this, 6);
        row.setLayoutParams(lp);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(20);
        tvT.setTextColor(p.text);
        FontHelper.display(tvT);
        left.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(subtitle);
        tvS.setTextSize(10.5f);
        tvS.setTextColor(p.muted);
        FontHelper.mono(tvS);
        left.addView(tvS);
        row.addView(left);

        if (onRefresh != null) {
            TextView btnR = new TextView(this);
            btnR.setText("ОБНОВИТЬ");
            btnR.setTextSize(9.5f);
            btnR.setTextColor(p.text);
            btnR.setBackground(ThemeManager.makePill(this, false));
            btnR.setPadding((int) ThemeManager.dp(this, 12), (int) ThemeManager.dp(this, 7),
                (int) ThemeManager.dp(this, 12), (int) ThemeManager.dp(this, 7));
            FontHelper.display(btnR);
            UiAnim.attachPressScale(btnR);
            btnR.setOnClickListener(onRefresh);
            row.addView(btnR);
        }
        parent.addView(row);
    }

    private void addSettingsLabel(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(10);
        tv.setTextColor(ThemeManager.current(this).accent);
        FontHelper.mono(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) ThemeManager.dp(this, 16);
        lp.bottomMargin = (int) ThemeManager.dp(this, 6);
        tv.setLayoutParams(lp);
        parent.addView(tv);
    }

    private void addLoadingNote(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(ThemeManager.current(this).muted);
        FontHelper.body(tv);
        tv.setPadding(0, (int) ThemeManager.dp(this, 16), 0, 0);
        parent.addView(tv);
    }

    private void applyTheme() {
        ThemeManager.Palette p = ThemeManager.current(this);
        rootLayout.setBackgroundColor(p.bg);
        headerBar.setBackgroundColor(p.headerBg);
        headerDivider.setBackgroundColor(p.border);
        bottomNavDivider.setBackgroundColor(p.border);
        bottomNavBar.setBackgroundColor(p.headerBg);
        tvEyebrow.setTextColor(p.accent);
        tvBrand.setText(ThemeManager.makeBrandSpannable(this));
        btnTheme.setBackground(ThemeManager.makePill(this, false));
        btnTheme.setTextColor(p.text);
        UiAnim.setLeftIcon(btnTheme, R.drawable.ic_palette, p.accent, 14, 6);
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
        UiAnim.setLeftIcon(btnHeroWatch, R.drawable.ic_play, p.primaryBtnText, 13, 6);

        tvContinueTitle.setTextColor(p.accent);
        etSearch.setBackground(ThemeManager.makeInput(this));
        etSearch.setTextColor(p.text);
        etSearch.setHintTextColor(p.muted);
        btnSearchGo.setBackground(ThemeManager.makeButton(this, true));
        btnSearchGo.setTextColor(p.primaryBtnText);

        boolean hasFilters = filterState.activeCount() > 0;
        btnFilters.setBackground(ThemeManager.makeButton(this, hasFilters));
        btnFilters.setTextColor(hasFilters ? p.primaryBtnText : p.text);
        btnFilters.setText(hasFilters ? ("ФИЛЬТРЫ (" + filterState.activeCount() + ")") : "ФИЛЬТРЫ");
        UiAnim.setLeftIcon(btnFilters, R.drawable.ic_filter, hasFilters ? p.primaryBtnText : p.text, 14, 6);

        tvSectionInfo.setTextColor(p.muted);
        updateBottomNavStyles();
        refreshContinueShelf();
        if (rowsAdapter != null) rowsAdapter.notifyDataSetChanged();
        if (dlAdapter != null) dlAdapter.notifyDataSetChanged();
        if (announceLoaded) renderAnnouncements();
        if (newsLoaded) renderNews();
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
            sub.setText("KODIK · P2P · БЕЗ ЛИМИТОВ");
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

    private void showQuickThemeModal() {
        final int n = ThemeManager.THEMES.length;
        String[] opts = new String[n];
        int[] sw = new int[n];
        for (int i = 0; i < n; i++) {
            opts[i] = ThemeManager.THEMES[i].name;
            sw[i] = ThemeManager.THEMES[i].accent;
        }
        StyledModal.showChoice(this, "Выбор темы", opts, ThemeManager.getIndex(this), sw,
            new StyledModal.OnPickListener() {
                @Override public void onPick(int idx) {
                    ThemeManager.setIndex(MainActivity.this, idx);
                    applyTheme();
                    if (NAV_SETTINGS.equals(currentNav)) renderSettingsScreen();
                }
            });
    }

    private void showTorrServerDialog() {
        final Dialog dlg = StyledModal.createBase(this);
        ThemeManager.Palette p = ThemeManager.current(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) ThemeManager.dp(this, 18);
        root.setPadding(pad, pad, pad, pad);
        root.setBackground(ThemeManager.makeModalBg(this));

        TextView tvT = new TextView(this);
        tvT.setText("TorrServer VPS");
        tvT.setTextSize(17);
        tvT.setTextColor(p.text);
        FontHelper.display(tvT);
        root.addView(tvT);

        TextView tvHint = new TextView(this);
        tvHint.setText("Укажи URL своего TorrServer (например http://IP:8090) для мгновенного стрима без P2P на телефоне, или оставь пустым для встроенного P2P.");
        tvHint.setTextSize(12);
        tvHint.setTextColor(p.textSecondary);
        FontHelper.body(tvHint);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = (int) ThemeManager.dp(this, 8);
        hlp.bottomMargin = (int) ThemeManager.dp(this, 12);
        tvHint.setLayoutParams(hlp);
        root.addView(tvHint);

        final EditText etUrl = new EditText(this);
        etUrl.setHint("http://1.2.3.4:8090");
        etUrl.setText(Config.getTorrServerUrl(this));
        etUrl.setSingleLine(true);
        etUrl.setTextSize(13);
        etUrl.setTextColor(p.text);
        etUrl.setHintTextColor(p.muted);
        etUrl.setBackground(ThemeManager.makeInput(this));
        int ep = (int) ThemeManager.dp(this, 11);
        etUrl.setPadding(ep, ep, ep, ep);
        FontHelper.mono(etUrl);
        root.addView(etUrl);

        final EditText etAuth = new EditText(this);
        etAuth.setHint("Логин:пароль (если есть)");
        etAuth.setText(Config.getTorrServerAuth(this));
        etAuth.setSingleLine(true);
        etAuth.setTextSize(13);
        etAuth.setTextColor(p.text);
        etAuth.setHintTextColor(p.muted);
        etAuth.setBackground(ThemeManager.makeInput(this));
        etAuth.setPadding(ep, ep, ep, ep);
        FontHelper.mono(etAuth);
        LinearLayout.LayoutParams aulp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aulp.topMargin = (int) ThemeManager.dp(this, 8);
        aulp.bottomMargin = (int) ThemeManager.dp(this, 14);
        etAuth.setLayoutParams(aulp);
        root.addView(etAuth);

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnClear = makeActionBtn("ВСТРОЕННЫЙ P2P", false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = (int) ThemeManager.dp(this, 8);
        btnClear.setLayoutParams(clp);
        btnClear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Config.setTorrServerUrl(MainActivity.this, "");
                Config.setTorrServerAuth(MainActivity.this, "");
                dlg.dismiss();
                renderSettingsScreen();
                Toast.makeText(MainActivity.this, "Используется встроенный P2P", Toast.LENGTH_SHORT).show();
            }
        });
        acts.addView(btnClear);

        TextView btnSave = makeActionBtn("СОХРАНИТЬ", true);
        btnSave.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Config.setTorrServerUrl(MainActivity.this, etUrl.getText().toString());
                Config.setTorrServerAuth(MainActivity.this, etAuth.getText().toString());
                dlg.dismiss();
                renderSettingsScreen();
                Toast.makeText(MainActivity.this, "Настройки TorrServer сохранены", Toast.LENGTH_SHORT).show();
            }
        });
        acts.addView(btnSave);
        root.addView(acts);
        StyledModal.showCentered(dlg, root, 440);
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
        tvT.setText(title);
        tvT.setTextSize(17);
        tvT.setTextColor(p.text);
        FontHelper.display(tvT);
        root.addView(tvT);

        TextView tvB = new TextView(this);
        tvB.setText(body);
        tvB.setTextSize(12);
        tvB.setTextColor(p.textSecondary);
        tvB.setLineSpacing(ThemeManager.dp(this, 4), 1f);
        FontHelper.mono(tvB);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = (int) ThemeManager.dp(this, 12);
        blp.bottomMargin = (int) ThemeManager.dp(this, 16);
        tvB.setLayoutParams(blp);
        root.addView(tvB);

        TextView btnOk = makeActionBtn("ГОТОВО", true);
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        root.addView(btnOk);

        StyledModal.showCentered(dlg, root, 420);
    }

    // ==================== UPGRADED FILTERS MODAL (1900-2027 SLIDER) ====================
    private void showFiltersModal() {
        final Dialog dlg = StyledModal.createBase(this);
        final ThemeManager.Palette p = ThemeManager.current(this);
        final CatalogApi.FilterState d = new CatalogApi.FilterState();
        d.sort = filterState.sort;
        d.genreId = filterState.genreId;
        d.country = filterState.country;
        d.yearFrom = filterState.yearFrom;
        d.yearTo = filterState.yearTo;
        d.minRating = filterState.minRating;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) ThemeManager.dp(this, 18);
        root.setPadding(pad, pad, pad, pad);
        root.setBackground(ThemeManager.makeModalBg(this));

        TextView title = new TextView(this);
        title.setText("Фильтры и сортировка");
        title.setTextSize(17);
        title.setTextColor(p.text);
        FontHelper.display(title);
        root.addView(title);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (int) (getResources().getDisplayMetrics().heightPixels * 0.56f)));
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
                for (final String[] s : SORTS) {
                    addChip(sr, s[1], s[0].equals(d.sort), new View.OnClickListener() {
                        @Override public void onClick(View v) { d.sort = s[0]; rb[0].run(); }
                    });
                }

                // Year Range Slider 1900 - 2027
                LinearLayout yHeader = new LinearLayout(MainActivity.this);
                yHeader.setOrientation(LinearLayout.HORIZONTAL);
                yHeader.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams yhlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                yhlp.topMargin = (int) ThemeManager.dp(MainActivity.this, 14);
                yhlp.bottomMargin = (int) ThemeManager.dp(MainActivity.this, 4);
                yHeader.setLayoutParams(yhlp);

                TextView yLbl = new TextView(MainActivity.this);
                yLbl.setText("ГОД ВЫХОДА");
                yLbl.setTextSize(10);
                yLbl.setTextColor(p.muted);
                FontHelper.mono(yLbl);
                yLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                yHeader.addView(yLbl);

                final TextView yVal = new TextView(MainActivity.this);
                int initFrom = d.yearFrom >= YearRangeSliderView.MIN_YEAR ? d.yearFrom : YearRangeSliderView.MIN_YEAR;
                int initTo = d.yearTo >= YearRangeSliderView.MIN_YEAR ? d.yearTo : YearRangeSliderView.MAX_YEAR;
                yVal.setText(formatYearRange(initFrom, initTo));
                yVal.setTextSize(11.5f);
                yVal.setTextColor(p.accent);
                FontHelper.mono(yVal);
                yHeader.addView(yVal);
                body.addView(yHeader);

                YearRangeSliderView slider = new YearRangeSliderView(MainActivity.this);
                slider.setRange(initFrom, initTo);
                slider.setOnRangeChangeListener(new YearRangeSliderView.OnRangeChangeListener() {
                    @Override public void onRangeChanged(int fromYear, int toYear) {
                        if (fromYear <= YearRangeSliderView.MIN_YEAR && toYear >= YearRangeSliderView.MAX_YEAR) {
                            d.yearFrom = 0;
                            d.yearTo = 0;
                        } else {
                            d.yearFrom = fromYear;
                            d.yearTo = toYear;
                        }
                        yVal.setText(formatYearRange(fromYear, toYear));
                    }
                });
                body.addView(slider);

                // Minimum rating
                addLbl(body, "МИНИМАЛЬНЫЙ РЕЙТИНГ");
                LinearLayout rr = addRow(body);
                double[] rVals = new double[] { 0.0, 6.0, 7.0, 8.0 };
                String[] rLbls = new String[] { "Любой", "6.0+", "7.0+", "8.0+" };
                for (int i = 0; i < rVals.length; i++) {
                    final double rv = rVals[i];
                    addChip(rr, rLbls[i], Math.abs(d.minRating - rv) < 0.05, new View.OnClickListener() {
                        @Override public void onClick(View v) { d.minRating = rv; rb[0].run(); }
                    });
                }

                // Expanded genres
                addLbl(body, "ЖАНР");
                LinearLayout gr = addRow(body);
                for (final String[] g : GENRES) {
                    final int gid = Integer.parseInt(g[0]);
                    addChip(gr, g[1], d.genreId == gid, new View.OnClickListener() {
                        @Override public void onClick(View v) { d.genreId = gid; rb[0].run(); }
                    });
                }

                // Expanded countries
                addLbl(body, "СТРАНА");
                LinearLayout cr = addRow(body);
                for (final String[] c : COUNTRIES) {
                    addChip(cr, c[1], c[0].equals(d.country), new View.OnClickListener() {
                        @Override public void onClick(View v) { d.country = c[0]; rb[0].run(); }
                    });
                }
            }
        };
        rb[0].run();

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.RIGHT);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = (int) ThemeManager.dp(this, 14);
        acts.setLayoutParams(alp);

        TextView bReset = makeActionBtn("СБРОСИТЬ", false);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.rightMargin = (int) ThemeManager.dp(this, 10);
        bReset.setLayoutParams(rlp);
        bReset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.reset(); rb[0].run(); }
        });
        acts.addView(bReset);

        TextView bApply = makeActionBtn("ПРИМЕНИТЬ", true);
        bApply.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                filterState.sort = d.sort;
                filterState.genreId = d.genreId;
                filterState.country = d.country;
                filterState.yearFrom = d.yearFrom;
                filterState.yearTo = d.yearTo;
                filterState.minRating = d.minRating;
                dlg.dismiss();
                applyTheme();
                loadCatalog(true);
            }
        });
        acts.addView(bApply);
        root.addView(acts);
        StyledModal.showCentered(dlg, root, 520);
    }

    private String formatYearRange(int from, int to) {
        if (from <= YearRangeSliderView.MIN_YEAR && to >= YearRangeSliderView.MAX_YEAR) {
            return "Все годы (1900–2027)";
        }
        return from + " — " + to;
    }

    private void addLbl(LinearLayout p, String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(10);
        tv.setTextColor(ThemeManager.current(this).muted);
        FontHelper.mono(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) ThemeManager.dp(this, 12);
        lp.bottomMargin = (int) ThemeManager.dp(this, 6);
        tv.setLayoutParams(lp);
        p.addView(tv);
    }

    private LinearLayout addRow(LinearLayout p) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(r);
        p.addView(hsv);
        return r;
    }

    private void addChip(LinearLayout r, String lbl, boolean sel, View.OnClickListener c) {
        ThemeManager.Palette p = ThemeManager.current(this);
        TextView tv = new TextView(this);
        tv.setText(lbl);
        tv.setTextSize(12);
        FontHelper.bold(tv);
        tv.setPadding((int) ThemeManager.dp(this, 13), (int) ThemeManager.dp(this, 8),
            (int) ThemeManager.dp(this, 13), (int) ThemeManager.dp(this, 8));
        tv.setBackground(ThemeManager.makePill(this, sel));
        tv.setTextColor(sel ? p.accentText : p.text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) ThemeManager.dp(this, 7);
        tv.setLayoutParams(lp);
        UiAnim.attachPressScale(tv);
        tv.setOnClickListener(c);
        r.addView(tv);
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
                FontHelper.bold(tt);
                FontHelper.mono(ts);
                FontHelper.mono(tr);
                FontHelper.mono(ty);
                fb.setText(it.title);
                fb.setTextColor(p.muted);
                tt.setText(it.title);
                tt.setTextColor(p.text);
                ts.setText((it.year > 0 ? it.year + " · " : "") + it.getKindLabel());
                ts.setTextColor(p.muted);
                if (it.rating > 0.1) {
                    tr.setVisibility(View.VISIBLE);
                    int rCol = it.rating >= 7.0 ? p.okColor : p.badgeText;
                    tr.setText(String.format(Locale.US, "%.1f", it.rating));
                    tr.setBackground(ThemeManager.makeBadge(MainActivity.this, false));
                    tr.setTextColor(rCol);
                    UiAnim.setLeftIcon(tr, R.drawable.ic_star, rCol, 10, 4);
                } else {
                    tr.setVisibility(View.GONE);
                }
                ty.setText(it.getKindLabel());
                ty.setBackground(ThemeManager.makeBadge(MainActivity.this, true));
                ty.setTextColor(p.accentText);
                ImageLoader.load(iv, fb, it.poster, 340);

                UiAnim.attachPressScale(card);
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { openDetail(it); }
                });
            }
            if (rowPos > lastAnimatedRow) {
                lastAnimatedRow = rowPos;
                UiAnim.fadeSlideIn(row, 0);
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
            FontHelper.bold(tt);
            FontHelper.mono(ts);
            FontHelper.display(bPlay);
            FontHelper.display(bPause);
            FontHelper.display(bDel);
            tt.setText(d.title);
            tt.setTextColor(p.text);
            ts.setText(d.status);
            ts.setTextColor(d.progress >= 100 ? p.okColor : p.muted);
            pb.setProgress(d.progress);
            bPlay.setBackground(ThemeManager.makeButton(MainActivity.this, true));
            bPlay.setTextColor(p.primaryBtnText);
            UiAnim.setLeftIcon(bPlay, R.drawable.ic_play, p.primaryBtnText, 12, 6);
            bPause.setBackground(ThemeManager.makeButton(MainActivity.this, false));
            bPause.setTextColor(p.text);
            bPause.setText(d.paused ? "ПРОДОЛЖИТЬ" : "ПАУЗА");
            bDel.setBackground(ThemeManager.makeButton(MainActivity.this, false));
            bDel.setTextColor(p.errColor);
            UiAnim.attachPressScale(bPlay);
            UiAnim.attachPressScale(bPause);
            UiAnim.attachPressScale(bDel);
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
            bPause.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    LocalTorrentEngine.togglePause(d.key);
                    notifyDataSetChanged();
                }
            });
            bDel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    LocalTorrentEngine.removeDownload(d.key, true);
                    notifyDataSetChanged();
                }
            });
            return cv;
        }
    }
}

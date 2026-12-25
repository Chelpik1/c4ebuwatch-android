package fun.c4ebu.watch.app;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.Tracks;
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.trackselection.TrackSelectionOverride;
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout;
import com.google.android.exoplayer2.ui.StyledPlayerView;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PlayerActivity extends Activity {

    private StyledPlayerView playerView;
    private ExoPlayer player;
    private DefaultTrackSelector trackSelector;
    private LinearLayout playerLoader, hudOverlay;
    private BouncingDotsView playerDots;
    private TextView tvPlayerLoading, tvPlayerTitle, tvPlayerStats, tvTimeCur, tvTimeDur, tvGestureHud;
    private TextView btnHudExit, btnMarkAd, btnHudAspect, btnHudAudio, btnHudRew, btnHudPlayPause, btnHudFwd;
    private TextView btnSkipSegment;
    private SeekBar seekBar;

    private String torrKey = "";
    private int fileIdx = 0;
    private String streamUrl = "";
    private String streamReferer = "";
    private boolean keepPermanent = false;
    private int resumeMs = 0;
    private int initialAudioIdx = -1;
    private boolean audioRestored = false;
    private WatchHistoryStore.Entry hist;

    private String skipStorageKey = "";
    private final List<AdSkipStore.SkipSegment> skipSegments = new ArrayList<AdSkipStore.SkipSegment>();
    private AdSkipStore.SkipSegment activeSkip = null;
    private long pendingAdStartSec = -1L;

    private boolean hudVisible = true;
    private boolean isDragging = false;
    private int resizeModeIdx = 0;
    private final int[] resizeModes = new int[] {
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL
    };
    private long lastSaveTs = 0L;

    private AudioManager audioManager;
    private float startVol = 0f, startBright = 0.5f;
    private GestureDetector gestureDetector;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideHud = new Runnable() { @Override public void run() { setHud(false); } };
    private final Runnable hideGesture = new Runnable() { @Override public void run() { tvGestureHud.setVisibility(View.GONE); } };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (player != null && !isDragging) {
                long pos = player.getCurrentPosition();
                long dur = player.getDuration();
                if (dur > 0) {
                    seekBar.setMax((int) dur);
                    seekBar.setProgress((int) pos);
                    tvTimeCur.setText(fmt(pos));
                    tvTimeDur.setText(fmt(dur));
                    checkSkipSegments(pos / 1000L);
                    if (System.currentTimeMillis() - lastSaveTs >= 10000L) {
                        lastSaveTs = System.currentTimeMillis();
                        saveHist(pos, dur);
                    }
                }
            }
            if (!torrKey.isEmpty()) {
                String st = LocalTorrentEngine.getStatsText(torrKey);
                if (!st.isEmpty()) tvPlayerStats.setText("P2P • " + st);
            } else {
                tvPlayerStats.setText(streamUrl.contains("/stream?link=") ? "TorrServer · Прямой поток" : "Kodik · Прямой поток без рекламы");
            }
            handler.postDelayed(this, 600);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FontHelper.init(this);
        setContentView(R.layout.activity_player);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        playerView = (StyledPlayerView) findViewById(R.id.exoPlayerView);
        playerView.setUseController(false);
        playerLoader = (LinearLayout) findViewById(R.id.playerLoader);
        playerDots = (BouncingDotsView) findViewById(R.id.playerDots);
        tvPlayerLoading = (TextView) findViewById(R.id.tvPlayerLoading);
        hudOverlay = (LinearLayout) findViewById(R.id.hudOverlay);
        tvPlayerTitle = (TextView) findViewById(R.id.tvPlayerTitle);
        tvPlayerStats = (TextView) findViewById(R.id.tvPlayerStats);
        tvTimeCur = (TextView) findViewById(R.id.tvTimeCur);
        tvTimeDur = (TextView) findViewById(R.id.tvTimeDur);
        tvGestureHud = (TextView) findViewById(R.id.tvGestureHud);
        seekBar = (SeekBar) findViewById(R.id.seekBar);
        btnHudExit = (TextView) findViewById(R.id.btnHudExit);
        btnMarkAd = (TextView) findViewById(R.id.btnMarkAd);
        btnHudAspect = (TextView) findViewById(R.id.btnHudAspect);
        btnHudAudio = (TextView) findViewById(R.id.btnHudAudio);
        btnHudRew = (TextView) findViewById(R.id.btnHudRew);
        btnHudPlayPause = (TextView) findViewById(R.id.btnHudPlayPause);
        btnHudFwd = (TextView) findViewById(R.id.btnHudFwd);
        btnSkipSegment = (TextView) findViewById(R.id.btnSkipSegment);

        FontHelper.display(tvPlayerTitle); FontHelper.mono(tvPlayerStats); FontHelper.mono(tvTimeCur); FontHelper.mono(tvTimeDur);
        FontHelper.bold(btnMarkAd); FontHelper.bold(btnHudAspect); FontHelper.bold(btnHudAudio);
        FontHelper.bold(btnHudRew); FontHelper.display(btnHudPlayPause); FontHelper.bold(btnHudFwd);
        FontHelper.display(btnSkipSegment);

        btnMarkAd.setBackground(ThemeManager.makeHudBtn(this, false));
        btnHudAspect.setBackground(ThemeManager.makeHudBtn(this, false));
        btnHudAudio.setBackground(ThemeManager.makeHudBtn(this, false));
        btnHudRew.setBackground(ThemeManager.makeHudBtn(this, false));
        btnHudPlayPause.setBackground(ThemeManager.makeHudBtn(this, true));
        btnHudFwd.setBackground(ThemeManager.makeHudBtn(this, false));
        btnSkipSegment.setBackground(ThemeManager.makeHudBtn(this, true));
        btnSkipSegment.setTextColor(ThemeManager.current(this).accentText);
        FontHelper.display(btnHudExit);
        UiAnim.setLeftIcon(btnHudExit, R.drawable.ic_back, 0xFFFFFFFF, 16, 4);
        UiAnim.setLeftIcon(btnMarkAd, R.drawable.ic_flag, 0xFFFFFFFF, 13, 5);
        UiAnim.setLeftIcon(btnSkipSegment, R.drawable.ic_skip, ThemeManager.current(this).accentText, 14, 6);
        UiAnim.attachPressScale(btnHudExit);
        UiAnim.attachPressScale(btnMarkAd);
        UiAnim.attachPressScale(btnHudAspect);
        UiAnim.attachPressScale(btnHudAudio);
        UiAnim.attachPressScale(btnHudRew);
        UiAnim.attachPressScale(btnHudPlayPause);
        UiAnim.attachPressScale(btnHudFwd);
        UiAnim.attachPressScale(btnSkipSegment);

        String title = getIntent().getStringExtra("title");
        torrKey = getIntent().getStringExtra("torrKey"); if (torrKey == null) torrKey = "";
        fileIdx = getIntent().getIntExtra("fileIdx", 0);
        streamUrl = getIntent().getStringExtra("streamUrl"); if (streamUrl == null) streamUrl = "";
        streamReferer = getIntent().getStringExtra("referer"); if (streamReferer == null) streamReferer = "";
        keepPermanent = getIntent().getBooleanExtra("keepPermanent", false);
        resumeMs = getIntent().getIntExtra("resumeMs", 0);
        initialAudioIdx = getIntent().getIntExtra("audioTrackIndex", -1);
        hist = (WatchHistoryStore.Entry) getIntent().getSerializableExtra("history");

        if (streamUrl.isEmpty() && !torrKey.isEmpty()) {
            streamUrl = LocalTorrentEngine.getStreamUrl(torrKey, fileIdx);
        }

        String mediaBaseKey = !torrKey.isEmpty() ? torrKey : (hist != null ? hist.id : (title != null ? title : ""));
        skipStorageKey = AdSkipStore.buildKey(mediaBaseKey, fileIdx);
        skipSegments.addAll(AdSkipStore.getSegments(this, skipStorageKey));

        @SuppressWarnings("unchecked")
        ArrayList<AdSkipStore.SkipSegment> extraSkips =
            (ArrayList<AdSkipStore.SkipSegment>) getIntent().getSerializableExtra("skipSegments");
        if (extraSkips != null) {
            for (AdSkipStore.SkipSegment s : extraSkips) {
                if (s != null) skipSegments.add(s);
            }
        }

        tvPlayerTitle.setText(title != null ? title : "c4ebuwatch");
        initPlayer();
        initControlsAndGestures();
        handler.post(tick);
    }

    private void initPlayer() {
        trackSelector = new DefaultTrackSelector(this);
        ExoPlayer.Builder builder = new ExoPlayer.Builder(this).setTrackSelector(trackSelector);

        if (!streamReferer.isEmpty()) {
            DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent(Config.USER_AGENT)
                .setAllowCrossProtocolRedirects(true);
            Map<String, String> headers = new HashMap<String, String>();
            headers.put("Referer", streamReferer);
            httpFactory.setDefaultRequestProperties(headers);
            builder.setMediaSourceFactory(new DefaultMediaSourceFactory(httpFactory));
        }

        player = builder.build();
        playerView.setPlayer(player);

        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_BUFFERING) {
                    playerLoader.setVisibility(View.VISIBLE); playerDots.setAnimating(true);
                    tvPlayerLoading.setText(torrKey.isEmpty() ? "Буферизация Kodik..." : "Буферизация P2P потока...");
                } else if (state == Player.STATE_READY) {
                    playerLoader.setVisibility(View.GONE); playerDots.setAnimating(false);
                    if (!audioRestored && initialAudioIdx >= 0) {
                        audioRestored = true;
                        applyAudioTrackByIndex(initialAudioIdx);
                    }
                    scheduleHide();
                } else if (state == Player.STATE_ENDED) {
                    setHud(true);
                    btnHudPlayPause.setText("ИГРАТЬ");
                }
            }
        });

        MediaItem mi = MediaItem.fromUri(streamUrl);
        player.setMediaItem(mi);
        player.prepare();
        if (resumeMs > 0) player.seekTo(Math.max(0, resumeMs - 4000));
        player.setPlayWhenReady(true);
    }

    private void checkSkipSegments(long curSec) {
        AdSkipStore.SkipSegment hit = null;
        for (AdSkipStore.SkipSegment s : skipSegments) {
            if (curSec >= s.startSec && curSec < s.endSec - 1) {
                hit = s;
                break;
            }
        }
        if (hit != null) {
            if (AdSkipStore.isAutoSkipEnabled(this) && "ad".equals(hit.kind)) {
                player.seekTo(hit.endSec * 1000L);
                showGesture("Реклама пропущена");
                btnSkipSegment.setVisibility(View.GONE);
                activeSkip = null;
                return;
            }
            activeSkip = hit;
            btnSkipSegment.setText(hit.getButtonLabel());
            btnSkipSegment.setVisibility(View.VISIBLE);
        } else {
            activeSkip = null;
            btnSkipSegment.setVisibility(View.GONE);
        }
    }

    private void initControlsAndGestures() {
        btnHudExit.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        btnHudRew.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { seekDelta(-15000); } });
        btnHudFwd.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { seekDelta(15000); } });
        btnSkipSegment.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (activeSkip != null && player != null) {
                    player.seekTo(activeSkip.endSec * 1000L);
                    showGesture("Пропущено");
                    btnSkipSegment.setVisibility(View.GONE);
                    activeSkip = null;
                }
            }
        });
        btnMarkAd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (player == null) return;
                long nowSec = player.getCurrentPosition() / 1000L;
                if (pendingAdStartSec < 0) {
                    pendingAdStartSec = nowSec;
                    btnMarkAd.setText("КОНЕЦ");
                    btnMarkAd.setBackground(ThemeManager.makeHudBtn(PlayerActivity.this, true));
                    showGesture("Начало рекламы: " + fmt(nowSec * 1000L));
                    Toast.makeText(PlayerActivity.this, "Перемотай рекламу и нажми «КОНЕЦ»", Toast.LENGTH_SHORT).show();
                } else {
                    long start = pendingAdStartSec;
                    pendingAdStartSec = -1L;
                    btnMarkAd.setText("МЕТКА");
                    btnMarkAd.setBackground(ThemeManager.makeHudBtn(PlayerActivity.this, false));
                    if (nowSec > start + 2) {
                        AdSkipStore.SkipSegment seg = new AdSkipStore.SkipSegment(start, nowSec, "ad", "user");
                        skipSegments.add(seg);
                        AdSkipStore.addSegment(PlayerActivity.this, skipStorageKey, seg);
                        showGesture("Метка сохранена (" + (nowSec - start) + "с)");
                    } else {
                        showGesture("Слишком короткий отрезок");
                    }
                }
                scheduleHide();
            }
        });
        btnHudPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (player.isPlaying()) { player.pause(); btnHudPlayPause.setText("ИГРАТЬ"); saveHist(player.getCurrentPosition(), player.getDuration()); }
                else { player.play(); btnHudPlayPause.setText("ПАУЗА"); scheduleHide(); }
            }
        });
        btnHudAspect.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                resizeModeIdx = (resizeModeIdx + 1) % resizeModes.length;
                playerView.setResizeMode(resizeModes[resizeModeIdx]);
                String[] lbl = new String[] { "ПО РАЗМЕРУ", "ЗАПОЛНИТЬ", "РАСТЯНУТЬ" };
                showGesture(lbl[resizeModeIdx]);
            }
        });
        btnHudAudio.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickAudioTrack(); } });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) { if (fromUser) tvTimeCur.setText(fmt(p)); }
            @Override public void onStartTrackingTouch(SeekBar sb) { isDragging = true; handler.removeCallbacks(hideHud); }
            @Override public void onStopTrackingTouch(SeekBar sb) { isDragging = false; player.seekTo(sb.getProgress()); scheduleHide(); }
        });

        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { setHud(!hudVisible); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                boolean right = e.getX() > getResources().getDisplayMetrics().widthPixels / 2f;
                seekDelta(right ? 10000 : -10000);
                showGesture(right ? "+10 сек" : "-10 сек");
                return true;
            }
            @Override public boolean onDown(MotionEvent e) {
                startVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                startBright = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
                return true;
            }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (e1 == null || e2 == null) return false;
                if (Math.abs(dy) < Math.abs(dx)) return false;
                float h = getResources().getDisplayMetrics().heightPixels;
                float delta = (e1.getY() - e2.getY()) / (h * 0.7f);
                if (e1.getX() < getResources().getDisplayMetrics().widthPixels / 2f) {
                    float b = Math.max(0.05f, Math.min(1f, startBright + delta));
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = b;
                    getWindow().setAttributes(lp);
                    showGesture("Яркость: " + Math.round(b * 100) + "%");
                } else {
                    int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int v = Math.max(0, Math.min(max, Math.round(startVol + delta * max)));
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    showGesture("Громкость: " + Math.round((v * 100f) / max) + "%");
                }
                return true;
            }
        });

        findViewById(R.id.playerRoot).setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                return gestureDetector.onTouchEvent(event);
            }
        });
    }

    private void applyAudioTrackByIndex(int targetIdx) {
        if (player == null || targetIdx < 0) return;
        Tracks tracks = player.getCurrentTracks();
        int cur = 0;
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < g.length; i++) {
                if (cur == targetIdx) {
                    TrackSelectionOverride ov = new TrackSelectionOverride(g.getMediaTrackGroup(), i);
                    player.setTrackSelectionParameters(
                        player.getTrackSelectionParameters().buildUpon().setOverrideForType(ov).build());
                    return;
                }
                cur++;
            }
        }
    }

    private void pickAudioTrack() {
        Tracks tracks = player.getCurrentTracks();
        final List<TrackSelectionOverride> overrides = new ArrayList<TrackSelectionOverride>();
        List<String> labels = new ArrayList<String>();
        int num = 1;
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < g.length; i++) {
                Format f = g.getTrackFormat(i);
                String lbl = "Дорожка " + (num++) + (f.language != null ? " (" + f.language.toUpperCase(Locale.US) + ")" : "")
                    + (f.label != null ? " • " + f.label : "");
                labels.add(lbl);
                overrides.add(new TrackSelectionOverride(g.getMediaTrackGroup(), i));
            }
        }
        if (labels.isEmpty()) { Toast.makeText(this, "Одна аудиодорожка", Toast.LENGTH_SHORT).show(); return; }
        StyledModal.showChoice(this, "Аудиодорожка", labels.toArray(new String[0]), Math.max(0, initialAudioIdx), null,
            new StyledModal.OnPickListener() {
                @Override public void onPick(int idx) {
                    initialAudioIdx = idx;
                    if (hist != null) hist.audioTrackIndex = idx;
                    player.setTrackSelectionParameters(
                        player.getTrackSelectionParameters().buildUpon().setOverrideForType(overrides.get(idx)).build());
                }
            });
    }

    private void seekDelta(long ms) {
        long next = Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + ms));
        player.seekTo(next);
        scheduleHide();
    }

    private void showGesture(String txt) {
        tvGestureHud.setText(txt);
        tvGestureHud.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideGesture);
        handler.postDelayed(hideGesture, 900);
    }

    private void setHud(final boolean show) {
        hudVisible = show;
        hudOverlay.animate().alpha(show ? 1f : 0f).setDuration(180).withStartAction(new Runnable() {
            @Override public void run() { if (show) hudOverlay.setVisibility(View.VISIBLE); }
        }).withEndAction(new Runnable() {
            @Override public void run() { if (!show) hudOverlay.setVisibility(View.GONE); }
        }).start();
        if (show) scheduleHide();
    }

    private void scheduleHide() { handler.removeCallbacks(hideHud); handler.postDelayed(hideHud, 4500); }

    private void saveHist(long posMs, long durMs) {
        if (hist == null || posMs <= 0) return;
        hist.currentTime = posMs / 1000L;
        if (durMs > 0) hist.duration = durMs / 1000L;
        hist.audioTrackIndex = initialAudioIdx;
        WatchHistoryStore.save(this, hist);
    }

    private String fmt(long ms) {
        long s = Math.max(0, ms / 1000L);
        long h = s / 3600, m = (s % 3600) / 60, r = s % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, r);
        return String.format(Locale.US, "%02d:%02d", m, r);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) saveHist(player.getCurrentPosition(), player.getDuration());
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            saveHist(player.getCurrentPosition(), player.getDuration());
            player.release();
        }
        if (!keepPermanent && !torrKey.isEmpty()) {
            LocalTorrentEngine.removeDownload(torrKey, true);
        }
        super.onDestroy();
    }
}

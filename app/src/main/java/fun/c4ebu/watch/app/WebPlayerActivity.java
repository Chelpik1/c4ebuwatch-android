package fun.c4ebu.watch.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.HashMap;
import java.util.Map;

public class WebPlayerActivity extends Activity {
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_web_player);
        webView = (WebView) findViewById(R.id.webView);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setUserAgentString(Config.USER_AGENT);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());

        findViewById(R.id.btnWebClose).setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        String url = getIntent().getStringExtra("url");
        String ref = getIntent().getStringExtra("referer");
        if (url != null && !url.isEmpty()) {
            Map<String, String> h = new HashMap<String, String>();
            if (ref != null && !ref.isEmpty()) h.put("Referer", ref);
            webView.loadUrl(url, h);
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}

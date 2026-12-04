package ru.rainfall.game;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.webkit.WebView;

public final class MainActivity extends Activity {
    private WebView game;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xff0d1618);
        getWindow().setNavigationBarColor(0xff101c1e);
        game = new WebView(this);
        game.setBackgroundColor(0xff0d1618);
        game.getSettings().setJavaScriptEnabled(true);
        game.getSettings().setDomStorageEnabled(true);
        game.getSettings().setAllowFileAccess(false);
        game.getSettings().setAllowContentAccess(false);
        setContentView(game);
        game.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onDestroy() {
        setContentView(new FrameLayout(this));
        game.destroy();
        super.onDestroy();
    }
}

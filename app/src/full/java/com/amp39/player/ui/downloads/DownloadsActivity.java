package com.amp39.player.ui.downloads;

import android.content.Intent;
import android.os.Bundle;
import android.widget.FrameLayout;

import com.amp39.player.R;
import com.amp39.player.ui.common.BaseActivity;

/** Recibe los enlaces compartidos desde otras apps (Compartir → Amp39) y muestra Descargas. */
public class DownloadsActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout container = new FrameLayout(this);
        container.setId(R.id.standaloneContainer);
        setContentView(container);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.standaloneContainer, DownloadsFragment.newInstance(true))
                    .commit();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (getSupportFragmentManager().findFragmentById(R.id.standaloneContainer)
                instanceof DownloadsFragment) {
            ((DownloadsFragment) getSupportFragmentManager()
                    .findFragmentById(R.id.standaloneContainer)).handleSharedText(intent);
        }
    }
}

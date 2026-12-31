package org.magir4.audio;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.window.OnBackInvokedDispatcher;

/**
 * A MAGI-R4 lock screen, over Android's own. It decorates the lock and does not replace it: finishing the gesture
 * asks Android to dismiss its keyguard, so a PIN or pattern is still asked for.
 *
 * @remarks With the {@code preview} extra it shows that style as an ordinary screen and the gesture just closes it.
 */
public final class LockActivity extends Activity {
    static final String PREVIEW = "preview";
    private LockView view;
    private boolean preview;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String style = getIntent().getStringExtra(PREVIEW);
        preview = style != null;
        if (!preview) style = LockService.style(this);
        if (LockService.OFF.equals(style)) {
            finish();
            return;
        }
        Hiby.load(this);
        // back closes a preview and does nothing on the lock screen itself
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
            if (preview) finish();
        });
        setShowWhenLocked(!preview);
        view = new LockView(this, style, this::unlock);
        if (LockView.DECK.equals(style)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        setContentView(view);
        WindowInsetsController bars = getWindow().getInsetsController();
        bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsets.Type.systemBars());
    }

    /** The display went off again while this screen was still up. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (view != null) view.reset();
    }

    private void unlock() {
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (preview || !keyguard.isKeyguardLocked()) {
            close();
            return;
        }
        keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() {
                close();
            }

            @Override public void onDismissError() {
                close();
            }

            @Override public void onDismissCancelled() {
                view.reset();
            }
        });
    }

    private void close() {
        finish();
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, android.R.anim.fade_in, android.R.anim.fade_out);
    }
}

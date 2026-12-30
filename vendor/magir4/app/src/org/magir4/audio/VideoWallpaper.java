package org.magir4.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaPlayer;
import android.os.PowerManager;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.SurfaceHolder;

import java.io.IOException;

/** A looping video (res/raw/live_wallpaper, without sound) as live wallpaper; paused off screen and in power saving. */
public final class VideoWallpaper extends WallpaperService {
    @Override public Engine onCreateEngine() {
        return new Video();
    }

    private final class Video extends Engine {
        private MediaPlayer player;
        private boolean prepared;
        private final BroadcastReceiver powerSave = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                playOrPause();
            }
        };

        @Override public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            registerReceiver(powerSave, new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    RECEIVER_NOT_EXPORTED);
        }

        @Override public void onDestroy() {
            unregisterReceiver(powerSave);
            super.onDestroy();
        }

        @Override public void onSurfaceCreated(SurfaceHolder holder) {
            int video = getResources().getIdentifier("live_wallpaper", "raw", getPackageName());
            if (video == 0) return;
            player = new MediaPlayer();
            try (var file = getResources().openRawResourceFd(video)) {
                player.setDataSource(file);
                player.setSurface(holder.getSurface());
                player.setLooping(true);
                player.setOnPreparedListener(p -> {
                    p.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                    prepared = true;
                    // one frame even if it is to stay paused, else the wallpaper is black
                    p.start();
                    playOrPause();
                });
                player.prepareAsync();
            } catch (IOException | IllegalStateException e) {
                Log.w("Magir4Wallpaper", "Could not play the video", e);
            }
        }

        @Override public void onVisibilityChanged(boolean visible) {
            playOrPause();
        }

        private void playOrPause() {
            if (player == null || !prepared) return;
            if (isVisible() && !getSystemService(PowerManager.class).isPowerSaveMode()) player.start();
            else if (player.isPlaying()) player.pause();
        }

        @Override public void onSurfaceDestroyed(SurfaceHolder holder) {
            if (player != null) player.release();
            player = null;
            prepared = false;
        }
    }
}

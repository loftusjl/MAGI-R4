package org.magir4.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.util.Log;

import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;

/** How installing (or removing) the icon pack went. */
public final class InstallResult extends BroadcastReceiver {
    private static volatile SynchronousQueue<String> waiting;

    static void expect() {
        waiting = new SynchronousQueue<>();
    }

    /** @return null once installed, or why not. Not on the main thread: that is where the answer arrives. */
    static String await() {
        try {
            String answer = waiting.poll(120, TimeUnit.SECONDS);
            return answer == null ? "no answer" : answer.isEmpty() ? null : answer;
        } catch (InterruptedException e) {
            return "interrupted";
        }
    }

    @Override public void onReceive(Context c, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {   // without INSTALL_PACKAGES Android asks
            Intent ask = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        String problem = status == PackageInstaller.STATUS_SUCCESS ? ""
                : String.valueOf(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        if (!problem.isEmpty()) Log.w("Magir4Icons", "package installer: " + problem);
        SynchronousQueue<String> queue = waiting;
        if (queue != null) queue.offer(problem);
    }
}

#!/usr/bin/env python3
"""MAGI-R4 changes to frameworks/base (LineageOS 23.2). Edits a tree in place; `git diff` gives the patch.
usage: port_framework.py <frameworks/base>"""
import sys, os
base = sys.argv[1]
J = os.path.join(base, 'services/core/java/com/android/server')

def edit(rel, old, new, count=1):
    p = os.path.join(J, rel); s = open(p, encoding='utf-8').read()
    if s.count(old) != count:
        sys.exit('%s: expected %d of %r, found %d' % (rel, count, old[:60], s.count(old)))
    open(p, 'w', encoding='utf-8').write(s.replace(old, new))

def create(rel, text):
    open(os.path.join(J, rel), 'w', encoding='utf-8').write(text)

create('audio/MagiDac.java', '''package com.android.server.audio;

import android.media.AudioSystem;
import android.os.SystemProperties;

/**
 * MAGI-R4: the wired volume is set in the DAC (HiBy's "Plat Left/Right Playback Volume", 0..100, even values), so it
 * also works for bit-perfect playback. init writes the mixer when sys.magi.dac_l / _r change (magir4.rc).
 * persist.magi.lineout: full level, the user's volume left alone. persist.magi.balance: -10 (left) .. 10 (right).
 */
final class MagiDac {
    private MagiDac() {}

    static boolean handles(int streamType, int device) {
        return streamType == AudioSystem.STREAM_MUSIC
                && (device == AudioSystem.DEVICE_OUT_WIRED_HEADPHONE
                        || device == AudioSystem.DEVICE_OUT_WIRED_HEADSET);
    }

    static boolean lineOut() {
        return SystemProperties.getBoolean("persist.magi.lineout", false);
    }

    static void set(int percent) {
        final int balance = Math.max(-10, Math.min(10, SystemProperties.getInt("persist.magi.balance", 0)));
        int left = percent, right = percent;
        if (balance < 0) right = Math.round(percent * (10 + balance) / 10f);
        if (balance > 0) left = Math.round(percent * (10 - balance) / 10f);
        write("sys.magi.dac_l", left);
        write("sys.magi.dac_r", right);
    }

    private static void write(String key, int value) {
        final String even = Integer.toString(Math.max(0, Math.min(100, value)) & ~1);
        if (!even.equals(SystemProperties.get(key))) SystemProperties.set(key, even);
    }
}
''')

# every volume Android applies to a device goes through setStreamVolumeIndex
edit('audio/AudioService.java', '''        private void setStreamVolumeIndex(int index, int device) {
''', '''        private void setStreamVolumeIndex(int index, int device) {
            // MAGI-R4: wired music volume is done in the DAC; Android's own stays at full (see MagiDac)
            if (MagiDac.handles(mStreamType, device)) {
                if (MagiDac.lineOut()) {
                    MagiDac.set(100);
                    index = (mIndexMax + 5) / 10;
                } else if (index == 0) {
                    MagiDac.set(0);
                } else {
                    MagiDac.set(Math.round(index * 1000f / mIndexMax));
                    index = (mIndexMax + 5) / 10;
                }
            }
''')

create('policy/MagiHold.java', '''package com.android.server.policy;

import android.content.Context;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.view.InputDevice;
import android.view.KeyEvent;

/**
 * MAGI-R4: the hold switch on top of the player (gpio-keys SW_KEYPAD_SLIDE, switch bit set = locked: left).
 * persist.magi.hold_level: "media" locks play/pause, previous, next; "volume" (default) also volume; "all" power too.
 * persist.magi.hold_sleep (default true): the screen follows the switch. Only the R4's own buttons are filtered.
 */
public final class MagiHold {
    private static volatile boolean sLocked;

    private MagiHold() {}

    /** boot = the starting position: no sleep or wake. */
    public static void onSwitch(Context context, boolean locked, boolean boot) {
        if (locked == sLocked) return;
        sLocked = locked;
        if (boot || !SystemProperties.getBoolean("persist.magi.hold_sleep", true)) return;
        final PowerManager power = context.getSystemService(PowerManager.class);
        if (locked) {
            power.goToSleep(SystemClock.uptimeMillis());
        } else {
            power.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_UNKNOWN, "magi:hold");
        }
    }

    static boolean blocks(KeyEvent event, int keyCode) {
        if (!sLocked) return false;
        final InputDevice device = event.getDevice();
        final String name = device == null ? "" : device.getName();
        if (!name.equals("gpio-keys") && !name.equals("qpnp_pon")) return false;
        final boolean power = keyCode == KeyEvent.KEYCODE_POWER;
        final boolean volume = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE;
        switch (SystemProperties.get("persist.magi.hold_level", "volume")) {
            case "media": return !power && !volume;
            case "all": return true;
            default: return !power;
        }
    }
}
''')

p = os.path.join(J, 'policy/PhoneWindowManager.java'); s = open(p, encoding='utf-8').read()
i = s.index('    public int interceptKeyBeforeQueueing(KeyEvent event, int policyFlags) {\n')
first = '        final int keyCode = event.getKeyCode();\n'
j = s.index(first, i) + len(first)
assert j - i < 250
s = s[:j] + '        if (MagiHold.blocks(event, keyCode)) return 0;   // MAGI-R4 hold switch: no action, no wake\n' + s[j:]
open(p, 'w', encoding='utf-8').write(s)

edit('input/InputManagerService.java', '''        if ((switchMask & SW_CAMERA_LENS_COVER_BIT) != 0) {
''', '''        if ((switchMask & SW_KEYPAD_SLIDE_BIT) != 0) {   // MAGI-R4: the hold switch
            com.android.server.policy.MagiHold.onSwitch(mContext,
                    (switchValues & SW_KEYPAD_SLIDE_BIT) != 0, false /* boot */);
        }

        if ((switchMask & SW_CAMERA_LENS_COVER_BIT) != 0) {
''')
edit('input/InputManagerService.java', '''        // Set the HW mic toggle switch state
''', '''        // MAGI-R4: the hold switch's starting position
        if (getSwitchState(-1 /* deviceId */, InputDevice.SOURCE_ANY, SW_KEYPAD_SLIDE) == KEY_STATE_DOWN) {
            com.android.server.policy.MagiHold.onSwitch(mContext, true, true /* boot */);
        }
        // Set the HW mic toggle switch state
''')

# ---- wired outputs, registered as HiBy's own system does (method from SongateOS's apply_wired.py, see NOTICE) ----
rel = 'WiredAccessoryManager.java'
edit(rel, 'import android.os.PowerManager.WakeLock;\n',
     'import android.os.PowerManager.WakeLock;\nimport android.os.SystemProperties;\n')
edit(rel, 'import java.util.Locale;\n', 'import java.util.Locale;\nimport java.util.Objects;\n')
edit(rel, '''        } else {
            mObserver.init();
        }
    }
''', '''        } else {
            mObserver.init();
        }
        magiInit();
    }
''')
edit(rel, '''            int headsetState, int prevHeadsetState, String headsetNameAddr) {
        if ((headsetState & headset) != (prevHeadsetState & headset)) {
''', '''            int headsetState, int prevHeadsetState, String headsetNameAddr) {
        // MAGI-R4: the analog outputs are registered by magiUpdateLocked, with the output's name as the address
        if ((headset & (BIT_HEADSET | BIT_HEADSET_NO_MIC | BIT_LINEOUT)) != 0
                && headsetNameAddr.startsWith(NAME_H2W)) {
            if ((headsetState & headset) != (prevHeadsetState & headset)) magiUpdateLocked();
            return;
        }
        if ((headsetState & headset) != (prevHeadsetState & headset)) {
''')
edit(rel, '\n    private String switchCodeToString(int switchValues, int switchMask) {', '''
    // MAGI-R4: every analog output is a wired headphone whose address ("Headphone" 3.5 mm, "Balance" 4.4 mm) the
    // policy manager sends to HiBy's HAL, which drives that output. One at a time, the 4.4 mm first.
    private String mMagiOutput;

    private static int magiRead(String path) {
        try (FileReader f = new FileReader(path)) {
            char[] b = new char[16];
            int n = f.read(b, 0, b.length);
            return n > 0 ? Integer.parseInt(new String(b, 0, n).trim()) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private void magiUpdateLocked() {
        final String want = magiRead("/sys/class/switch/balance/state") > 0 ? "Balance"
                : magiRead("/sys/class/switch/h2w/state") > 0 ? "Headphone" : null;
        if (Objects.equals(want, mMagiOutput)) return;
        Slog.i(TAG, "MAGI-R4 wired output " + mMagiOutput + " -> " + want);
        // line out never carries over to whatever is plugged in next
        SystemProperties.set("persist.magi.lineout", "false");
        if (mMagiOutput != null) {
            mAudioManager.setWiredDeviceConnectionState(AudioManager.DEVICE_OUT_WIRED_HEADPHONE, 0,
                    mMagiOutput, "HiBy R4 " + mMagiOutput);
        }
        if (want != null) {
            mAudioManager.setWiredDeviceConnectionState(AudioManager.DEVICE_OUT_WIRED_HEADPHONE, 1,
                    want, "HiBy R4 " + want);
        }
        mMagiOutput = want;
    }

    private final UEventObserver mMagiBalanceObserver = new UEventObserver() {
        @Override
        public void onUEvent(UEventObserver.UEvent event) {
            synchronized (mLock) {
                magiUpdateLocked();
            }
        }
    };

    private void magiInit() {
        mMagiBalanceObserver.startObserving("DEVPATH=/devices/virtual/switch/balance");
        synchronized (mLock) {
            magiUpdateLocked();
        }
    }

    private String switchCodeToString(int switchValues, int switchMask) {''')
print('ported')

# ---- line out / balance re-apply ----
edit('audio/AudioService.java', '    public void onSystemReady() {\n        mSystemReady = true;\n',
     '    public void onSystemReady() {\n        mSystemReady = true;\n        // MAGI-R4: line out or balance changed: work the wired volume out again (see MagiDac)\n        mContentResolver.registerContentObserver(Settings.Global.getUriFor("magi_audio_refresh"), false,\n                new android.database.ContentObserver(mAudioHandler) {\n                    @Override\n                    public void onChange(boolean selfChange) {\n                        synchronized (mVolumeStateLock) {\n                            getVssForStreamOrDefault(AudioSystem.STREAM_MUSIC).applyDeviceVolume_syncVSS(\n                                    getDeviceForStream(AudioSystem.STREAM_MUSIC));\n                        }\n                    }\n                });\n')

# ---- line out locks the volume; balance left to Android ----
edit('audio/MagiDac.java', '    static void set(int percent) {\n        final int balance = Math.max(-10, Math.min(10, SystemProperties.getInt("persist.magi.balance", 0)));\n        int left = percent, right = percent;\n        if (balance < 0) right = Math.round(percent * (10 + balance) / 10f);\n        if (balance > 0) left = Math.round(percent * (10 - balance) / 10f);\n        write("sys.magi.dac_l", left);\n        write("sys.magi.dac_r", right);\n    }\n\n',
     '    static void set(int percent) {\n        // both channels together: balance is Android\'s own (the DAC\'s two levels don\'t work apart)\n        write("sys.magi.dac_l", percent);\n        write("sys.magi.dac_r", percent);\n    }\n\n')
edit('audio/MagiDac.java', " * persist.magi.lineout: full level, the user's volume left alone. persist.magi.balance: -10 (left) .. 10 (right).",
     ' * persist.magi.lineout: full level, the volume keys and slider do nothing.')
edit('audio/AudioService.java', '        ensureValidDirection(direction);\n        ensureValidStreamType(streamType);\n\n        boolean isMuteAdjust = isMuteAdjust(direction);\n',
     '        ensureValidDirection(direction);\n        ensureValidStreamType(streamType);\n        if (magiLineOutLocks(streamType)) {\n            return;\n        }\n\n        boolean isMuteAdjust = isMuteAdjust(direction);\n')
edit('audio/AudioService.java', '        ensureValidStreamType(streamType);\n        int streamTypeAlias = sStreamVolumeAlias.get(streamType, /*valueIfKeyNotFound*/-1);\n        if (streamTypeAlias == -1) {\n            Log.e(TAG, "setStreamVolume: no stream vol alias',
     '        ensureValidStreamType(streamType);\n        if (magiLineOutLocks(streamType)) {\n            return;\n        }\n        int streamTypeAlias = sStreamVolumeAlias.get(streamType, /*valueIfKeyNotFound*/-1);\n        if (streamTypeAlias == -1) {\n            Log.e(TAG, "setStreamVolume: no stream vol alias')
edit('audio/AudioService.java', '    public void onSystemReady() {\n',
     '    /** MAGI-R4: on line out the volume is fixed, so keys and sliders do nothing and no volume panel appears. */\n    private boolean magiLineOutLocks(int streamType) {\n        return MagiDac.lineOut()\n                && sStreamVolumeAlias.get(streamType, -1) == AudioSystem.STREAM_MUSIC\n                && MagiDac.handles(AudioSystem.STREAM_MUSIC, getDeviceForStream(AudioSystem.STREAM_MUSIC));\n    }\n\n    public void onSystemReady() {\n')
edit('audio/AudioService.java', '                    public void onChange(boolean selfChange) {\n                        synchronized (mVolumeStateLock) {',
     '                    public void onChange(boolean selfChange) {\n                        // balance is Android\'s own master balance, -1 (left) .. 1 (right)\n                        Settings.System.putFloatForUser(mContentResolver, Settings.System.MASTER_BALANCE,\n                                Math.max(-10, Math.min(10,\n                                        SystemProperties.getInt("persist.magi.balance", 0))) / 10f,\n                                UserHandle.USER_CURRENT);\n                        synchronized (mVolumeStateLock) {')

# ---- charging light ----
edit('BatteryService.java', '        mPlugType = plugType(mHealthInfo);\n',
     '        mPlugType = plugType(mHealthInfo);\n\n        // MAGI-R4: HiBy\'s light rules show a charging pattern, but HiBy\'s framework was what told them when\n        String magiCharging =\n                mHealthInfo.batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING ? "yes" : "no";\n        if (!magiCharging.equals(SystemProperties.get("sys.magi.charging"))) {\n            SystemProperties.set("sys.magi.charging", magiCharging);\n        }\n')

# ---- volume steps, USB audio charging guard (MagiUsbCharge.java is in the patch) ----
edit('audio/AudioService.java', '        int maxMusicVolume = SystemProperties.getInt("ro.config.media_vol_steps", -1);\n',
     '        // MAGI-R4: 50 media volume steps unless chosen otherwise (fine control for listening)\n        int maxMusicVolume = SystemProperties.getInt("persist.magi.vol_steps",\n                SystemProperties.getInt("ro.config.media_vol_steps", 50));\n')

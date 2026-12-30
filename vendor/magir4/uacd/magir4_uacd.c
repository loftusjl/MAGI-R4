/*
 * magir4-uacd: open replacement for HiBy's closed /system/bin/usbaudio (R4 as a USB DAC).
 *
 * The vendor init.qcom.usb.rc builds a UAC2 gadget when sys.usb.config=audio[_nopower]. HiBy's kernel hands the
 * computer's playback stream to /dev/uac_sa (see run_hiby). This daemon reads it and plays it through Android
 * (AAudio), so it reaches the HiBy audio HAL, its DSP (MSEB/PEQ) and the R4's DAC.
 *
 *   magir4-uacd [--source hiby[:DEV] | alsa[:CARD,DEV] | file:IN.wav | tone:HZ]
 *               [--sink aaudio | file:OUT.wav | alsa:C,D | null]
 *               [--rate HZ] [--bits 16|24|32] [--channels N] [--seconds S] [--pidfile P] [--log L] [--probe]
 *
 * Status: sys.magi.uac_rate, sys.magi.uac_bits, sys.magi.uacd.state
 * (waiting|idle|playing|error|stopped). On exit a JSON summary (frames, peak, crc32 of the sink bytes) goes to
 * stdout, which the test harness compares against the input. The alsa source (a mainline kernel's UAC2Gadget card)
 * and alsa:C,D sink only serve the VM tests.
 */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <glob.h>
#include <math.h>
#include <signal.h>
#include <sound/asound.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <time.h>
#include <unistd.h>
#ifdef __ANDROID__
#include <aaudio/AAudio.h>
#include <sys/system_properties.h>
#endif

#define MAX_CH 8
#define PERIOD_FRAMES 480
#define READ_PERIODS 2 /* 20 ms per blocking capture read */

static volatile sig_atomic_t stop_flag;
/* set while AAudio's open waits on audioserver: a stop signal must end the process, not just raise stop_flag */
static volatile sig_atomic_t in_blocking_open;
static FILE *log_fp;

static void logmsg(const char *fmt, ...) {
    FILE *f = log_fp ? log_fp : stderr;
    time_t t = time(NULL);
    char ts[32];
    strftime(ts, sizeof ts, "%F %T", localtime(&t));
    fprintf(f, "%s ", ts);
    va_list ap;
    va_start(ap, fmt);
    vfprintf(f, fmt, ap);
    va_end(ap);
    fputc('\n', f);
    fflush(f);
}

static void setprop(const char *k, const char *v) {
#ifdef __ANDROID__
    __system_property_set(k, v);
#else
    (void)k; (void)v;
#endif
}

static void setprop_int(const char *k, long v) {
    char b[24];
    snprintf(b, sizeof b, "%ld", v);
    setprop(k, b);
}

static int64_t now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

/* ---- format ---------------------------------------------------------------------------------------------- */

typedef struct {
    int rate, bytes, channels; /* bytes per source sample: 2, 3 (packed 24) or 4 */
} fmt_t;

/* Sink samples are 16-bit for 16-bit sources, otherwise 32-bit (24-bit is left-justified). */
static int out_bytes(const fmt_t *f) { return f->bytes == 2 ? 2 : 4; }

static size_t convert(const fmt_t *f, const uint8_t *in, size_t frames, uint8_t *out) {
    size_t n = frames * f->channels;
    if (f->bytes != 3) {
        memcpy(out, in, n * f->bytes);
        return n * f->bytes;
    }
    int32_t *o = (int32_t *)out;
    for (size_t i = 0; i < n; i++, in += 3) {
        o[i] = (int32_t)((uint32_t)in[0] << 8 | (uint32_t)in[1] << 16 | (uint32_t)in[2] << 24);
    }
    return n * 4;
}

/* ---- stats ----------------------------------------------------------------------------------------------- */

static uint32_t crc_table[256];
static void crc_init(void) {
    for (uint32_t i = 0; i < 256; i++) {
        uint32_t c = i;
        for (int k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320u ^ (c >> 1) : c >> 1;
        crc_table[i] = c;
    }
}

typedef struct {
    uint64_t frames;
    uint32_t crc;
    double peak[MAX_CH];
    int xruns, reopens;
} stats_t;

static void account(stats_t *s, const fmt_t *f, const uint8_t *out, size_t frames) {
    int ob = out_bytes(f);
    size_t bytes = frames * f->channels * ob;
    uint32_t c = ~s->crc;
    for (size_t i = 0; i < bytes; i++) c = crc_table[(c ^ out[i]) & 0xFF] ^ (c >> 8);
    s->crc = ~c;
    for (size_t i = 0; i < frames; i++) {
        for (int ch = 0; ch < f->channels && ch < MAX_CH; ch++) {
            double v = ob == 2 ? ((const int16_t *)out)[i * f->channels + ch] / 32768.0
                               : ((const int32_t *)out)[i * f->channels + ch] / 2147483648.0;
            v = fabs(v);
            if (v > s->peak[ch]) s->peak[ch] = v;
        }
    }
    s->frames += frames;
}

/* ---- WAV ------------------------------------------------------------------------------------------------- */

static uint32_t rd32(const uint8_t *p) { return p[0] | p[1] << 8 | p[2] << 16 | (uint32_t)p[3] << 24; }

static FILE *wav_open_read(const char *path, fmt_t *f) {
    FILE *fp = fopen(path, "rb");
    uint8_t h[12], ch[8];
    if (!fp || fread(h, 1, 12, fp) != 12 || memcmp(h, "RIFF", 4) || memcmp(h + 8, "WAVE", 4)) goto bad;
    int have_fmt = 0;
    while (fread(ch, 1, 8, fp) == 8) {
        uint32_t len = rd32(ch + 4);
        if (!memcmp(ch, "fmt ", 4)) {
            uint8_t b[40];
            if (len < 16 || len > sizeof b || fread(b, 1, len, fp) != len) goto bad;
            f->channels = b[2] | b[3] << 8;
            f->rate = (int)rd32(b + 4);
            f->bytes = (b[14] | b[15] << 8) / 8;
            have_fmt = 1;
        } else if (!memcmp(ch, "data", 4)) {
            if (!have_fmt || f->bytes < 2 || f->bytes > 4 || f->channels < 1 || f->channels > MAX_CH) goto bad;
            return fp;
        } else if (fseek(fp, len + (len & 1), SEEK_CUR)) {
            goto bad;
        }
    }
bad:
    if (fp) fclose(fp);
    return NULL;
}

static void wr32(FILE *fp, uint32_t v) {
    uint8_t b[4] = {v, v >> 8, v >> 16, v >> 24};
    fwrite(b, 1, 4, fp);
}
static void wr16(FILE *fp, unsigned v) {
    uint8_t b[2] = {v, v >> 8};
    fwrite(b, 1, 2, fp);
}

static void wav_header(FILE *fp, const fmt_t *f, uint32_t data_bytes) {
    int ob = out_bytes(f);
    fseek(fp, 0, SEEK_SET);
    fwrite("RIFF", 1, 4, fp);
    wr32(fp, 36 + data_bytes);
    fwrite("WAVEfmt ", 1, 8, fp);
    wr32(fp, 16);
    wr16(fp, 1);
    wr16(fp, f->channels);
    wr32(fp, f->rate);
    wr32(fp, f->rate * f->channels * ob);
    wr16(fp, f->channels * ob);
    wr16(fp, ob * 8);
    fwrite("data", 1, 4, fp);
    wr32(fp, data_bytes);
}

static int tinyalsa_load(void);
static void *alsa_play_open(int card, int dev, const fmt_t *f);
static int alsa_play_write(void *pcm, const void *buf, unsigned bytes);
static void alsa_play_close(void *pcm);

/* ---- sinks ----------------------------------------------------------------------------------------------- */

typedef struct {
    int kind; /* 0 null, 1 file, 2 aaudio, 3 alsa playback */
    const char *path;
    int card, dev;
    void *pcm;
    FILE *fp;
    uint64_t bytes;
    fmt_t fmt;
    int open;
#ifdef __ANDROID__
    AAudioStream *as;
#endif
} sink_t;

static int sink_open(sink_t *s, const fmt_t *f) {
    s->fmt = *f;
    s->bytes = 0;
    if (s->kind == 1) {
        s->fp = fopen(s->path, "wb");
        if (!s->fp) return logmsg("sink: cannot write %s: %s", s->path, strerror(errno)), -1;
        wav_header(s->fp, f, 0);
    }
    if (s->kind == 3) {
        s->pcm = alsa_play_open(s->card, s->dev, f);
        if (!s->pcm) return -1;
    }
#ifdef __ANDROID__
    if (s->kind == 2) {
        AAudioStreamBuilder *b;
        if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return -1;
        AAudioStreamBuilder_setDirection(b, AAUDIO_DIRECTION_OUTPUT);
        AAudioStreamBuilder_setSampleRate(b, f->rate);
        AAudioStreamBuilder_setChannelCount(b, f->channels);
        AAudioStreamBuilder_setFormat(b, out_bytes(f) == 2 ? AAUDIO_FORMAT_PCM_I16 : AAUDIO_FORMAT_PCM_I32);
        AAudioStreamBuilder_setUsage(b, AAUDIO_USAGE_MEDIA);
        AAudioStreamBuilder_setContentType(b, AAUDIO_CONTENT_TYPE_MUSIC);
        AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
        in_blocking_open = 1;
        aaudio_result_t r = AAudioStreamBuilder_openStream(b, &s->as);
        in_blocking_open = 0;
        AAudioStreamBuilder_delete(b);
        if (r != AAUDIO_OK) return logmsg("sink: AAudio open failed: %s", AAudio_convertResultToText(r)), -1;
        r = AAudioStream_requestStart(s->as);
        if (r != AAUDIO_OK) {
            logmsg("sink: AAudio start failed: %s", AAudio_convertResultToText(r));
            AAudioStream_close(s->as);
            return -1;
        }
        logmsg("sink: AAudio %d Hz %d ch %s (stream rate %d)", f->rate, f->channels,
               out_bytes(f) == 2 ? "i16" : "i32", AAudioStream_getSampleRate(s->as));
    }
#else
    if (s->kind == 2) return logmsg("sink: AAudio needs an Android build"), -1;
#endif
    s->open = 1;
    return 0;
}

static int sink_write(sink_t *s, const uint8_t *buf, size_t frames) {
    size_t bytes = frames * s->fmt.channels * out_bytes(&s->fmt);
    if (s->kind == 1 && fwrite(buf, 1, bytes, s->fp) != bytes) return -1;
    if (s->kind == 3 && alsa_play_write(s->pcm, buf, (unsigned)bytes)) return -1;
#ifdef __ANDROID__
    if (s->kind == 2) {
        aaudio_result_t r = AAudioStream_write(s->as, buf, (int32_t)frames, 500000000LL);
        if (r < 0) return logmsg("sink: write failed: %s", AAudio_convertResultToText(r)), -1;
    }
#endif
    s->bytes += bytes;
    return 0;
}

static void sink_close(sink_t *s) {
    if (!s->open) return;
    if (s->kind == 1) {
        wav_header(s->fp, &s->fmt, (uint32_t)s->bytes);
        fclose(s->fp);
    }
    if (s->kind == 3) alsa_play_close(s->pcm);
#ifdef __ANDROID__
    if (s->kind == 2) {
        AAudioStream_requestStop(s->as);
        AAudioStream_close(s->as);
    }
#endif
    s->open = 0;
}

/* ---- ALSA through the system libtinyalsa (not in the NDK, so loaded at run time) ------------------------- */

struct pcm_config_t {
    unsigned channels, rate, period_size, period_count;
    int format;
    unsigned start_threshold, stop_threshold, silence_threshold, silence_size;
    int avail_min;
    unsigned reserved[16];
};
enum { PCM_IN = 0x10000000, FMT_S16 = 0, FMT_S32 = 1, FMT_S24_3 = 4 };

static struct {
    void *(*pcm_open)(unsigned, unsigned, unsigned, struct pcm_config_t *);
    int (*pcm_is_ready)(void *);
    const char *(*pcm_get_error)(void *);
    int (*pcm_start)(void *);
    int (*pcm_ioctl)(void *, int, ...);
    int (*pcm_write)(void *, const void *, unsigned);
    int (*pcm_close)(void *);
    void *(*mixer_open)(unsigned);
    void *(*mixer_get_ctl_by_name)(void *, const char *);
    int (*mixer_ctl_get_value)(void *, unsigned);
    void (*mixer_close)(void *);
} ta;

static int tinyalsa_load(void) {
    if (ta.pcm_open) return 0;
    void *h = dlopen("libtinyalsa.so", RTLD_NOW);
    if (!h) return logmsg("alsa: %s", dlerror()), -1;
#define SYM(n) if (!(*(void **)&ta.n = dlsym(h, #n))) return logmsg("alsa: missing %s", #n), -1
    SYM(pcm_open); SYM(pcm_is_ready); SYM(pcm_get_error); SYM(pcm_start); SYM(pcm_ioctl); SYM(pcm_write);
    SYM(pcm_close); SYM(mixer_open); SYM(mixer_get_ctl_by_name); SYM(mixer_ctl_get_value); SYM(mixer_close);
#undef SYM
    return 0;
}

/* Playback side (sink alsa:C,D). Sink samples are i16 or i32, so open the card as S16_LE or S32_LE. */
static void *alsa_play_open(int card, int dev, const fmt_t *f) {
    if (tinyalsa_load()) return NULL;
    struct pcm_config_t cfg = {0};
    cfg.channels = f->channels;
    cfg.rate = f->rate;
    cfg.period_size = PERIOD_FRAMES;
    cfg.period_count = 16; /* test-only sink: a short ring underruns in the VM and back-pressures capture */
    cfg.format = out_bytes(f) == 2 ? FMT_S16 : FMT_S32;
    void *pcm = ta.pcm_open(card, dev, 0, &cfg);
    if (!pcm || !ta.pcm_is_ready(pcm)) {
        logmsg("sink: open alsa %d,%d: %s", card, dev, pcm ? ta.pcm_get_error(pcm) : "?");
        if (pcm) ta.pcm_close(pcm);
        return NULL;
    }
    logmsg("sink: alsa %d,%d %d Hz %d ch", card, dev, f->rate, f->channels);
    return pcm;
}

static int alsa_play_write(void *pcm, const void *buf, unsigned bytes) {
    if (ta.pcm_write(pcm, buf, bytes) == 0) return 0;
    logmsg("sink: alsa write: %s", ta.pcm_get_error(pcm));
    return -1;
}

static void alsa_play_close(void *pcm) { ta.pcm_close(pcm); }

/* The gadget's capture card is the one /proc/asound/cards names UAC2 gadget (id "UAC2Gadget"). */
static int find_gadget_card(void) {
    FILE *fp = fopen("/proc/asound/cards", "r");
    char line[256];
    int card = -1;
    while (fp && fgets(line, sizeof line, fp)) {
        int n;
        if (sscanf(line, " %d [", &n) == 1 && (strcasestr(line, "UAC2Gadget") || strcasestr(line, "UAC2_Gadget"))) {
            card = n;
            break;
        }
    }
    if (fp) fclose(fp);
    return card;
}

static int read_int_file(const char *pattern, int def) {
    glob_t g;
    int v = def;
    if (glob(pattern, 0, NULL, &g) == 0 && g.gl_pathc > 0) {
        FILE *fp = fopen(g.gl_pathv[0], "r");
        if (fp) {
            if (fscanf(fp, "%d", &v) != 1) v = def;
            fclose(fp);
        }
    }
    globfree(&g);
    return v;
}

/* The gadget's "Capture Rate" control, kept open for a whole stream: opening a mixer enumerates every control, which
 * is far too slow to repeat inside the capture loop. */
typedef struct { void *mixer, *ctl; } rate_ctl_t;

static rate_ctl_t rate_ctl_open(int card) {
    rate_ctl_t rc = {0};
    if (ta.mixer_open && (rc.mixer = ta.mixer_open(card))) {
        rc.ctl = ta.mixer_get_ctl_by_name(rc.mixer, "Capture Rate");
        if (!rc.ctl) ta.mixer_close(rc.mixer), rc.mixer = NULL;
    }
    return rc;
}

static int rate_ctl_get(rate_ctl_t *rc) { return rc->ctl ? ta.mixer_ctl_get_value(rc->ctl, 0) : 0; }

static void rate_ctl_close(rate_ctl_t *rc) {
    if (rc->mixer) ta.mixer_close(rc->mixer);
    rc->mixer = rc->ctl = NULL;
}

static int live_rate(int card) {
    if (!ta.mixer_open) return 0;
    void *m = ta.mixer_open(card);
    if (!m) return 0;
    void *c = ta.mixer_get_ctl_by_name(m, "Capture Rate");
    int r = c ? ta.mixer_ctl_get_value(c, 0) : 0;
    ta.mixer_close(m);
    return r;
}

/* Gadget stream format: configfs uac2 attributes, then the kernel's "Capture Rate" control (newer u_audio). */
static void gadget_format(int card, fmt_t *f) {
    int rate = read_int_file("/config/usb_gadget/*/functions/uac2.*/c_srate", 0);
    int ss = read_int_file("/config/usb_gadget/*/functions/uac2.*/c_ssize", 0);
    int mask = read_int_file("/config/usb_gadget/*/functions/uac2.*/c_chmask", 0);
    if (rate > 0) f->rate = rate;
    if (ss >= 2 && ss <= 4) f->bytes = ss;
    if (mask > 0) f->channels = __builtin_popcount(mask);
    int r = live_rate(card);
    if (r > 0) f->rate = r;
}

/* ---- main loops ------------------------------------------------------------------------------------------ */

static void on_signal(int s) {
    if (stop_flag || in_blocking_open) _exit(128 + s); /* second signal, or stuck in a blocking open */
    stop_flag = 1;
}

static void publish(const char *state, const fmt_t *f) {
    setprop("sys.magi.uacd.state", state);
    if (f) {
        setprop_int("sys.magi.uac_rate", f->rate);
        setprop_int("sys.magi.uac_bits", f->bytes * 8);
    }
}

/* Reads the gadget capture card and plays it until stopped. Reopens on rate change, xrun or unplug. */
static int run_alsa(int card, int device, fmt_t want, sink_t *sink, stats_t *st, double seconds) {
    if (tinyalsa_load()) return 1;
    static uint8_t in[READ_PERIODS * PERIOD_FRAMES * MAX_CH * 4], out[READ_PERIODS * PERIOD_FRAMES * MAX_CH * 4];
    int64_t deadline = seconds > 0 ? now_ms() + (int64_t)(seconds * 1000) : INT64_MAX;
    while (!stop_flag && now_ms() < deadline) {
        int c = card >= 0 ? card : find_gadget_card();
        if (c < 0) {
            publish("waiting", NULL);
            usleep(500000);
            continue;
        }
        fmt_t f = want;
        gadget_format(c, &f);
        struct pcm_config_t cfg = {0};
        cfg.channels = f.channels;
        cfg.rate = f.rate;
        cfg.period_size = PERIOD_FRAMES;
        cfg.format = f.bytes == 2 ? FMT_S16 : f.bytes == 3 ? FMT_S24_3 : FMT_S32;
        /* As deep a ring as the driver allows: headroom for scheduling stalls that adds no latency, because periods are
         * read as soon as they land. */
        void *pcm = NULL;
        for (unsigned n = 32; n >= 4; n /= 2) {
            if (pcm) ta.pcm_close(pcm);
            cfg.period_count = n;
            /* tinyalsa's capture default is 10x the ring, which lets shorter overruns overwrite audio unreported */
            cfg.stop_threshold = n * PERIOD_FRAMES;
            pcm = ta.pcm_open(c, device, PCM_IN, &cfg);
            if (pcm && ta.pcm_is_ready(pcm)) break;
        }
        if (!pcm || !ta.pcm_is_ready(pcm)) {
            logmsg("alsa: open card %d: %s", c, pcm ? ta.pcm_get_error(pcm) : "?");
            if (pcm) ta.pcm_close(pcm);
            publish("error", NULL);
            usleep(1000000);
            continue;
        }
        logmsg("alsa: card %d dev %d %d Hz %d-bit %d ch, %u periods", c, device, f.rate, f.bytes * 8, f.channels, cfg.period_count);
        publish("idle", &f);
        ta.pcm_start(pcm);
        int64_t last_rate_check = now_ms();
        rate_ctl_t rc = rate_ctl_open(c);
        unsigned chunk = READ_PERIODS * PERIOD_FRAMES;
        while (!stop_flag && now_ms() < deadline) {
            /* Blocking reads, as tinycap does: poll() wakeups are unreliable on some drivers (virtio-snd capture never
             * signals) and per-wakeup overhead made the reader fall behind. When the host stops streaming the read
             * stalls until ALSA's own timeout fails it, which is handled as idle below. The ioctl is issued directly
             * because tinyalsa's pcm_read silently restarts after an overrun. */
            struct snd_xferi x = {.buf = in, .frames = chunk};
            int rr = ta.pcm_ioctl(pcm, SNDRV_PCM_IOCTL_READI_FRAMES, &x) ? -errno : 0;
            int64_t t = now_ms();
            if (rr == -EPIPE) {
                st->xruns++;
                logmsg("alsa: capture overrun");
                if (!ta.pcm_ioctl(pcm, SNDRV_PCM_IOCTL_PREPARE, NULL) && !ta.pcm_ioctl(pcm, SNDRV_PCM_IOCTL_START, NULL))
                    continue;
                rr = -errno;
            }
            if (rr) {
                if (rr == -ENODEV) {
                    logmsg("alsa: card %d gone", c);
                } else {
                    logmsg("alsa: read stalled or failed: %s", strerror(-rr));
                }
                break;
            }
            if (t - last_rate_check > 250) {
                last_rate_check = t;
                int r = rate_ctl_get(&rc);
                if (r > 0 && r != f.rate) {
                    logmsg("alsa: host switched to %d Hz", r);
                    break;
                }
            }
            if (!sink->open) {
                if (sink_open(sink, &f)) {
                    usleep(500000);
                    continue;
                }
                publish("playing", &f);
            }
            unsigned got = (unsigned)x.result; /* short when an overrun hits mid-read */
            convert(&f, in, got, out);
            account(st, &f, out, got);
            if (sink_write(sink, out, got)) sink_close(sink);
        }
        rate_ctl_close(&rc);
        ta.pcm_close(pcm);
        sink_close(sink);
        st->reopens++;
    }
    return 0;
}

/*
 * HiBy's kernel replaces the UAC2 function's ALSA card with its own /dev/uac_sa (what stock usbaudio reads):
 * ioctl 0 gives an int that is > 0 while the computer streams; ioctl 1 gives {mode (2 = native DSD), rate (bit 31
 * flags a new stream), source bits}; read() returns S32_LE stereo, 0 when nothing is queued yet, and fails when the
 * stream stops or changes. Seen by disassembling /system/bin/usbaudio; the device exists only once the gadget
 * function is linked.
 */
enum { HIBY_UAC_READY = 0, HIBY_UAC_PARAMS = 1, HIBY_UAC_DSD = 2 };

static int hiby_ready(int fd) {
    int ready = 0;
    return ioctl(fd, HIBY_UAC_READY, &ready) ? -errno : ready > 0;
}

/* DSD-over-PCM played as PCM is a loud buzz: every frame's top byte is one of the two DoP markers. */
static int is_dop(const uint8_t *s32, size_t frames) {
    for (size_t i = 0; i < frames; i++) {
        uint8_t m = s32[i * 8 + 3];
        if ((m != 0x05 && m != 0xFA) || s32[i * 8 + 7] != m) return 0;
    }
    return frames > 1;
}

static int run_hiby(const char *dev, sink_t *sink, stats_t *st, double seconds) {
    int64_t deadline = seconds > 0 ? now_ms() + (int64_t)(seconds * 1000) : INT64_MAX;
    int fd = -1;
    while (!stop_flag && now_ms() < deadline) {
        if (fd < 0 && (fd = open(dev, O_RDONLY)) < 0) {
            publish("waiting", NULL);
            usleep(500000);
            continue;
        }
        int r = hiby_ready(fd);
        if (r <= 0) {
            if (r == -ENODEV) close(fd), fd = -1;
            publish("idle", NULL);
            usleep(20000);
            continue;
        }
        int p[3] = {0};
        fmt_t f = {0, 4, 2};
        if (ioctl(fd, HIBY_UAC_PARAMS, p) == 0) f.rate = p[1] & 0x7fffffff;
        if (p[0] == HIBY_UAC_DSD || f.rate < 8000 || f.rate > 768000) {
            logmsg("hiby: unsupported stream (mode %d, %d Hz)", p[0], f.rate);
            usleep(500000);
            continue;
        }
        size_t size = (size_t)(f.rate / 100) * 8; /* 10 ms, as stock reads */
        uint8_t *buf = malloc(size);
        if (!buf) return 1;
        logmsg("hiby: %d Hz, %d-bit source", f.rate, p[2]);
        int64_t last_data = now_ms();
        int dop_logged = 0;
        while (!stop_flag && now_ms() < deadline) {
            ssize_t n = read(fd, buf, size);
            if (n < 0) {
                logmsg("hiby: stream stopped or changed: %s", strerror(errno));
                break;
            }
            if (n == 0) {
                if (now_ms() - last_data > 1000 && hiby_ready(fd) <= 0) break;
                usleep(1000);
                continue;
            }
            last_data = now_ms();
            size_t frames = (size_t)n / 8;
            if (is_dop(buf, frames)) {
                if (!dop_logged++) logmsg("hiby: DSD over PCM is not supported, muting");
                memset(buf, 0, frames * 8);
            }
            if (!sink->open) {
                if (sink_open(sink, &f)) {
                    usleep(500000);
                    continue;
                }
                publish("playing", &f);
                if (p[2] == 16 || p[2] == 24 || p[2] == 32) setprop_int("sys.magi.uac_bits", p[2]);
            }
            account(st, &f, buf, frames);
            if (sink_write(sink, buf, frames)) sink_close(sink);
        }
        free(buf);
        sink_close(sink);
        st->reopens++;
    }
    if (fd >= 0) close(fd);
    return 0;
}

/* File or tone source: deterministic input for host, VM and on-device tests. */
static int run_generated(const char *src, fmt_t f, double seconds, sink_t *sink, stats_t *st) {
    FILE *fp = NULL;
    double hz = 0;
    if (!strncmp(src, "file:", 5)) {
        fp = wav_open_read(src + 5, &f);
        if (!fp) return logmsg("source: %s is not a 16/24/32-bit PCM WAV", src + 5), 1;
    } else {
        hz = atof(src + 5);
        f.bytes = 2;
    }
    if (sink_open(sink, &f)) return 1;
    publish("playing", &f);
    static uint8_t in[PERIOD_FRAMES * MAX_CH * 4], out[PERIOD_FRAMES * MAX_CH * 4];
    uint64_t total = fp ? UINT64_MAX : (uint64_t)(seconds * f.rate), n = 0;
    while (!stop_flag && n < total) {
        size_t frames = PERIOD_FRAMES;
        if (fp) {
            frames = fread(in, (size_t)f.bytes * f.channels, PERIOD_FRAMES, fp);
            if (frames == 0) break;
        } else {
            if (total - n < frames) frames = total - n;
            for (size_t i = 0; i < frames; i++) {
                int16_t v = (int16_t)lrint(16383.0 * sin(2 * M_PI * hz * (double)(n + i) / f.rate));
                for (int ch = 0; ch < f.channels; ch++) memcpy(in + (i * f.channels + ch) * 2, &v, 2);
            }
        }
        convert(&f, in, frames, out);
        account(st, &f, out, frames);
        if (sink_write(sink, out, frames)) break;
        n += frames;
    }
    if (fp) fclose(fp);
    sink_close(sink);
    return 0;
}

/* RE helper: what the kernel and configfs say about the gadget, for the test harness. */
static int probe(void) {
    tinyalsa_load();
    int c = find_gadget_card();
    fmt_t f = {48000, 2, 2};
    if (c >= 0) gadget_format(c, &f);
    printf("{\"card\":%d,\"rate\":%d,\"bits\":%d,\"channels\":%d,\"live_rate\":%d,\"tinyalsa\":%s}\n", c, f.rate,
           f.bytes * 8, f.channels, c >= 0 ? live_rate(c) : 0, ta.pcm_open ? "true" : "false");
    return c >= 0 ? 0 : 2;
}

static void usage(void) {
    fputs("usage: magir4-uacd [--source hiby[:DEV]|alsa[:CARD,DEV]|file:IN.wav|tone:HZ]\n"
          "       [--sink aaudio|file:OUT.wav|alsa:C,D|null]\n"
          "       [--rate HZ] [--bits 16|24|32] [--channels N] [--seconds S]\n"
          "       [--pidfile P] [--log L] [--probe]\n", stderr);
}

int main(int argc, char **argv) {
    const char *source = "hiby", *sinkspec = "aaudio", *pidfile = NULL, *logpath = NULL;
    fmt_t f = {48000, 2, 2};
    double seconds = -1;
    for (int i = 1; i < argc; i += 2) {
        const char *a = argv[i], *v = i + 1 < argc ? argv[i + 1] : NULL;
        if (!strcmp(a, "--probe")) return probe();
        if (!v) return usage(), 2;
        if (!strcmp(a, "--source")) source = v;
        else if (!strcmp(a, "--sink")) sinkspec = v;
        else if (!strcmp(a, "--rate")) f.rate = atoi(v);
        else if (!strcmp(a, "--bits")) f.bytes = atoi(v) / 8;
        else if (!strcmp(a, "--channels")) f.channels = atoi(v);
        else if (!strcmp(a, "--seconds")) seconds = atof(v);
        else if (!strcmp(a, "--pidfile")) pidfile = v;
        else if (!strcmp(a, "--log")) logpath = v;
        else return usage(), 2;
    }
    if (f.rate < 8000 || f.rate > 768000 || f.bytes < 2 || f.bytes > 4 || f.channels < 1 || f.channels > MAX_CH) {
        return usage(), 2;
    }
    if (logpath) log_fp = fopen(logpath, "a");
    if (pidfile) {
        FILE *p = fopen(pidfile, "w");
        if (p) {
            fprintf(p, "%d\n", getpid());
            fclose(p);
        }
    }
    signal(SIGTERM, on_signal);
    signal(SIGINT, on_signal);
    signal(SIGPIPE, SIG_IGN);
    crc_init();

    sink_t sink = {0};
    if (!strcmp(sinkspec, "null")) sink.kind = 0;
    else if (!strcmp(sinkspec, "aaudio")) sink.kind = 2;
    else if (!strncmp(sinkspec, "file:", 5)) sink.kind = 1, sink.path = sinkspec + 5;
    else if (sscanf(sinkspec, "alsa:%d,%d", &sink.card, &sink.dev) == 2) sink.kind = 3;
    else return usage(), 2;

    stats_t st = {0};
    int rc;
    logmsg("start: source=%s sink=%s", source, sinkspec);
    if (!strncmp(source, "alsa", 4)) {
        int card = -1, dev = 0;
        if (source[4] == ':') sscanf(source + 5, "%d,%d", &card, &dev);
        rc = run_alsa(card, dev, f, &sink, &st, seconds);
    } else if (!strcmp(source, "hiby") || !strncmp(source, "hiby:", 5)) {
        rc = run_hiby(source[4] ? source + 5 : "/dev/uac_sa", &sink, &st, seconds);
    } else if (!strncmp(source, "file:", 5) || !strncmp(source, "tone:", 5)) {
        rc = run_generated(source, f, seconds < 0 ? 5 : seconds, &sink, &st);
    } else {
        return usage(), 2;
    }
    publish("stopped", NULL);
    printf("{\"frames\":%llu,\"crc32\":\"%08x\",\"xruns\":%d,\"reopens\":%d,\"peak_dbfs\":[",
           (unsigned long long)st.frames, st.crc, st.xruns, st.reopens);
    for (int ch = 0; ch < sink.fmt.channels && ch < MAX_CH; ch++) {
        printf("%s%.2f", ch ? "," : "", st.peak[ch] > 0 ? 20 * log10(st.peak[ch]) : -200.0);
    }
    printf("]}\n");
    logmsg("stop: %llu frames", (unsigned long long)st.frames);
    if (pidfile) unlink(pidfile);
    return rc;
}

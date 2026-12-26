package com.ylgc.perfcheck;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

import java.util.Locale;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.egl.EGLSurface;
import javax.microedition.khronos.opengles.GL10;
import java.io.File;
import java.io.RandomAccessFile;

/**
 * 读真实硬件（这些是浏览器读不到的）：
 * SoC、每核最高频率、内存总/可用、存储总/可用、屏幕分辨率与最高刷新率、
 * 电池设计容量、机身温度、GPU 型号。
 */
public class Hardware {

    public String soc = "";
    public String model = "";
    public String androidVer = "";
    public int cores = 0;
    public long cpuMaxKhz = 0;
    public String cpuDesc = "";
    public long memTotal = 0, memAvail = 0;
    public long storageTotal = 0, storageAvail = 0;
    public int screenW = 0, screenH = 0;
    public float density = 0;
    public float refreshHz = 0;
    public String refreshDesc = "";
    public int batteryMah = -1;
    public int batteryNowMah = -1;
    public int batteryHealth = -1;      // 健康度百分比
    public int batteryTempC = -1;       // 电池温度（最可信）
    public int socTempC = -1;           // SoC / 机身温度（内核热区）
    public String tempSrcName = "";     // 温度取自哪个热区
    public String gpuRenderer = "";
    public String gpuVendor = "";

    private static String readFirstLine(String path) {
        try {
            RandomAccessFile f = new RandomAccessFile(path, "r");
            String s = f.readLine();
            f.close();
            return s == null ? "" : s.trim();
        } catch (Throwable e) {
            return "";
        }
    }

    private static long readLong(String path) {
        try {
            String s = readFirstLine(path);
            return s.length() == 0 ? -1 : Long.parseLong(s);
        } catch (Throwable e) {
            return -1;
        }
    }

    public void load(Context ctx) {
        model = Build.BRAND + " " + Build.MODEL;
        androidVer = "Android " + Build.VERSION.RELEASE + "（API " + Build.VERSION.SDK_INT + "）";
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                String m = Build.SOC_MODEL;
                String mm = Build.SOC_MANUFACTURER;
                soc = (mm == null ? "" : mm) + " " + (m == null ? "" : m);
            } catch (Throwable ignored) {
            }
        }
        if (soc == null || soc.trim().length() <= 1) soc = Build.HARDWARE;

        cores = Runtime.getRuntime().availableProcessors();
        int[] perCore = new int[cores];
        long sum = 0;
        long max = 0;
        for (int i = 0; i < cores; i++) {
            long khz = readLong("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (khz <= 0) khz = readLong("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_max_freq");
            if (khz > 0) {
                perCore[i] = (int) khz;
                sum += khz;
                if (khz > max) max = khz;
            }
        }
        cpuMaxKhz = max;
        if (max > 0) {
            StringBuilder sb = new StringBuilder();
            sb.append(cores).append(" 核，最高 ").append(String.format("%.2f", max / 1000000.0)).append(" GHz");
            int big = 0;
            for (int i = 0; i < cores; i++) if (perCore[i] >= max * 0.9) big++;
            if (big > 0 && big < cores) {
                sb.append("（").append(big).append(" 大核 + ").append(cores - big).append(" 小核）");
            }
            cpuDesc = sb.toString();
        } else {
            cpuDesc = cores + " 核（频率读不到）";
        }

        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        try {
            am.getMemoryInfo(mi);
            memTotal = mi.totalMem;
            memAvail = mi.availMem;
        } catch (Throwable ignored) {
        }

        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            storageTotal = sf.getTotalBytes();
            storageAvail = sf.getAvailableBytes();
        } catch (Throwable ignored) {
        }

        // 屏幕
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            Display d = wm.getDefaultDisplay();
            DisplayMetrics dm = new DisplayMetrics();
            if (Build.VERSION.SDK_INT >= 17) d.getRealMetrics(dm);
            else d.getMetrics(dm);
            screenW = dm.widthPixels;
            screenH = dm.heightPixels;
            density = dm.density;
            if (Build.VERSION.SDK_INT >= 23) {
                Display.Mode[] modes = d.getSupportedModes();
                float best = 0;
                for (Display.Mode mo : modes) if (mo.getRefreshRate() > best) best = mo.getRefreshRate();
                refreshHz = best;
                Display.Mode cur = d.getMode();
                refreshDesc = String.format("%.0f Hz（当前 %.0f Hz，共 %d 档）",
                        refreshHz, cur == null ? refreshHz : cur.getRefreshRate(), modes.length);
            } else {
                float r = d.getRefreshRate();
                refreshHz = r;
                refreshDesc = String.format("%.0f Hz", r);
            }
        } catch (Throwable ignored) {
        }

        // 电池设计容量（单位 uAh → mAh），读不到就算了
        long uah = readLong("/sys/class/power_supply/battery/charge_full_design");
        if (uah <= 0) uah = readLong("/sys/class/power_supply/battery/charge_full");
        if (uah > 0 && uah < 20000000L) batteryMah = (int) (uah / 1000);

        // 当前满充容量 → 健康度（很多机型不给，给了才显示）
        long nowUah = readLong("/sys/class/power_supply/battery/charge_full");
        if (nowUah > 0 && nowUah < 20000000L && batteryMah > 0) {
            batteryNowMah = (int) (nowUah / 1000);
            double h = batteryNowMah * 100.0 / batteryMah;
            if (h > 10 && h <= 130) batteryHealth = (int) Math.round(h);
        }

        readTemps(ctx);

        readGl(ctx);
    }

    /** 温度：电池温度用系统广播（最可信），SoC 温度按热区类型挑，单位自适应，超范围丢弃 */
    private void readTemps(Context ctx) {
        // 1. 电池温度（BatteryManager 广播，单位 0.1℃）
        try {
            IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent it = ctx.registerReceiver(null, f);
            if (it != null) {
                int t = it.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                if (t != Integer.MIN_VALUE) {
                    int c = t / 10;
                    if (c >= 0 && c < 80) batteryTempC = c;
                }
            }
        } catch (Throwable ignored) {
        }

        // 2. SoC/机身温度：遍历热区，按名字挑，单位自适应
        int best = -1;
        String bestName = "";
        for (int i = 0; i < 60; i++) {
            String type = readFirstLine("/sys/class/thermal/thermal_zone" + i + "/type").toLowerCase(Locale.ROOT);
            if (type.length() == 0) continue;
            // 明确无关的（功率放大器、充电、USB、WiFi、基带、屏幕背光）跳过，这些局部读数常虚高
            if (type.contains("pa") || type.contains("chg") || type.contains("charger")
                    || type.contains("usb") || type.contains("wifi") || type.contains("modem")
                    || type.contains("backlight") || type.contains("flash") || type.contains("camera")) continue;
            long raw = readLong("/sys/class/thermal/thermal_zone" + i + "/temp");
            if (raw <= 0) continue;
            int c = normalizeTemp(raw);
            if (c < 15 || c > 65) continue;      // 合理区间外一律不要
            // 名字像 CPU/GPU/SoC 的优先
            boolean isCore = type.contains("cpu") || type.contains("gpu") || type.contains("soc")
                    || type.contains("ap") || type.contains("tsens") || type.contains("core")
                    || type.contains("skin") || type.contains("board");
            if (isCore) {
                if (c > best) {
                    best = c;
                    bestName = type;
                }
            } else if (best < 0) {
                best = c;
                bestName = type;
            }
        }
        if (best > 0) {
            socTempC = best;
            tempSrcName = bestName;
        }
    }

    /** 内核温度单位有三种：毫度(70000)、十分之一度(700)、摄氏度(70)，按数值大小判断 */
    private static int normalizeTemp(long raw) {
        if (raw > 1000) return (int) (raw / 1000);       // 毫摄氏度
        if (raw >= 200) return (int) (raw / 10);         // 0.1℃
        return (int) raw;                                 // 已经是℃
    }


    /** 用一个 1 像素 EGL 上下文读 GPU 名称（部分机型拿不到，返回空） */
    private void readGl(Context ctx) {
        EGL10 egl = (EGL10) EGLContext.getEGL();
        EGLDisplay dp = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY);
        if (dp == EGL10.EGL_NO_DISPLAY) return;
        int[] ver = new int[2];
        if (!egl.eglInitialize(dp, ver)) return;
        int[] attrs = new int[]{
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 0, EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
                EGL10.EGL_NONE
        };
        EGLConfig[] cfg = new EGLConfig[1];
        int[] num = new int[1];
        if (!egl.eglChooseConfig(dp, attrs, cfg, 1, num) || num[0] == 0) return;
        int[] ctxAttr = new int[]{0x3098, 2, EGL10.EGL_NONE}; // EGL_CONTEXT_CLIENT_VERSION=2
        EGLContext c = egl.eglCreateContext(dp, cfg[0], EGL10.EGL_NO_CONTEXT, ctxAttr);
        if (c == EGL10.EGL_NO_CONTEXT) return;
        int[] sAttr = new int[]{EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE};
        EGLSurface s = egl.eglCreatePbufferSurface(dp, cfg[0], sAttr);
        if (s == EGL10.EGL_NO_SURFACE) {
            egl.eglDestroyContext(dp, c);
            return;
        }
        if (egl.eglMakeCurrent(dp, s, s, c)) {
            GL10 gl = (GL10) c.getGL();
            try {
                gpuRenderer = gl.glGetString(GL10.GL_RENDERER);
                gpuVendor = gl.glGetString(GL10.GL_VENDOR);
            } catch (Throwable ignored) {
            }
            egl.eglMakeCurrent(dp, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
        }
        egl.eglDestroySurface(dp, s);
        egl.eglDestroyContext(dp, c);
        egl.eglTerminate(dp);
    }

    public static String mb(long bytes) {
        if (bytes <= 0) return "—";
        double gb = bytes / 1073741824.0;
        if (gb >= 1) return String.format("%.1f GB", gb);
        return String.format("%.0f MB", bytes / 1048576.0);
    }
}

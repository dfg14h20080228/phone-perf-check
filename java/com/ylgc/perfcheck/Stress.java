package com.ylgc.perfcheck;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import java.io.File;
import java.io.RandomAccessFile;

/**
 * 压力测试：满核烤机一段时间，看
 *  - 温度升多少（散热行不行）
 *  - 跑完同样的单核任务慢了多少（降频狠不狠）
 * 这两个是"持续性能"，比一次性跑分更能说明打游戏半小时后会不会掉帧。
 */
public class Stress {

    public static class S {
        public int startTemp = -1;      // 起始温度
        public int peakTemp = -1;       // 峰值温度
        public int endTemp = -1;        // 结束温度
        public double beforeMops = 0;   // 压测前单核
        public double afterMops = 0;    // 压测后单核
        public double dropPct = 0;      // 单核衰减 %
        public int seconds = 0;
        public String verdict = "";
    }

    /** 读一次温度：电池温度优先，其次热区（单位和范围都做过滤） */
    public static int tempNow(Context ctx) {
        int batt = -1;
        try {
            Intent it = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (it != null) {
                int t = it.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                if (t != Integer.MIN_VALUE && t > 0 && t < 800) batt = t / 10;
            }
        } catch (Throwable ignored) {
        }

        int soc = -1;
        for (int i = 0; i < 40; i++) {
            String type = line("/sys/class/thermal/thermal_zone" + i + "/type").toLowerCase(java.util.Locale.ROOT);
            if (type.length() == 0) continue;
            if (type.contains("pa") || type.contains("chg") || type.contains("charger")
                    || type.contains("usb") || type.contains("wifi") || type.contains("modem")
                    || type.contains("backlight") || type.contains("flash") || type.contains("camera")) continue;
            long raw = num("/sys/class/thermal/thermal_zone" + i + "/temp");
            if (raw <= 0) continue;
            int c = raw > 1000 ? (int) (raw / 1000) : (raw >= 200 ? (int) (raw / 10) : (int) raw);
            if (c < 15 || c > 70) continue;
            boolean core = type.contains("cpu") || type.contains("gpu") || type.contains("soc")
                    || type.contains("tsens") || type.contains("core") || type.contains("ap");
            if (core && c > soc) soc = c;
        }
        if (soc > 0 && batt > 0) return Math.max(soc, batt);
        return soc > 0 ? soc : batt;
    }

    /**
     * 跑压力测试（同步，调用方放子线程）。
     * @param seconds 烤机时长
     * @param cores   并行线程数
     * @param cb      每秒回调一次（当前温度、剩余秒数）
     */
    public static S run(Context ctx, int seconds, int cores, Callback cb) {
        S s = new S();
        s.seconds = seconds;

        s.startTemp = tempNow(ctx);
        s.beforeMops = Bench.singleRaw();

        int peak = s.startTemp;
        final long end = System.currentTimeMillis() + seconds * 1000L;
        Thread burner = new Thread(new Runnable() {
            public void run() {
                Bench.burn(seconds * 1000, cores);
            }
        }, "stress");
        burner.start();
        while (burner.isAlive()) {
            int t = tempNow(ctx);
            if (t > peak) peak = t;
            if (cb != null) {
                int left = (int) Math.max(0, (end - System.currentTimeMillis()) / 1000);
                cb.tick(t, peak, left);
            }
            try {
                burner.join(1000);
            } catch (Throwable ignored) {
            }
        }
        try {
            burner.join(2000);
        } catch (Throwable ignored) {
        }

        s.peakTemp = peak;
        s.endTemp = tempNow(ctx);
        s.afterMops = Bench.singleRaw();
        if (s.beforeMops > 0) {
            s.dropPct = Math.max(0, (s.beforeMops - s.afterMops) * 100.0 / s.beforeMops);
        }

        // 结论
        int rise = (s.startTemp > 0 && s.peakTemp > 0) ? s.peakTemp - s.startTemp : -1;
        StringBuilder sb = new StringBuilder();
        if (rise >= 0) sb.append("满载 ").append(seconds).append(" 秒，温度从 ").append(s.startTemp)
                .append("℃ 升到 ").append(s.peakTemp).append("℃（+").append(rise).append("℃）");
        else sb.append("满载 ").append(seconds).append(" 秒（温度读不到）");
        sb.append("；同样的单核任务，压测后比压测前");
        if (s.dropPct >= 0.5) {
            sb.append("慢 ").append(Math.round(s.dropPct)).append("%（").append(Math.round(s.beforeMops))
                    .append(" → ").append(Math.round(s.afterMops)).append(" Mops/s）");
        } else {
            sb.append("基本没慢（").append(Math.round(s.beforeMops)).append(" → ")
                    .append(Math.round(s.afterMops)).append(" Mops/s）");
        }
        sb.append("。");

        String judge;
        if (s.dropPct <= 8 && (rise < 0 || rise <= 12)) {
            judge = "散热和调度都稳，长时间打游戏、剪视频掉帧不明显。";
        } else if (s.dropPct <= 20) {
            judge = "有轻度降频，长时间重载会小幅掉帧，属于正常水平。";
        } else if (s.dropPct <= 40) {
            judge = "降频比较明显，玩大作半小时后帧率会掉一截；建议别边充边玩、别套厚壳。";
        } else {
            judge = "降频很凶，持续重载撑不住；日常用没问题，长时间游戏/渲染会明显卡。";
        }
        s.verdict = sb.toString() + judge;
        return s;
    }

    public interface Callback {
        void tick(int temp, int peak, int leftSec);
    }

    private static String line(String path) {
        try {
            RandomAccessFile f = new RandomAccessFile(path, "r");
            String s = f.readLine();
            f.close();
            return s == null ? "" : s.trim();
        } catch (Throwable e) {
            return "";
        }
    }

    private static long num(String path) {
        try {
            String s = line(path);
            return s.length() == 0 ? -1 : Long.parseLong(s);
        } catch (Throwable e) {
            return -1;
        }
    }

    public static boolean hasThermal() {
        return new File("/sys/class/thermal").exists();
    }
}

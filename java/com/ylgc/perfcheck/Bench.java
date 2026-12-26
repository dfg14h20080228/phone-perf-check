package com.ylgc.perfcheck;

import android.content.Context;
import android.net.TrafficStats;
import android.opengl.GLES20;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.egl.EGLSurface;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * 真机跑分：单核 / 多核 / 内存带宽 / 存储读写 / 网络下载 / GPU 三角形吞吐。
 * 都是固定工作量，测「每秒能干多少活」，不是跑分软件的加权魔法。
 */
public class Bench {

    public static class R {
        public String id;
        public String name;
        public String label = "未测";
        public double raw = 0;
        public String unit = "";
        public double score = 0;
        public boolean skip = false;
    }

    private static volatile double sink = 0;

    private static double work(long iters) {
        long x = 12345;
        double y = 1.1;
        double s = 0;
        double[] arr = new double[64];
        for (long i = 0; i < iters; i++) {
            x = (x * 33 + 7) & 0xffff;
            y = y * 1.0000001 + 0.0001;
            arr[(int) (i & 63)] = x + y;
            s += arr[(int) ((i * 7) & 63)];
        }
        return s;
    }

    /** 跑 iters 次，返回 Mops/s（每次约 8 个基本操作） */
    private static double timed(long iters) {
        long t0 = System.nanoTime();
        double v = work(iters);
        long ms = Math.max(1, (System.nanoTime() - t0) / 1000000L);
        sink += v;
        return iters * 8.0 / 1e6 / (ms / 1000.0);
    }

    public static R single() {
        R r = new R();
        r.id = "single";
        r.name = "CPU 单核";
        r.unit = "Mops/s（单核）";
        timed(100000);          // 预热
        timed(200000);
        long t0 = System.nanoTime();
        work(200000);
        long ms = Math.max(1, (System.nanoTime() - t0) / 1000000L);
        long iters = Math.min(60000000L, Math.max(200000L, 200000L * 600 / ms));
        double mops = timed(iters);
        r.raw = mops;
        r.label = String.format("%.0f 百万次运算/秒", mops);
        r.score = Score.map(mops, Score.PTS_SINGLE);
        return r;
    }

    public static R multi(int cores) {
        R r = new R();
        r.id = "multi";
        r.name = "CPU 多核";
        r.unit = "Mops/s（全核）";
        int n = Math.min(Math.max(cores, 1), 8);
        final long iters = 4000000L;
        final long[] done = new long[1];
        long t0 = System.nanoTime();
        Thread[] ts = new Thread[n];
        for (int i = 0; i < n; i++) {
            ts[i] = new Thread(new Runnable() {
                public void run() {
                    sink += work(iters);
                    synchronized (done) {
                        done[0]++;
                    }
                }
            });
            ts[i].start();
        }
        for (Thread t : ts) {
            try {
                t.join();
            } catch (Throwable ignored) {
            }
        }
        long ms = Math.max(1, (System.nanoTime() - t0) / 1000000L);
        if (done[0] < n) {
            r.skip = true;
            r.label = "多核测试没跑完";
            return r;
        }
        double total = n * iters * 8.0 / 1e6 / (ms / 1000.0);
        r.raw = total;
        r.label = String.format("%.0f 百万次/秒 · %d 核 · 耗时 %d ms", total, n, ms);
        r.score = Score.map(total, Score.PTS_MULTI);
        return r;
    }

    public static R memory() {
        R r = new R();
        r.id = "mem";
        r.name = "内存带宽";
        r.unit = "MB/s";
        try {
            int N = 4 * 1024 * 1024;            // 4M 个 long = 32MB
            long[] a = new long[N];
            long[] b = new long[N];
            for (int i = 0; i < N; i += 4096) a[i] = i;
            System.arraycopy(a, 0, b, 0, N);     // 预热
            long t0 = System.nanoTime();
            System.arraycopy(a, 0, b, 0, N);
            long ms = Math.max(1, (System.nanoTime() - t0) / 1000000L);
            double mbps = (N * 8.0 * 2) / 1048576.0 / (ms / 1000.0);   // 读 + 写
            r.raw = mbps;
            r.label = String.format("%.0f MB/s（32MB 块拷贝）", mbps);
            r.score = Score.map(mbps, Score.PTS_MEM);
            a = null;
            b = null;
        } catch (Throwable e) {
            r.skip = true;
            r.label = "内存不足，未测";
        }
        return r;
    }

    public static R storage(Context ctx) {
        R r = new R();
        r.id = "storage";
        r.name = "存储读写";
        r.unit = "MB/s";
        File f = new File(ctx.getCacheDir(), "perfbench.tmp");
        try {
            final int CHUNK = 4 * 1024 * 1024;
            final int COUNT = 8;                 // 32MB
            byte[] buf = new byte[CHUNK];
            long t0 = System.nanoTime();
            FileOutputStream os = new FileOutputStream(f);
            for (int i = 0; i < COUNT; i++) os.write(buf);
            os.flush();
            os.close();
            long wMs = Math.max(1, (System.nanoTime() - t0) / 1000000L);
            double wMbps = (CHUNK * (double) COUNT) / 1048576.0 / (wMs / 1000.0);

            t0 = System.nanoTime();
            FileInputStream is = new FileInputStream(f);
            long total = 0;
            byte[] rb = new byte[65536];
            int len;
            while ((len = is.read(rb)) > 0) total += len;
            is.close();
            long rMs = Math.max(1, (System.nanoTime() - t0) / 1000000L);
            double rMbps = total / 1048576.0 / (rMs / 1000.0);

            double avg = (wMbps + rMbps) / 2;
            r.raw = avg;
            r.label = String.format("写 %.0f MB/s ｜ 读 %.0f MB/s（32MB 样本）", wMbps, rMbps);
            r.score = Score.map(avg, Score.PTS_STORE);
        } catch (Throwable e) {
            r.skip = true;
            r.label = "存储测试失败（空间不足或被拦）";
        } finally {
            try {
                if (f.exists()) f.delete();
            } catch (Throwable ignored) {
            }
        }
        return r;
    }

    public static R network() {
        R r = new R();
        r.id = "net";
        r.name = "网络下载";
        r.unit = "Mbps";
        String url = "https://fastly.jsdelivr.net/npm/three@0.160.0/build/three.module.js";
        double best = -1;
        for (int k = 0; k < 3; k++) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url + (k > 0 ? "?r=" + System.nanoTime() : "")).openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(8000);
                c.setUseCaches(false);
                c.setRequestProperty("User-Agent", "Mozilla/5.0");
                long t0 = System.nanoTime();
                InputStream in = c.getInputStream();
                long total = 0;
                byte[] buf = new byte[16384];
                int len;
                while ((len = in.read(buf)) > 0) total += len;
                long ms = Math.max(1, (System.nanoTime() - t0) / 1000000L);
                in.close();
                c.disconnect();
                if (total < 100000) continue;
                double mbps = total * 8.0 / 1e6 / (ms / 1000.0);
                if (mbps > best) best = mbps;
            } catch (Throwable ignored) {
            }
        }
        if (best < 0) {
            r.skip = true;
            r.label = "没网或被墙，未测";
            return r;
        }
        r.raw = best;
        r.label = String.format("%.1f Mbps（约 %.1f MB/s）", best, best / 8);
        r.score = Score.map(best, Score.PTS_NET);
        return r;
    }

    /** 快速单核吞吐（给压力测试对比前后用，不做完整评分流程） */
    public static double singleRaw() {
        timed(100000);
        return timed(200000);
    }

    /** 满核烤机 ms 毫秒（压力测试用，不参与评分） */
    public static void burn(final int ms, final int cores) {
        int n = Math.min(Math.max(cores, 1), 8);
        final long end = System.nanoTime() + ms * 1000000L;
        Thread[] ts = new Thread[n];
        for (int i = 0; i < n; i++) {
            ts[i] = new Thread(new Runnable() {
                public void run() {
                    long iters = 200000L;
                    while (System.nanoTime() < end) {
                        sink += work(iters);
                    }
                }
            });
            ts[i].start();
        }
        for (Thread t : ts) {
            try {
                t.join();
            } catch (Throwable ignored) {
            }
        }
    }

    /** GPU：EGL 离屏 512×512，反复画 1 万个三角形，测吞吐 */
    public static R gpu() {
        R r = new R();
        r.id = "gpu";
        r.name = "GPU 图形";
        r.unit = "百万三角形/秒";
        try {
            EGL10 egl = (EGL10) EGLContext.getEGL();
            EGLDisplay dp = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY);
            if (dp == EGL10.EGL_NO_DISPLAY) throw new RuntimeException("no display");
            int[] ver = new int[2];
            if (!egl.eglInitialize(dp, ver)) throw new RuntimeException("egl init");
            int[] attrs = new int[]{
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 0, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE
            };
            EGLConfig[] cfg = new EGLConfig[1];
            int[] num = new int[1];
            if (!egl.eglChooseConfig(dp, attrs, cfg, 1, num) || num[0] == 0) throw new RuntimeException("config");
            int[] ctxAttr = new int[]{0x3098, 2, EGL10.EGL_NONE};
            EGLContext c = egl.eglCreateContext(dp, cfg[0], EGL10.EGL_NO_CONTEXT, ctxAttr);
            if (c == EGL10.EGL_NO_CONTEXT) throw new RuntimeException("context");
            int[] sAttr = new int[]{EGL10.EGL_WIDTH, 512, EGL10.EGL_HEIGHT, 512, EGL10.EGL_NONE};
            EGLSurface s = egl.eglCreatePbufferSurface(dp, cfg[0], sAttr);
            if (s == EGL10.EGL_NO_SURFACE) throw new RuntimeException("surface");
            if (!egl.eglMakeCurrent(dp, s, s, c)) throw new RuntimeException("makecurrent");

            String vs = "attribute vec3 p;void main(){gl_Position=vec4(p,1.0);}";
            String fs = "precision mediump float;void main(){gl_FragColor=vec4(0.3,0.8,0.6,1.0);}";
            int vsh = GLES20.glCreateShader(GLES20.GL_VERTEX_SHADER);
            GLES20.glShaderSource(vsh, vs);
            GLES20.glCompileShader(vsh);
            int fsh = GLES20.glCreateShader(GLES20.GL_FRAGMENT_SHADER);
            GLES20.glShaderSource(fsh, fs);
            GLES20.glCompileShader(fsh);
            int prog = GLES20.glCreateProgram();
            GLES20.glAttachShader(prog, vsh);
            GLES20.glAttachShader(prog, fsh);
            GLES20.glLinkProgram(prog);
            GLES20.glUseProgram(prog);

            int NV = 30000;   // 3 万顶点 = 1 万三角形
            float[] data = new float[NV * 3];
            for (int i = 0; i < NV * 3; i++) data[i] = (i % 97) / 97f * 2f - 1f;
            FloatBuffer fb = ByteBuffer.allocateDirect(data.length * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            fb.put(data).position(0);
            int loc = GLES20.glGetAttribLocation(prog, "p");
            GLES20.glEnableVertexAttribArray(loc);
            GLES20.glVertexAttribPointer(loc, 3, GLES20.GL_FLOAT, false, 0, fb);
            GLES20.glViewport(0, 0, 512, 512);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, NV);   // 预热
            GLES20.glFinish();

            long t0 = System.nanoTime();
            int pass = 0;
            while ((System.nanoTime() - t0) / 1000000L < 700) {
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, NV);
                pass++;
            }
            GLES20.glFinish();
            long ms = Math.max(1, (System.nanoTime() - t0) / 1000000L);
            double triM = pass * (NV / 3.0) / 1e6 / (ms / 1000.0);

            egl.eglMakeCurrent(dp, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
            egl.eglDestroySurface(dp, s);
            egl.eglDestroyContext(dp, c);
            egl.eglTerminate(dp);

            r.raw = triM;
            r.label = String.format("%.1f 百万三角形/秒（%d 批 / %d ms）", triM, pass, ms);
            r.score = Score.map(triM, Score.PTS_GPU);
        } catch (Throwable e) {
            r.skip = true;
            r.label = "GPU 测试跳过（" + e.getClass().getSimpleName() + "）";
        }
        return r;
    }
}

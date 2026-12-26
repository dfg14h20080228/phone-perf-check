package com.ylgc.perfcheck;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Hardware hw = new Hardware();
    private final List<Bench.R> results = new ArrayList<>();
    private double composite = 0;

    private LinearLayout devBox, itemsBox, totalCard, bottleneckBox, rankBox;
    private TextView tvScore, tvGrade, tvGradeDesc, tvStatus, tvNote, tvPrev, tvHist, tvStress, tvFps, tvRankHead;
    private ProgressBar prog;
    private Button btnStart, btnCopy, btnStress, btnFps;

    private static final String PREF = "perf_hist";
    private String chipGrade = "";
    private String chipDesc = "";

    private static final String[] ORDER = {"single", "multi", "gpu", "mem", "storage", "net"};
    private static final String[] NAMES = {"CPU 单核", "CPU 多核", "GPU 图形", "内存带宽", "存储读写", "网络下载"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildUi();
        loadHardware();
    }

    // ---------------- UI ----------------
    private int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v + 0.5f);
    }

    private GradientDrawable bg(int fill, int stroke, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(r));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private TextView label(String s, int color, float sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout cardBox() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(bg(Color.parseColor("#111821"), Color.parseColor("#232C3A"), 14));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        return c;
    }

    private LinearLayout.LayoutParams mat(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(top);
        return lp;
    }

    private LinearLayout root;

    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#0B1017"));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(26), dp(16), dp(34));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));

        root.addView(label("手机性能体检", Color.parseColor("#E8EEF6"), 21, true));
        TextView sub = label("读真机硬件 + 跑分，告诉你这台手机什么水平、能干什么", Color.parseColor("#66748B"), 11.5f, false);
        sub.setPadding(0, dp(4), 0, dp(12));
        root.addView(sub);

        // 设备信息
        LinearLayout dv = cardBox();
        dv.addView(label("设备信息（真机读取）", Color.parseColor("#8C9BAF"), 12, true));
        devBox = new LinearLayout(this);
        devBox.setOrientation(LinearLayout.VERTICAL);
        devBox.setPadding(0, dp(6), 0, 0);
        dv.addView(devBox);
        root.addView(dv);

        // 开始
        LinearLayout sc = cardBox();
        btnStart = new Button(this);
        btnStart.setText("开始跑分");
        btnStart.setAllCaps(false);
        btnStart.setTextSize(16);
        btnStart.setTextColor(Color.parseColor("#07120E"));
        btnStart.setBackground(bg(Color.parseColor("#54D3A0"), 0, 14));
        btnStart.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                runAll();
            }
        });
        sc.addView(btnStart, new LinearLayout.LayoutParams(-1, dp(50)));

        tvStatus = label("点上面按钮开始，约 20 秒。测的时候别切走。", Color.parseColor("#7C8AA0"), 11.5f, false);
        tvStatus.setPadding(0, dp(10), 0, 0);
        tvStatus.setLineSpacing(dp(3), 1f);
        sc.addView(tvStatus);

        prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        prog.setMax(6);
        prog.setProgress(0);
        prog.setVisibility(View.GONE);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, dp(8));
        plp.topMargin = dp(8);
        sc.addView(prog, plp);
        root.addView(sc, mat(10));

        // 总分
        totalCard = new LinearLayout(this);
        totalCard.setOrientation(LinearLayout.VERTICAL);
        totalCard.setBackground(bg(Color.parseColor("#141A22"), Color.parseColor("#2A3444"), 16));
        totalCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        totalCard.setVisibility(View.GONE);

        LinearLayout srow = new LinearLayout(this);
        srow.setOrientation(LinearLayout.HORIZONTAL);
        srow.setGravity(Gravity.BOTTOM);
        tvScore = label("0", Color.parseColor("#E8EEF6"), 40, true);
        srow.addView(tvScore);
        TextView u = label("  综合分 / 100", Color.parseColor("#6C7A8F"), 11.5f, false);
        u.setPadding(0, 0, 0, dp(8));
        srow.addView(u);
        totalCard.addView(srow);

        tvGrade = label("", Color.parseColor("#E8EEF6"), 13.5f, true);
        tvGrade.setPadding(0, dp(10), 0, 0);
        totalCard.addView(tvGrade);

        tvGradeDesc = label("", Color.parseColor("#9AA7B8"), 12.5f, false);
        tvGradeDesc.setPadding(0, dp(8), 0, 0);
        tvGradeDesc.setLineSpacing(dp(4), 1f);
        totalCard.addView(tvGradeDesc);

        tvPrev = label("", Color.parseColor("#7C8AA0"), 11.5f, false);
        tvPrev.setPadding(0, dp(10), 0, 0);
        tvPrev.setLineSpacing(dp(3), 1f);
        tvPrev.setVisibility(View.GONE);
        totalCard.addView(tvPrev);
        root.addView(totalCard, mat(10));

        // 历史记录
        tvHist = label("", Color.parseColor("#5E6B7E"), 11f, false);
        tvHist.setLineSpacing(dp(3), 1f);
        tvHist.setPadding(dp(2), dp(8), dp(2), 0);
        tvHist.setVisibility(View.GONE);
        root.addView(tvHist);

        bottleneckBox = new LinearLayout(this);
        bottleneckBox.setOrientation(LinearLayout.VERTICAL);
        bottleneckBox.setBackground(bg(Color.parseColor("#241D0F"), Color.parseColor("#4A3A18"), 10));
        bottleneckBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        bottleneckBox.setVisibility(View.GONE);
        root.addView(bottleneckBox, mat(8));

        // 排行榜（参考口径）
        LinearLayout rkc = cardBox();
        rkc.addView(label("性能排行榜", Color.parseColor("#8C9BAF"), 12, true));
        tvRankHead = label("", Color.parseColor("#7C8AA0"), 12.5f, true);
        tvRankHead.setLineSpacing(dp(4), 1f);
        tvRankHead.setPadding(0, dp(6), 0, dp(2));
        rkc.addView(tvRankHead);
        rankBox = new LinearLayout(this);
        rankBox.setOrientation(LinearLayout.VERTICAL);
        rkc.addView(rankBox);
        root.addView(rkc, mat(10));

        itemsBox = new LinearLayout(this);
        itemsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(itemsBox, mat(10));

        // 持续性能：压力测试 + 屏幕实测帧率
        LinearLayout stc = cardBox();
        stc.addView(label("持续性能（满载 20 秒）", Color.parseColor("#8C9BAF"), 12, true));
        TextView stTip = label("一次性跑分看不出打半小时会不会掉帧。这里满核烤 20 秒，看升温和降频，比总分更接近真实体验。",
                Color.parseColor("#66748B"), 11, false);
        stTip.setLineSpacing(dp(3), 1f);
        stTip.setPadding(0, dp(5), 0, dp(0));
        stc.addView(stTip);

        LinearLayout srow2 = new LinearLayout(this);
        srow2.setOrientation(LinearLayout.HORIZONTAL);
        srow2.setPadding(0, dp(10), 0, 0);

        btnStress = new Button(this);
        btnStress.setText("开始压力测试");
        btnStress.setAllCaps(false);
        btnStress.setTextSize(12.5f);
        btnStress.setTextColor(Color.parseColor("#C7D2E0"));
        btnStress.setBackground(bg(Color.parseColor("#1A2330"), Color.parseColor("#2D3846"), 10));
        btnStress.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                runStress();
            }
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, dp(40), 1f);
        b1.rightMargin = dp(8);
        srow2.addView(btnStress, b1);

        btnFps = new Button(this);
        btnFps.setText("测屏幕帧率");
        btnFps.setAllCaps(false);
        btnFps.setTextSize(12.5f);
        btnFps.setTextColor(Color.parseColor("#C7D2E0"));
        btnFps.setBackground(bg(Color.parseColor("#1A2330"), Color.parseColor("#2D3846"), 10));
        btnFps.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                measureFps();
            }
        });
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, dp(40), 1f);
        srow2.addView(btnFps, b2);
        stc.addView(srow2);

        tvStress = label("", Color.parseColor("#9AA7B8"), 11.5f, false);
        tvStress.setLineSpacing(dp(4), 1f);
        tvStress.setPadding(0, dp(10), 0, 0);
        stc.addView(tvStress);

        tvFps = label("", Color.parseColor("#7C8AA0"), 11.5f, false);
        tvFps.setLineSpacing(dp(3), 1f);
        tvFps.setPadding(0, dp(8), 0, 0);
        stc.addView(tvFps);

        root.addView(stc, mat(10));

        // 底部
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, dp(14), 0, 0);
        btnCopy = new Button(this);
        btnCopy.setText("复制结果");
        btnCopy.setAllCaps(false);
        btnCopy.setTextSize(12);
        btnCopy.setTextColor(Color.parseColor("#C7D2E0"));
        btnCopy.setBackground(bg(Color.parseColor("#1A2330"), Color.parseColor("#2D3846"), 10));
        btnCopy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                copyReport();
            }
        });
        bar.addView(btnCopy, new LinearLayout.LayoutParams(-2, dp(38)));
        root.addView(bar);

        tvNote = label("说明：分数是同档参考值，不是安兔兔那种权威跑分。现在挂在后台的 APP 会影响成绩，测之前把微信、抖音这些退掉更准。", Color.parseColor("#5E6B7E"), 10.5f, false);
        tvNote.setLineSpacing(dp(3), 1f);
        tvNote.setPadding(0, dp(12), 0, 0);
        root.addView(tvNote);

        setContentView(sv);
        renderRank();
    }

    private LinearLayout kv(String k, String v) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(7), 0, dp(7));
        row.addView(label(k, Color.parseColor("#6C7A8F"), 11.5f, false),
                new LinearLayout.LayoutParams(0, -2, 0.9f));
        TextView val = label(v, Color.parseColor("#E8EEF6"), 12, true);
        val.setGravity(Gravity.END);
        row.addView(val, new LinearLayout.LayoutParams(0, -2, 1.4f));
        return row;
    }

    // ---------------- 硬件 ----------------
    private void loadHardware() {
        new Thread(new Runnable() {
            public void run() {
                try {
                    hw.load(MainActivity.this);
                } catch (Throwable ignored) {
                }
                ui.post(new Runnable() {
                    public void run() {
                        renderHardware();
                    }
                });
            }
        }, "hw").start();
    }

    private void renderHardware() {
        devBox.removeAllViews();
        devBox.addView(kv("机型", hw.model));
        devBox.addView(kv("系统", hw.androidVer));
        devBox.addView(kv("芯片", (hw.soc == null ? "—" : hw.soc.trim())));
        String[] cg = Chip.guess(hw.soc, hw.gpuRenderer);
        chipGrade = cg[0];
        chipDesc = cg[1];
        if (chipGrade.length() > 0) devBox.addView(kv("芯片档位", chipGrade + "（推测）"));
        devBox.addView(kv("CPU", hw.cpuDesc));
        devBox.addView(kv("内存", Hardware.mb(hw.memTotal) + "（当前可用 " + Hardware.mb(hw.memAvail) + "）"));
        devBox.addView(kv("存储", Hardware.mb(hw.storageTotal) + "（可用 " + Hardware.mb(hw.storageAvail) + "）"));
        devBox.addView(kv("屏幕", hw.screenW + " × " + hw.screenH + " · 密度 " + String.format(Locale.CHINA, "%.2f", hw.density)));
        devBox.addView(kv("刷新率", hw.refreshDesc.length() > 0 ? hw.refreshDesc : "—"));
        if (hw.gpuRenderer != null && hw.gpuRenderer.length() > 0)
            devBox.addView(kv("GPU", hw.gpuRenderer + (hw.gpuVendor != null && hw.gpuVendor.length() > 0 ? " · " + hw.gpuVendor : "")));
        if (hw.batteryTempC > 0) devBox.addView(kv("电池温度", hw.batteryTempC + " ℃"));
        if (hw.socTempC > 0) devBox.addView(kv("SoC 温度", hw.socTempC + " ℃"
                + (hw.tempSrcName.length() > 0 ? "（" + hw.tempSrcName + "）" : "")));
        if (hw.batteryHealth > 0) devBox.addView(kv("电池健康", hw.batteryHealth + "%（设计 "
                + hw.batteryMah + " / 满充 " + hw.batteryNowMah + " mAh）"));
        else if (hw.batteryMah > 0) devBox.addView(kv("电池设计容量", hw.batteryMah + " mAh"));
        if (chipDesc != null && chipDesc.length() > 0) {
            TextView cd = label(chipDesc, Color.parseColor("#5E6B7E"), 10.5f, false);
            cd.setLineSpacing(dp(2), 1f);
            cd.setPadding(0, dp(8), 0, 0);
            devBox.addView(cd);
        }
        renderHist();
    }

    // ---------------- 跑分 ----------------
    private void runAll() {
        btnStart.setEnabled(false);
        btnStart.setText("正在测…");
        btnStart.setBackground(bg(Color.parseColor("#1A2330"), 0, 14));
        btnStart.setTextColor(Color.parseColor("#66748B"));
        totalCard.setVisibility(View.GONE);
        bottleneckBox.setVisibility(View.GONE);
        itemsBox.removeAllViews();
        results.clear();
        prog.setVisibility(View.VISIBLE);
        prog.setProgress(0);
        tvStatus.setText("准备中…");

        new Thread(new Runnable() {
            public void run() {
                final Bench.R[] got = new Bench.R[6];
                for (int i = 0; i < ORDER.length; i++) {
                    final int idx = i;
                    final String name = NAMES[i];
                    ui.post(new Runnable() {
                        public void run() {
                            tvStatus.setText("正在测：" + name + "（" + (idx + 1) + "/6）");
                            prog.setProgress(idx);
                        }
                    });
                    Bench.R r = null;
                    try {
                        if (i == 0) r = Bench.single();
                        else if (i == 1) r = Bench.multi(hw.cores > 0 ? hw.cores : Runtime.getRuntime().availableProcessors());
                        else if (i == 2) r = Bench.gpu();
                        else if (i == 3) r = Bench.memory();
                        else if (i == 4) r = Bench.storage(MainActivity.this);
                        else r = Bench.network();
                    } catch (Throwable e) {
                        r = new Bench.R();
                        r.id = ORDER[idx];
                        r.name = name;
                        r.skip = true;
                        r.label = "测试失败：" + e.getClass().getSimpleName();
                    }
                    got[idx] = r;
                    System.gc();
                }
                final Bench.R[] fin = got;
                ui.post(new Runnable() {
                    public void run() {
                        prog.setProgress(6);
                        tvStatus.setText("完成。");
                        btnStart.setEnabled(true);
                        btnStart.setText("再测一次");
                        btnStart.setBackground(bg(Color.parseColor("#54D3A0"), 0, 14));
                        btnStart.setTextColor(Color.parseColor("#07120E"));
                        finishRun(fin);
                    }
                });
            }
        }, "bench").start();
    }

    private void finishRun(Bench.R[] got) {
        results.clear();
        for (Bench.R r : got) if (r != null) results.add(r);
        composite = Score.composite(results);

        totalCard.setVisibility(View.VISIBLE);
        int sc = (int) Math.round(composite);
        tvScore.setText(String.valueOf(sc));
        String[] g = Score.grade(composite);
        tvScore.setTextColor(Color.parseColor(g[2]));
        tvGrade.setText("评级 " + g[0] + " · " + g[1]);
        tvGrade.setTextColor(Color.parseColor(g[2]));
        tvGradeDesc.setText(g[3]);
        totalCard.setBackground(bg(Color.parseColor("#141A22"), Color.parseColor(g[2]), 16));

        // 和上次比
        showCompare(sc, g[0]);
        saveRun(sc, g[0]);
        renderHist();
        renderRank();

        // 瓶颈
        Bench.R worst = null;
        for (Bench.R r : results) {
            if (r.skip || !(r.score > 0)) continue;
            if (worst == null || r.score < worst.score) worst = r;
        }
        if (worst != null && worst.score < 60) {
            bottleneckBox.setVisibility(View.VISIBLE);
            bottleneckBox.removeAllViews();
            TextView t = label("瓶颈在「" + worst.name + "」（" + Math.round(worst.score) + " 分）："
                    + Score.tip(worst.id) + "。这台机器短板就在这里。", Color.parseColor("#F2B544"), 12, true);
            t.setLineSpacing(dp(3), 1f);
            bottleneckBox.addView(t);
        } else {
            bottleneckBox.setVisibility(View.GONE);
        }

        // 分项
        itemsBox.removeAllViews();
        for (Bench.R r : results) {
            LinearLayout c = cardBox();
            LinearLayout h = new LinearLayout(this);
            h.setOrientation(LinearLayout.HORIZONTAL);
            h.setGravity(Gravity.CENTER_VERTICAL);
            h.addView(label(r.name, Color.parseColor("#E8EEF6"), 13.5f, true),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            int col = r.skip ? Color.parseColor("#6C7A8F") : scoreColor(r.score);
            TextView sv = label(r.skip ? "未测" : Math.round(r.score) + " 分", col, 13.5f, true);
            h.addView(sv);
            c.addView(h);

            TextView lv = label(r.label, Color.parseColor("#6C7A8F"), 11.5f, false);
            lv.setPadding(0, dp(4), 0, 0);
            c.addView(lv);

            if (!r.skip) {
                LinearLayout bar = new LinearLayout(this);
                bar.setOrientation(LinearLayout.HORIZONTAL);
                bar.setBackground(bg(Color.parseColor("#161E28"), 0, 3));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, dp(6));
                blp.topMargin = dp(9);
                View fill = new View(this);
                fill.setBackground(bg(col, 0, 3));
                float p = (float) Math.max(0.02, Math.min(1, r.score / 100.0));
                bar.addView(fill, new LinearLayout.LayoutParams(0, -1, p));
                View rest = new View(this);
                bar.addView(rest, new LinearLayout.LayoutParams(0, -1, 1 - p));
                c.addView(bar, blp);

                TextView cm = label(Score.comment(r.id, r.score), Color.parseColor("#9AA7B8"), 11.5f, false);
                cm.setPadding(0, dp(8), 0, 0);
                cm.setLineSpacing(dp(2), 1f);
                c.addView(cm);
            }
            itemsBox.addView(c, mat(9));
        }
    }

    // ---------------- 历史记录 ----------------
    private String[] readHist() {
        String s = getSharedPreferences(PREF, MODE_PRIVATE).getString("h", "");
        if (s == null || s.length() == 0) return new String[0];
        String[] arr = s.split(";");
        int n = 0;
        for (String a : arr) if (a != null && a.length() > 0) n++;
        String[] out = new String[n];
        n = 0;
        for (String a : arr) if (a != null && a.length() > 0) out[n++] = a;
        return out;
    }

    private void saveRun(int score, String grade) {
        StringBuilder sb = new StringBuilder();
        sb.append(System.currentTimeMillis()).append("|").append(score).append("|").append(grade);
        String[] old = readHist();
        int keep = 0;
        for (String o : old) {
            if (keep >= 4) break;
            sb.append(";").append(o);
            keep++;
        }
        getSharedPreferences(PREF, MODE_PRIVATE).edit().putString("h", sb.toString()).apply();
    }

    private void showCompare(int sc, String grade) {
        String[] old = readHist();
        if (old.length == 0) {
            tvPrev.setVisibility(View.GONE);
            return;
        }
        try {
            String[] p = old[0].split("\\|");
            int prev = Integer.parseInt(p[1]);
            long ts = Long.parseLong(p[0]);
            String pg = p.length > 2 ? p[2] : "";
            int diff = sc - prev;
            String d;
            if (diff > 0) d = "+" + diff + "，这次更快";
            else if (diff < 0) d = diff + "（比上次慢，可能后台 APP 或机身温度影响）";
            else d = "持平";
            tvPrev.setVisibility(View.VISIBLE);
            tvPrev.setText("上次 " + prev + " 分（" + pg + "）· "
                    + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ts))
                    + " → 这次 " + sc + " 分（" + d + "）");
        } catch (Throwable e) {
            tvPrev.setVisibility(View.GONE);
        }
    }

    private void renderHist() {
        String[] old = readHist();
        if (old.length == 0) {
            tvHist.setVisibility(View.GONE);
            return;
        }
        StringBuilder sb = new StringBuilder("最近成绩：");
        int n = Math.min(old.length, 5);
        for (int i = 0; i < n; i++) {
            try {
                String[] p = old[i].split("\\|");
                if (p.length < 2) continue;
                sb.append("\n").append(new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                        .format(new Date(Long.parseLong(p[0])))).append("　").append(p[1]).append(" 分");
                if (p.length > 2) sb.append("（").append(p[2]).append("）");
            } catch (Throwable ignored) {
            }
        }
        tvHist.setVisibility(View.VISIBLE);
        tvHist.setText(sb.toString());
    }

    // ---------------- 排行榜 ----------------
    private String rawHist() {
        return getSharedPreferences(PREF, MODE_PRIVATE).getString("h", "");
    }

    private void addMeRow(int sc) {
        TextView t = label("▶  你这台：" + sc + " 分", Color.parseColor("#54D3A0"), 12.5f, true);
        t.setPadding(dp(10), dp(9), dp(10), dp(9));
        t.setBackground(bg(Color.parseColor("#0E2A22"), Color.parseColor("#2A5A4A"), 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        rankBox.addView(t, lp);
    }

    private void renderRank() {
        if (rankBox == null) return;
        rankBox.removeAllViews();
        int sc = (int) Math.round(composite);
        boolean has = composite > 0 && !results.isEmpty();

        if (has) {
            tvRankHead.setText(Rank.positionText(composite));
            tvRankHead.setTextColor(Color.parseColor("#E8EEF6"));
        } else {
            tvRankHead.setText("先点「开始跑分」，你这台就会插进下面这张榜里。");
            tvRankHead.setTextColor(Color.parseColor("#7C8AA0"));
        }

        int idx = has ? Rank.insertIndex(composite) : -1;
        for (int k = 0; k < Rank.BOARD.length; k++) {
            if (has && k == idx) addMeRow(sc);
            Object[] row = Rank.BOARD[k];
            rankBox.addView(kv(String.valueOf(row[0]), "≈ " + row[1] + " 分"));
        }
        if (has && idx >= Rank.BOARD.length) addMeRow(sc);

        long[] best = Rank.best(rawHist());
        if (best != null) {
            TextView b = label("本机最好：" + best[0] + " 分（"
                    + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(best[1])) + "）",
                    Color.parseColor("#7ED9A0"), 11.5f, true);
            b.setPadding(0, dp(10), 0, 0);
            rankBox.addView(b);
        }

        TextView note = label("这张榜按本 APP 自己的评分口径折算，不是安兔兔/GeekBench 实测榜；同一芯片不同散热版本会有出入。",
                Color.parseColor("#5E6B7E"), 10.5f, false);
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(0, dp(10), 0, 0);
        rankBox.addView(note);
    }

    private int scoreColor(double s) {        if (s >= 85) return Color.parseColor("#54D3A0");
        if (s >= 70) return Color.parseColor("#7ED9A0");
        if (s >= 55) return Color.parseColor("#F2B544");
        if (s >= 40) return Color.parseColor("#E89A5A");
        return Color.parseColor("#E45757");
    }

    // ---------------- 压力测试 / 屏幕帧率 ----------------
    private void runStress() {
        if (hw.cores <= 0) {
            Toast.makeText(this, "硬件还没读完，稍等一秒再点", Toast.LENGTH_SHORT).show();
            return;
        }
        btnStress.setEnabled(false);
        btnStress.setText("烤机中…");
        final int cores = hw.cores;
        final int secs = 20;
        new Thread(new Runnable() {
            public void run() {
                Stress.S s;
                try {
                    s = Stress.run(MainActivity.this, secs, cores, new Stress.Callback() {
                        public void tick(final int temp, final int peak, final int left) {
                            ui.post(new Runnable() {
                                public void run() {
                                    tvStress.setText("剩余 " + left + " 秒 · 当前 "
                                            + (temp > 0 ? temp + " ℃" : "温度读不到")
                                            + " · 峰值 " + (peak > 0 ? peak + " ℃" : "—"));
                                }
                            });
                        }
                    });
                } catch (Throwable e) {
                    s = new Stress.S();
                    s.verdict = "压力测试失败：" + e.getClass().getSimpleName() + "（部分 ROM 限制了内核节点读取）";
                }
                final Stress.S fs = s;
                ui.post(new Runnable() {
                    public void run() {
                        btnStress.setEnabled(true);
                        btnStress.setText("再测一次");
                        tvStress.setText(fs.verdict
                                + "\n（只代表当前条件：戴厚壳、边充电、室温高都会更差；刚跑完游戏建议凉 10 分钟再测。）");
                        renderHardware();
                    }
                });
            }
        }, "stressRunner").start();
    }

    private void measureFps() {
        btnFps.setEnabled(false);
        btnFps.setText("采样中…");
        final int[] cnt = {0};
        final long t0 = System.nanoTime();
        final Runnable[] holder = new Runnable[1];
        holder[0] = new Runnable() {
            public void run() {
                cnt[0]++;
                long el = (System.nanoTime() - t0) / 1000000L;
                if (el < 2000) {
                    root.postOnAnimation(holder[0]);
                    return;
                }
                double fps = cnt[0] * 1000.0 / Math.max(1, el);
                btnFps.setEnabled(true);
                btnFps.setText("测屏幕帧率");
                String judge;
                if (fps >= 105) judge = "高刷确实在跑（120Hz 档位）";
                else if (fps >= 80) judge = "高刷在跑但没跑满（约 90Hz 档，或动画被系统限帧）";
                else if (fps >= 50) judge = "60Hz 水平";
                else if (fps >= 25) judge = "帧率偏低（省电模式限帧，或后台有重活）";
                else judge = "掉帧严重（系统限帧或机器太吃力）";
                tvFps.setText(String.format(Locale.CHINA,
                        "实测动画帧率 %.1f fps（%d 帧 / %d ms）— %s", fps, cnt[0], el, judge));
            }
        };
        root.postOnAnimation(holder[0]);
    }

    // ---------------- 复制 ----------------
    private void copyReport() {
        if (results.isEmpty()) {
            Toast.makeText(this, "先跑一次分", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("【手机性能体检】")
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date()));
        sb.append("\n机型：").append(hw.model).append(" / ").append(hw.androidVer);
        sb.append("\n芯片：").append(hw.soc).append(" ｜ CPU：").append(hw.cpuDesc);
        if (chipGrade != null && chipGrade.length() > 0) {
            sb.append("\n芯片档位（推测）：").append(chipGrade);
            if (chipDesc != null && chipDesc.length() > 0) sb.append(" — ").append(chipDesc);
        }
        sb.append("\n内存：").append(Hardware.mb(hw.memTotal)).append(" ｜ 存储：").append(Hardware.mb(hw.storageTotal));
        if (hw.refreshDesc.length() > 0) sb.append("\n屏幕：").append(hw.screenW).append("×").append(hw.screenH)
                .append(" ｜ 刷新率 ").append(hw.refreshDesc);
        if (hw.batteryTempC > 0 || hw.socTempC > 0) {
            sb.append("\n温度：");
            if (hw.batteryTempC > 0) sb.append("电池 ").append(hw.batteryTempC).append("℃");
            if (hw.socTempC > 0) sb.append(hw.batteryTempC > 0 ? " ｜ " : "").append("SoC ").append(hw.socTempC).append("℃");
        }
        if (hw.batteryHealth > 0) sb.append("\n电池健康：").append(hw.batteryHealth).append("%（设计 ")
                .append(hw.batteryMah).append(" mAh / 满充 ").append(hw.batteryNowMah).append(" mAh）");
        int sc = (int) Math.round(composite);
        String[] g = Score.grade(composite);
        sb.append("\n综合分：").append(sc).append(" ｜ 评级 ").append(g[0]).append("（").append(g[1]).append("）");
        for (Bench.R r : results) {
            sb.append("\n").append(r.name).append("：").append(r.label);
            if (!r.skip && r.score > 0) sb.append("（").append(Math.round(r.score)).append(" 分）");
        }
        sb.append("\n").append(g[3]);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("性能体检", sb.toString()));
        Toast.makeText(this, "结果已复制，可直接发微信", Toast.LENGTH_SHORT).show();
    }
}

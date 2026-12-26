package com.ylgc.perfcheck;

import java.util.List;

/** 评分映射与评级（阈值和网页版同一套，方便两个版本对照） */
public class Score {

    // {原始值, 分数}
    public static final double[][] PTS_SINGLE = {{20, 25}, {45, 45}, {75, 60}, {120, 75}, {200, 88}, {320, 100}};
    public static final double[][] PTS_MULTI  = {{60, 25}, {150, 45}, {300, 62}, {600, 78}, {1000, 90}, {1600, 100}};
    public static final double[][] PTS_MEM    = {{2000, 30}, {5000, 50}, {9000, 65}, {14000, 80}, {22000, 92}, {35000, 100}};
    public static final double[][] PTS_STORE  = {{50, 30}, {200, 50}, {500, 65}, {1000, 80}, {2000, 92}, {4000, 100}};
    public static final double[][] PTS_GPU    = {{20, 25}, {60, 45}, {120, 62}, {250, 78}, {450, 90}, {800, 100}};
    public static final double[][] PTS_NET    = {{5, 25}, {20, 45}, {50, 62}, {100, 78}, {200, 90}, {400, 100}};

    public static double map(double v, double[][] pts) {
        if (!(v > 0) || Double.isNaN(v)) return 0;
        if (v <= pts[0][0]) return pts[0][1];
        for (int i = 0; i < pts.length - 1; i++) {
            if (v < pts[i + 1][0]) {
                double k = (v - pts[i][0]) / (pts[i + 1][0] - pts[i][0]);
                return pts[i][1] + k * (pts[i + 1][1] - pts[i][1]);
            }
        }
        return pts[pts.length - 1][1];
    }

    /** 权重（GPU 测不出来时自动跳过并归一化） */
    public static double weight(String id) {
        if ("single".equals(id)) return .22;
        if ("multi".equals(id)) return .20;
        if ("gpu".equals(id)) return .24;
        if ("mem".equals(id)) return .12;
        if ("storage".equals(id)) return .12;
        if ("net".equals(id)) return .10;
        return 0;
    }

    public static double composite(List<Bench.R> list) {
        double sum = 0, wsum = 0;
        for (Bench.R r : list) {
            if (r == null || r.skip || !(r.score > 0)) continue;
            double w = weight(r.id);
            sum += r.score * w;
            wsum += w;
        }
        return wsum > 0 ? sum / wsum : 0;
    }

    /** {等级, 标题, 说明, 颜色} */
    public static String[] grade(double sc) {
        if (sc >= 85) return new String[]{"S", "旗舰级", "#54D3A0",
                "《原神》《崩铁》最高画质基本能稳住，4K 剪辑、本地 AI 生图、多任务重载都不虚。"};
        if (sc >= 70) return new String[]{"A", "高端", "#7ED9A0",
                "王者/和平精英高帧稳，原神中高画质可玩；剪 1080P 视频、几十个 APP 后台都够用。"};
        if (sc >= 55) return new String[]{"B", "中端主力", "#F2B544",
                "主流手游中等画质流畅，原神要降画质；抖音微信多任务正常，短视频剪辑稍慢但能做。"};
        if (sc >= 40) return new String[]{"C", "够用型", "#E89A5A",
                "日常通讯、刷视频、网购没问题；大型游戏建议低画质或别玩，视频剪辑会明显卡。"};
        return new String[]{"D", "入门", "#E45757",
                "只适合打电话、微信、看视频。玩游戏别指望，开两个大 APP 就会卡。"};
    }

    public static String tip(String id) {
        if ("single".equals(id)) return "决定打开 APP、刷短视频、单任务响应快不快";
        if ("multi".equals(id)) return "决定多任务分屏、导出视频、游戏多线程表现";
        if ("gpu".equals(id)) return "决定游戏帧率、画面特效、动画流畅度";
        if ("mem".equals(id)) return "决定开很多 APP 会不会频繁重载、大文件处理";
        if ("storage".equals(id)) return "决定装 APP、拍 4K 视频、拷贝大文件的快慢";
        if ("net".equals(id)) return "决定刷视频、下载更新、云游戏的实际速度";
        return "";
    }

    public static String comment(String id, double s) {
        String[] arr;
        if ("single".equals(id)) arr = new String[]{"单核很猛，点开 APP 干脆利落。", "单核够用，日常操作不拖。", "单核偏弱，开大 APP 会等一下。"};
        else if ("multi".equals(id)) arr = new String[]{"多核调度好，多任务、剪辑、游戏多线程都稳。", "多核正常，同时开几个 APP 没问题。", "多核弱，别同时跑几个重活。"};
        else if ("gpu".equals(id)) arr = new String[]{"图形性能强，主流大作高画质可玩。", "图形够用，中画质游戏没问题。", "图形偏弱，3D 游戏要降画质，玩 2D/休闲没影响。"};
        else if ("mem".equals(id)) arr = new String[]{"内存带宽高，大文件、多 APP 切换不肉。", "内存带宽正常。", "内存带宽偏低，大图大视频处理会慢。"};
        else if ("storage".equals(id)) arr = new String[]{"闪存很快，装 APP、拷文件、拍 4K 都利索。", "闪存正常。", "闪存偏慢，拷贝大文件会等。"};
        else if ("net".equals(id)) arr = new String[]{"网速很好，刷 4K 视频、云游戏都行。", "网速正常，刷视频不卡。", "网速偏慢，高清视频可能转圈（跟运营商/位置有关）。"};
        else return "";
        return s >= 75 ? arr[0] : s >= 50 ? arr[1] : arr[2];
    }
}

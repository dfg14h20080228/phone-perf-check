package com.ylgc.perfcheck;

/**
 * 参考性能榜：按本 APP 自己的评分口径（Score 那套阈值）估算各档芯片的综合分区间，
 * 不是网上跑分榜的实测数据，只用来给你一个"我在什么档次"的位置感。
 * 同一芯片不同散热/降频版本会差一截，仅供参考。
 */
public class Rank {

    // {芯片档位, 参考综合分（取区间中值）}
    public static final Object[][] BOARD = {
            {"骁龙 8 Elite（8 Gen 4）/ 天玑 9400", 93},
            {"骁龙 8 Gen 3 / 天玑 9300", 89},
            {"骁龙 8 Gen 2 / 天玑 9200", 83},
            {"骁龙 8+ Gen 1 / 天玑 9000+", 75},
            {"天玑 9000 / 骁龙 8 Gen 1", 72},
            {"骁龙 888 / 天玑 8100", 67},
            {"骁龙 870 / 天玑 8200", 63},
            {"骁龙 7+ Gen 2 / 天玑 8300", 60},
            {"骁龙 778G / 天玑 1080", 55},
            {"骁龙 7 Gen 3 / 天玑 7200", 52},
            {"骁龙 695 / 天玑 900", 43},
            {"骁龙 680 / 天玑 700", 36},
            {"骁龙 480 / 天玑 6100", 32},
            {"入门 4 系 / 老旧百元机", 24},
    };

    /** 返回应插入的位置（0 表示比榜上所有档都强，等于 BOARD.length 表示垫底） */
    public static int insertIndex(double score) {
        int i = 0;
        for (Object[] row : BOARD) {
            if (score >= (Integer) row[1]) return i;
            i++;
        }
        return BOARD.length;
    }

    /** 一句话定位 */
    public static String positionText(double score) {
        int idx = insertIndex(score);
        int sc = (int) Math.round(score);
        if (idx == 0) {
            return "你这台（" + sc + " 分）比榜上所有参考档位都高——相当于当前旗舰机水平，榜单顶不封顶。";
        }
        if (idx >= BOARD.length) {
            return "你这台（" + sc + " 分）低于榜上所有参考档位，属于入门水平；日常用没问题，重活别指望。";
        }
        String above = (String) BOARD[idx - 1][0];     // 比你高的那一档
        String below = (String) BOARD[idx][0];         // 被你压住的最高一档
        return "你这台（" + sc + " 分）夹在中间：低于「" + above + "」，高于「" + below + "」——榜上第 "
                + (idx + 1) + " 档的位置（共 " + BOARD.length + " 档参考）。";
    }

    /** 本机历史最好成绩（从 SharedPreferences 的 h 字段解析），返回 {分数, 时间戳} 或 null */
    public static long[] best(String hist) {
        if (hist == null || hist.length() == 0) return null;
        int bestScore = -1;
        long bestTs = 0;
        for (String item : hist.split(";")) {
            String[] p = item.split("\\|");
            if (p.length < 2) continue;
            try {
                int s = Integer.parseInt(p[1]);
                long ts = Long.parseLong(p[0]);
                if (s > bestScore) {
                    bestScore = s;
                    bestTs = ts;
                }
            } catch (Throwable ignored) {
            }
        }
        return bestScore < 0 ? null : new long[]{bestScore, bestTs};
    }
}

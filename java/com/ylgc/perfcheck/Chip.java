package com.ylgc.perfcheck;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 芯片档位推测：用 GPU 型号 + SoC 名反推这台机器大概属于哪一档。
 * 不追求 100% 准确（同一 GPU 不同降频版本会有差异），只做"大概什么水平"的判断。
 */
public class Chip {

    private static Pattern ADRENO = Pattern.compile("ADRENO[^0-9]{0,8}(\\d{3})");
    private static Pattern MALI = Pattern.compile("MALI-G(\\d{2,3})");
    private static Pattern XCLIPSE = Pattern.compile("XCLIPSE[^0-9]{0,4}(\\d{3})");

    /** 返回 {档位, 一句话说明}；识别不出来时档位为空串 */
    public static String[] guess(String soc, String gpu) {
        String g = gpu == null ? "" : gpu.toUpperCase();
        String s = soc == null ? "" : soc.toUpperCase();

        int adreno = num(ADRENO, g);
        int mali = num(MALI, g);
        int xcl = num(XCLIPSE, g);

        if (adreno > 0) {
            if (adreno >= 730) return new String[]{"旗舰", "骁龙 8 系旗舰（Adreno " + adreno + "），游戏和剪辑都是顶配水平"};
            if (adreno >= 660) return new String[]{"高端", "骁龙 888/865 那一代的高端（Adreno " + adreno + "），主流大作高画质没问题"};
            if (adreno >= 640) return new String[]{"中高端", "骁龙 778G 级中高端（Adreno " + adreno + "），日常够快，重游戏要降画质"};
            if (adreno >= 610) return new String[]{"中端", "骁龙 6 系中端（Adreno " + adreno + "），日常和轻度游戏够用"};
            return new String[]{"入门", "骁龙 4 系/入门级（Adreno " + adreno + "），只适合日常使用"};
        }
        if (mali > 0) {
            if (mali >= 710) return new String[]{"旗舰", "天玑 9000/9200 级旗舰（Mali-G" + mali + "），性能顶配"};
            if (mali >= 610) return new String[]{"高端", "天玑 8 系级（Mali-G" + mali + "），大作中高画质可玩"};
            if (mali >= 70) return new String[]{"中端", "中端 Mali GPU（Mali-G" + mali + "），日常够用"};
            return new String[]{"入门", "入门级 Mali GPU（Mali-G" + mali + "）"};
        }
        if (xcl > 0) {
            if (xcl >= 900) return new String[]{"旗舰", "三星 Exynos 旗舰（Xclipse " + xcl + "）"};
            return new String[]{"中端", "三星 Exynos（Xclipse " + xcl + "）"};
        }

        // GPU 读不到时按 SoC 型号兜底
        if (s.contains("SM8650") || s.contains("SM8550") || s.contains("SM8450") || s.contains("SM8475"))
            return new String[]{"旗舰", "骁龙 8 系旗舰（" + clean(soc) + "）"};
        if (s.contains("SM8250") || s.contains("SM8150") || s.contains("SM8350"))
            return new String[]{"高端", "骁龙 8 系上一代（" + clean(soc) + "）"};
        if (s.contains("SM7325") || s.contains("SM7250") || s.contains("SM7450"))
            return new String[]{"中高端", "骁龙 7 系（" + clean(soc) + "）"};
        if (s.contains("MT6983") || s.contains("MT6985") || s.contains("MT6989"))
            return new String[]{"旗舰", "天玑 9000 系旗舰（" + clean(soc) + "）"};
        if (s.contains("MT6893") || s.contains("MT6895") || s.contains("MT6897"))
            return new String[]{"高端", "天玑 8000/1200 级（" + clean(soc) + "）"};
        if (s.contains("MT6833") || s.contains("MT6853") || s.contains("MT6789"))
            return new String[]{"中端", "天玑 700/810 级（" + clean(soc) + "）"};
        if (s.contains("KIRIN 9000") || s.contains("KIRIN 9010"))
            return new String[]{"旗舰", "麒麟 9000 系（" + clean(soc) + "）"};
        if (s.contains("KIRIN")) return new String[]{"高端", "麒麟芯片（" + clean(soc) + "）"};
        if (s.contains("TENSOR")) return new String[]{"旗舰", "Google Tensor（" + clean(soc) + "）"};

        return new String[]{"", "GPU 型号读不到，没法推测档位（跑完分看综合分更准）"};
    }

    private static int num(Pattern p, String s) {
        try {
            Matcher m = p.matcher(s);
            if (m.find()) return Integer.parseInt(m.group(1));
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static String clean(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() > 26) t = t.substring(0, 26);
        return t;
    }
}

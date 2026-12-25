package run.halo.bloganalysis;

import java.util.List;
import java.util.Map;

/** 外掛設定。 */
public record Settings(boolean enabled, boolean excludeAdmins, List<String> excludePaths,
                       IpSource ipSource, int ipRetentionDays) {

    public enum IpSource {
        AUTO, CLOUDFLARE, HALO
    }

    public static final Settings DEFAULT =
        new Settings(true, true, List.of(), IpSource.AUTO, 180);

    static Settings from(Map<?, ?> v) {
        var paths = v.get("excludePaths") instanceof String s
            ? s.lines().map(String::strip).filter(l -> l.startsWith("/")).toList()
            : List.<String>of();
        IpSource source;
        try {
            source = IpSource.valueOf(String.valueOf(v.get("ipSource")));
        } catch (IllegalArgumentException e) {
            source = DEFAULT.ipSource();
        }
        int retention;
        try {
            retention = (int) Math.clamp(
                Double.parseDouble(String.valueOf(v.get("ipRetentionDays"))), 0, 36_500);
        } catch (NumberFormatException e) {
            retention = DEFAULT.ipRetentionDays();
        }
        return new Settings(bool(v.get("enabled")), bool(v.get("excludeAdmins")), paths, source,
            retention);
    }

    private static boolean bool(Object o) {
        // 兩個開關預設都是開啟；只有明確關閉才算關閉
        return o == null || Boolean.parseBoolean(o.toString());
    }
}

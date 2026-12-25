package run.halo.bloganalysis.store;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** 不列入統計的訪客與 IP（可為單一位址或 CIDR 網段）。 */
public record Exclusions(Set<String> visitors, Set<String> ips) {

    public static final Exclusions NONE = new Exclusions(Set.of(), Set.of());
    private static final Pattern IP_LITERAL = Pattern.compile("[0-9.]+|[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");

    public Exclusions {
        visitors = visitors == null ? Set.of() : Set.copyOf(visitors);
        ips = ips == null ? Set.of() : Set.copyOf(ips);
    }

    public boolean matches(String visitor, String ip) {
        return visitors.contains(visitor) || matchesIp(ip);
    }

    public boolean matchesIp(String ip) {
        if (ip == null || ips.isEmpty()) {
            return false;
        }
        if (ips.contains(ip)) {
            return true;
        }
        var address = parse(ip);
        return address != null && ips.stream().anyMatch(rule -> inRange(address, rule));
    }

    Exclusions with(String visitor, String ip) {
        return new Exclusions(add(visitors, visitor), add(ips, ip));
    }

    Exclusions without(String visitor, String ip) {
        return new Exclusions(remove(visitors, visitor), remove(ips, ip));
    }

    /** 檢查並正規化使用者輸入的 IP 或網段；格式錯誤時回傳 null。 */
    public static String normalize(String rule) {
        if (rule == null) {
            return null;
        }
        var parts = rule.strip().split("/", -1);
        var address = parse(parts[0]);
        if (address == null || parts.length > 2) {
            return null;
        }
        var host = address.getHostAddress();
        if (parts.length == 1) {
            return host;
        }
        try {
            int bits = Integer.parseInt(parts[1]);
            return bits < 1 || bits > address.getAddress().length * 8 ? null : host + "/" + bits;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean inRange(InetAddress address, String rule) {
        int slash = rule.indexOf('/');
        if (slash < 0) {
            return false;
        }
        var network = parse(rule.substring(0, slash));
        if (network == null || network.getAddress().length != address.getAddress().length) {
            return false;
        }
        int bits = Integer.parseInt(rule.substring(slash + 1));
        byte[] a = address.getAddress();
        byte[] b = network.getAddress();
        for (int i = 0; i < a.length && bits > 0; i++, bits -= 8) {
            int mask = bits >= 8 ? 0xff : 0xff << (8 - bits) & 0xff;
            if ((a[i] & mask) != (b[i] & mask)) {
                return false;
            }
        }
        return true;
    }

    private static InetAddress parse(String literal) {
        // 只接受 IP 字面值，避免 getByName 對任意字串發出 DNS 查詢
        if (literal == null || !IP_LITERAL.matcher(literal).matches()
            || literal.indexOf(':') < 0 && literal.split("\\.", -1).length != 4) {
            return null;
        }
        try {
            return InetAddress.getByName(literal);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private static Set<String> add(Set<String> set, String value) {
        var copy = new LinkedHashSet<>(set);
        if (value != null) {
            copy.add(value);
        }
        return copy;
    }

    private static Set<String> remove(Set<String> set, String value) {
        var copy = new LinkedHashSet<>(set);
        copy.remove(value);
        return copy;
    }
}

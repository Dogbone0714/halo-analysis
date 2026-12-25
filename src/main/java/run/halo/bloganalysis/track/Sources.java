package run.halo.bloganalysis.track;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** 判斷讀者從哪裡來：網址的 utm_source 優先，其次是來源網站，最後是 App 內建瀏覽器。 */
public final class Sources {

    public static final String DIRECT = "直接進站";
    public static final String INTERNAL = "站內";

    /** 網域（含子網域）對應的來源名稱。 */
    private static final Map<String, String> DOMAINS = new LinkedHashMap<>();
    private static final Map<String, String> UTM = Map.ofEntries(
        Map.entry("fb", "Facebook"), Map.entry("facebook", "Facebook"),
        Map.entry("ig", "Instagram"), Map.entry("instagram", "Instagram"),
        Map.entry("line", "LINE"), Map.entry("threads", "Threads"),
        Map.entry("ptt", "PTT"), Map.entry("dcard", "Dcard"),
        Map.entry("google", "Google"), Map.entry("youtube", "YouTube"),
        Map.entry("x", "X"), Map.entry("twitter", "X"), Map.entry("plurk", "噗浪"),
        Map.entry("chatgpt.com", "AI 助理"), Map.entry("newsletter", "電子報"),
        Map.entry("email", "電子報"));

    static {
        String[][] table = {
            {"AI 助理", "chatgpt.com", "openai.com", "perplexity.ai", "claude.ai",
                "gemini.google.com", "copilot.microsoft.com"},
            {"電子郵件", "mail.google.com", "outlook.live.com", "mail.yahoo.com"},
            {"Bing", "bing.com"}, {"DuckDuckGo", "duckduckgo.com"},
            {"Yahoo 奇摩", "yahoo.com"},
            {"Facebook", "facebook.com", "fb.com", "fb.me"},
            {"Instagram", "instagram.com"}, {"Threads", "threads.net", "threads.com"},
            {"LINE", "line.me", "lin.ee", "line.naver.jp"},
            {"PTT", "ptt.cc", "pttweb.cc"}, {"Dcard", "dcard.tw"},
            {"巴哈姆特", "gamer.com.tw"}, {"Mobile01", "mobile01.com"},
            {"噗浪", "plurk.com"}, {"X", "x.com", "twitter.com", "t.co"},
            {"YouTube", "youtube.com", "youtu.be"}, {"GitHub", "github.com"},
            {"方格子", "vocus.cc"},
        };
        for (var row : table) {
            for (int i = 1; i < row.length; i++) {
                DOMAINS.put(row[i], row[0]);
            }
        }
    }

    private Sources() {
    }

    public static String classify(String utmSource, String referrerHost, String siteHost,
        String userAgent) {
        if (utmSource != null && !utmSource.isBlank()) {
            var key = utmSource.strip().toLowerCase(Locale.ROOT);
            return UTM.getOrDefault(key, key.length() > 40 ? key.substring(0, 40) : key);
        }
        if (referrerHost != null && !referrerHost.isEmpty()) {
            if (referrerHost.equalsIgnoreCase(siteHost)) {
                return INTERNAL;
            }
            for (var e : DOMAINS.entrySet()) {
                if (referrerHost.equals(e.getKey()) || referrerHost.endsWith("." + e.getKey())) {
                    return e.getValue();
                }
            }
            // Google 各國網域，例如 google.com.tw；Android 的搜尋 App 會送出套件名稱
            if (referrerHost.matches("(www\\.|news\\.|images\\.)?google\\.[a-z.]{2,6}")
                || referrerHost.startsWith("com.google.android")) {
                return "Google";
            }
            return referrerHost;
        }
        var app = UserAgents.browser(userAgent);
        return app.endsWith("內建瀏覽器") ? app.replace(" 內建瀏覽器", "") : DIRECT;
    }

    public static String host(String url) {
        try {
            var host = url == null || url.isBlank() ? null : URI.create(url).getHost();
            return host == null ? null : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

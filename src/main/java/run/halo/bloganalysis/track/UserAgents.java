package run.halo.bloganalysis.track;

import java.util.regex.Pattern;

/** 從 User-Agent 判斷裝置、瀏覽器、作業系統與爬蟲。 */
public final class UserAgents {

    private static final Pattern BOT = Pattern.compile(
        "(?<!cu)bot\\b|(?<!cu)bot[/;_-]|crawl|spider|slurp|preview|facebookexternalhit|facebookcatalog|meta-external|"
            + "headless|phantom|puppeteer|playwright|selenium|lighthouse|pagespeed|pingdom|uptime|"
            + "monitor|curl/|wget|python|java/|okhttp|go-http|axios|node-fetch|scrapy|httpclient|"
            + "libwww|feedfetcher|mediapartners|google-inspectiontool|googleother|bytespider|"
            + "gptbot|chatgpt-user|claude-web|claude-user|perplexity|archiver|validator",
        Pattern.CASE_INSENSITIVE);

    private UserAgents() {
    }

    public static boolean isBot(String ua) {
        return ua == null || ua.length() < 20 || BOT.matcher(ua).find();
    }

    public static String device(String ua) {
        if (ua.contains("iPad") || ua.contains("Tablet")
            || ua.contains("Android") && !ua.contains("Mobile")) {
            return "平板";
        }
        return ua.contains("Mobile") || ua.contains("iPhone") || ua.contains("Android")
            ? "手機" : "電腦";
    }

    public static String browser(String ua) {
        if (ua.contains("Line/")) {
            return "LINE 內建瀏覽器";
        }
        if (ua.contains("FBAN") || ua.contains("FBAV")) {
            return "Facebook 內建瀏覽器";
        }
        if (ua.contains("Instagram")) {
            return "Instagram 內建瀏覽器";
        }
        if (ua.contains("Barcelona")) {
            return "Threads 內建瀏覽器";
        }
        if (ua.contains("Edg")) {
            return "Edge";
        }
        if (ua.contains("OPR/") || ua.contains("Opera")) {
            return "Opera";
        }
        if (ua.contains("SamsungBrowser")) {
            return "Samsung 瀏覽器";
        }
        if (ua.contains("Firefox") || ua.contains("FxiOS")) {
            return "Firefox";
        }
        if (ua.contains("Chrome") || ua.contains("CriOS")) {
            return "Chrome";
        }
        return ua.contains("Safari") ? "Safari" : "其他";
    }

    public static String os(String ua) {
        if (ua.contains("iPhone") || ua.contains("iPad")) {
            return "iOS";
        }
        if (ua.contains("Android")) {
            return "Android";
        }
        if (ua.contains("Windows")) {
            return "Windows";
        }
        if (ua.contains("Mac OS X") || ua.contains("Macintosh")) {
            return "macOS";
        }
        return ua.contains("Linux") || ua.contains("CrOS") ? "Linux" : "其他";
    }
}

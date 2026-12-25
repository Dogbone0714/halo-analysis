package run.halo.bloganalysis.analytics;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** 檢查一篇文章的標題、摘要與結構。內容可以是 HTML 或 Markdown。 */
public final class DraftChecker {

    public enum Status {
        GOOD, WARN
    }

    public record Draft(String title, String excerpt, String content) {
    }

    public record Check(String item, Status status, String message) {
    }

    public record Result(int score, int words, int minutes, List<Check> checks) {
    }

    private static final Pattern CODE = Pattern.compile(
        "(?s)<pre\\b.*?</pre>|<script\\b.*?</script>|<style\\b.*?</style>|```.*?```");
    private static final Pattern HTML_IMAGE = Pattern.compile("(?i)<img\\b[^>]*>");
    private static final Pattern MD_IMAGE = Pattern.compile("!\\[([^\\]]*)]\\([^)]*\\)");
    private static final Pattern ALT = Pattern.compile("(?i)\\balt\\s*=\\s*(\"[^\"]*\\S[^\"]*\"|'[^']*\\S[^']*')");
    private static final Pattern HEADING =
        Pattern.compile("(?im)<h[2-4]\\b|^#{2,4}\\s+\\S");
    private static final Pattern LINK =
        Pattern.compile("(?i)<a\\b[^>]*href|(?<!!)\\[[^\\]]+]\\([^)]+\\)");
    private static final Pattern PARAGRAPH = Pattern.compile("(?i)</(?:p|li|t[dhr]|h[1-6]|div|blockquote)>|<br\\s*/?>|\\n\\s*\\n");
    private static final Pattern WORD = Pattern.compile("\\p{IsHan}|[\\p{L}\\p{N}]+");

    private DraftChecker() {
    }

    public static Result check(Draft draft) {
        var title = text(draft.title());
        var excerpt = text(draft.excerpt());
        var body = CODE.matcher(draft.content() == null ? "" : draft.content()).replaceAll("");
        var checks = new ArrayList<Check>();

        double width = width(title);
        if (title.isEmpty()) {
            warn(checks, "標題長度", "還沒有標題。");
        } else if (width < 8) {
            warn(checks, "標題長度", "標題約 %d 字，偏短，可以補上讀者會搜尋的關鍵字。".formatted(round(width)));
        } else if (width > 32) {
            warn(checks, "標題長度", "標題約 %d 字，搜尋結果大約只顯示前 30 字，請把重點放前面或縮短。"
                .formatted(round(width)));
        } else {
            good(checks, "標題長度", "標題約 %d 字，搜尋結果大致能完整顯示。".formatted(round(width)));
        }

        double excerptWidth = width(excerpt);
        if (excerpt.isEmpty()) {
            warn(checks, "摘要", "沒有自訂摘要，搜尋與社群分享時會自動擷取內文開頭。");
        } else if (excerptWidth < 40) {
            warn(checks, "摘要", "摘要約 %d 字，建議寫到 40–120 字，說清楚讀者能得到什麼。"
                .formatted(round(excerptWidth)));
        } else {
            good(checks, "摘要", "摘要約 %d 字。".formatted(round(excerptWidth)));
        }

        var plain = body.replaceAll("]\\([^)]*\\)", "]"); // Markdown 連結的網址不算字數
        int words = words(text(plain));
        if (words < 300) {
            warn(checks, "內文長度", "內文約 %d 字，若要讓讀者解決問題，可以再補充步驟、例子或圖片。"
                .formatted(words));
        } else {
            good(checks, "內文長度", "內文約 %,d 字。".formatted(words));
        }

        int headings = count(HEADING, body);
        if (words >= 600 && headings < 2) {
            warn(checks, "小標題", "內文較長但只有 %d 個小標題，讀者不容易快速找到重點。".formatted(headings));
        } else {
            good(checks, "小標題", headings == 0 ? "文章較短，不一定需要小標題。"
                : "有 %d 個小標題。".formatted(headings));
        }

        int longest = PARAGRAPH.splitAsStream(plain).mapToInt(p -> words(text(p))).max().orElse(0);
        if (longest > 250) {
            warn(checks, "段落長度", "最長的段落約 %d 字，用手機閱讀會很吃力，建議拆開。".formatted(longest));
        } else {
            good(checks, "段落長度", "段落長度適合手機閱讀。");
        }

        int images = 0;
        int missingAlt = 0;
        var html = HTML_IMAGE.matcher(body);
        while (html.find()) {
            images++;
            if (!ALT.matcher(html.group()).find()) {
                missingAlt++;
            }
        }
        var md = MD_IMAGE.matcher(body);
        while (md.find()) {
            images++;
            if (md.group(1).isBlank()) {
                missingAlt++;
            }
        }
        if (images == 0) {
            warn(checks, "圖片", "沒有圖片，可以加一張截圖或示意圖。");
        } else if (missingAlt > 0) {
            warn(checks, "圖片", "%d 張圖片中有 %d 張沒有替代文字，圖片搜尋與報讀軟體看不懂。"
                .formatted(images, missingAlt));
        } else {
            good(checks, "圖片", "%d 張圖片都有替代文字。".formatted(images));
        }

        int links = count(LINK, body);
        if (links == 0) {
            warn(checks, "連結", "沒有任何連結，可以連到自己的相關文章，讓讀者繼續看。");
        } else {
            good(checks, "連結", "有 %d 個連結。".formatted(links));
        }
        return result(words, checks);
    }

    /** 加上用語檢查的結果。{@code suggestion} 為 null 表示標題沒有需要修改的用語。 */
    public static Result withWording(Result result, String suggestion) {
        var checks = new ArrayList<>(result.checks());
        if (suggestion == null) {
            good(checks, "台灣用語", "標題使用台灣用語。");
        } else {
            warn(checks, "台灣用語", "標題可以改為「" + suggestion + "」。");
        }
        return result(result.words(), checks);
    }

    private static Result result(int words, List<Check> checks) {
        long good = checks.stream().filter(c -> c.status() == Status.GOOD).count();
        return new Result((int) Math.round(good * 100.0 / checks.size()), words,
            Math.max(1, Math.round(words / 400f)), List.copyOf(checks));
    }

    /** 中文一字算一字，英數字連續算一字。 */
    static int words(String text) {
        return count(WORD, text);
    }

    /** 顯示寬度，以一個中文字為 1，英數字為 0.5。 */
    static double width(String text) {
        return text.codePoints().mapToDouble(c -> c < 0x2E80 ? 0.5 : 1).sum();
    }

    private static String text(String html) {
        return html == null ? "" : html.replaceAll("<[^>]*>", " ")
            .replaceAll("&[a-zA-Z#0-9]+;", " ").replaceAll("\\s+", " ").strip();
    }

    private static int count(Pattern pattern, String text) {
        return (int) pattern.matcher(text).results().count();
    }

    private static long round(double value) {
        return Math.round(value);
    }

    private static void good(List<Check> checks, String item, String message) {
        checks.add(new Check(item, Status.GOOD, message));
    }

    private static void warn(List<Check> checks, String item, String message) {
        checks.add(new Check(item, Status.WARN, message));
    }
}

package run.halo.bloganalysis.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import run.halo.bloganalysis.analytics.DraftChecker.Draft;
import run.halo.bloganalysis.analytics.DraftChecker.Status;

class DraftCheckerTest {

    static Status status(DraftChecker.Result r, String item) {
        return r.checks().stream().filter(c -> c.item().equals(item)).findFirst().orElseThrow()
            .status();
    }

    @Test
    void countsWordsLikeAReader() {
        assertThat(DraftChecker.words("我用 Halo 2 寫部落格")).isEqualTo(8);
        assertThat(DraftChecker.width("Halo 部落格")).isEqualTo(5.5);
    }

    @Test
    void acceptsGoodPostInBothFormats() {
        var text = "這是一段說明。".repeat(20);
        var html = ("<h2>段落</h2><p>" + text + "</p>").repeat(4)
            + "<img src=a.png alt=\"截圖\"><a href=\"/b\">相關文章</a>";
        var md = ("## 段落\n\n" + text + "\n\n").repeat(4) + "![截圖](a.png)\n[相關文章](/b)";
        for (var content : new String[] {html, md}) {
            var r = DraftChecker.check(
                new Draft("郵局包裹怎麼寄最划算", "說明郵局包裹的寄法、費用與常見錯誤。".repeat(3), content));
            assertThat(r.score()).as(content).isEqualTo(100);
        }
    }

    @Test
    void warnsAboutProblems() {
        var r = DraftChecker.check(new Draft("長標題".repeat(20), "",
            "<p>" + "字".repeat(700) + "</p><img src=a.png><img src=b.png alt=\"\">"));
        for (var item : new String[] {"標題長度", "摘要", "小標題", "段落長度", "圖片", "連結"}) {
            assertThat(status(r, item)).as(item).isEqualTo(Status.WARN);
        }
        assertThat(DraftChecker.check(new Draft(null, null, null)).words()).isZero();
        assertThat(status(DraftChecker.withWording(r, "影片"), "台灣用語")).isEqualTo(Status.WARN);
    }

    @Test
    void ignoresCodeBlocks() {
        assertThat(DraftChecker.check(new Draft("標題", "", "```\n## 不是標題 程式\n```\n<pre>程式</pre>文字"))
            .words()).isEqualTo(2);
    }
}

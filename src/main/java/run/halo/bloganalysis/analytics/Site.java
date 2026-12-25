package run.halo.bloganalysis.analytics;

import java.time.Instant;
import java.util.List;

/** 部落格內容的快照。 */
public record Site(List<Post> posts, List<CommentInfo> comments) {

    /**
     * 一篇文章。{@code visits} 是 Halo 內建的累計瀏覽，{@code since} 是開始累計的時間
     * （發布時間與搬進 Halo 的時間取較晚者）。
     */
    public record Post(String name, String title, String permalink, Instant publishTime,
                       Instant modifyTime, Instant since, boolean published, boolean scheduled,
                       List<String> categories, List<String> tags, int visits, int upvotes,
                       int comments, String excerpt, boolean autoExcerpt, String cover,
                       String snapshot) {
    }

    public record CommentInfo(Instant time, String post) {
    }

    /** 讀者現在看得到的文章。 */
    public List<Post> publicPosts() {
        return posts.stream().filter(Post::published).toList();
    }
}

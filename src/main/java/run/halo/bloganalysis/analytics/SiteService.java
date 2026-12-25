package run.halo.bloganalysis.analytics;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.content.PostContentService;
import run.halo.app.core.extension.content.Category;
import run.halo.app.core.extension.content.Comment;
import run.halo.app.core.extension.content.Post;
import run.halo.app.core.extension.content.Reply;
import run.halo.app.core.extension.content.Tag;
import run.halo.app.extension.Extension;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.ReactiveExtensionClient;
import tools.jackson.databind.json.JsonMapper;

/** 讀取文章、分類、標籤與留言。 */
@Component
public class SiteService {

    private static final long TTL_MILLIS = 30_000;

    private final ReactiveExtensionClient client;
    private final PostContentService contents;
    private volatile Cached cached;

    private record Cached(Site site, Map<String, String> byPath, long expiresAt) {
    }

    public SiteService(ReactiveExtensionClient client, PostContentService contents) {
        this.client = client;
        this.contents = contents;
    }

    public Mono<Site> get() {
        return load().map(Cached::site);
    }

    /** 查詢某個路徑對應的文章名稱；不是文章時回傳空值。 */
    public Mono<String> postAt(String path) {
        return load().mapNotNull(c -> c.byPath().get(path));
    }

    /** 文章已發布版本的 HTML。 */
    public Mono<String> content(Site.Post post) {
        if (post.snapshot() == null) {
            return Mono.empty();
        }
        return contents.getReleaseContent(post.name())
            .map(w -> Objects.requireNonNullElse(w.getContent(), ""));
    }

    private Mono<Cached> load() {
        var current = cached;
        if (current != null && System.currentTimeMillis() < current.expiresAt()) {
            return Mono.just(current);
        }
        return Mono.zip(
                all(Post.class).collectList(),
                all(Category.class).collectMap(c -> c.getMetadata().getName(),
                    c -> c.getSpec().getDisplayName()),
                all(Tag.class).collectMap(t -> t.getMetadata().getName(),
                    t -> t.getSpec().getDisplayName()),
                all(Comment.class).collectList(),
                all(Reply.class).collectList())
            .map(t -> {
                var posts = t.getT1().stream()
                    .filter(p -> !Boolean.TRUE.equals(p.getSpec().getDeleted()))
                    .map(p -> post(p, t.getT2(), t.getT3())).toList();
                var site = new Site(posts, comments(t.getT4(), t.getT5()));
                var byPath = posts.stream().filter(p -> p.permalink() != null)
                    .collect(Collectors.toMap(p -> decodedPath(p.permalink()), Site.Post::name,
                        (a, b) -> a));
                var fresh = new Cached(site, byPath, System.currentTimeMillis() + TTL_MILLIS);
                cached = fresh;
                return fresh;
            });
    }

    private <E extends Extension> Flux<E> all(Class<E> type) {
        return client.listAll(type, new ListOptions(), Sort.unsorted())
            .filter(e -> e.getMetadata().getDeletionTimestamp() == null);
    }

    private static Site.Post post(Post post, Map<String, String> categories,
        Map<String, String> tags) {
        var spec = post.getSpec();
        var meta = post.getMetadata();
        var status = post.getStatus();
        var labels = Objects.requireNonNullElse(meta.getLabels(), Map.<String, String>of());
        boolean published = "true".equals(labels.get(Post.PUBLISHED_LABEL))
            && spec.getVisible() == Post.VisibleEnum.PUBLIC;
        boolean scheduled = !published && Boolean.TRUE.equals(spec.getPublish())
            && spec.getPublishTime() != null && spec.getPublishTime().isAfter(Instant.now());
        var created = meta.getCreationTimestamp();
        var since = spec.getPublishTime() == null
            || created != null && created.isAfter(spec.getPublishTime())
            ? created : spec.getPublishTime();
        var annotations = Objects.requireNonNullElse(meta.getAnnotations(), Map.<String, String>of());
        var stats = stats(annotations.get(Post.STATS_ANNO));
        var excerpt = spec.getExcerpt();
        return new Site.Post(meta.getName(), spec.getTitle(),
            status == null ? null : status.getPermalink(), spec.getPublishTime(),
            status == null ? null : status.getLastModifyTime(), since, published, scheduled,
            names(spec.getCategories(), categories), names(spec.getTags(), tags),
            stats.getOrDefault("visit", 0), stats.getOrDefault("upvote", 0),
            stats.getOrDefault("approvedComment", 0),
            excerpt == null ? null : excerpt.getRaw(),
            excerpt == null || Boolean.TRUE.equals(excerpt.getAutoGenerate()), spec.getCover(),
            spec.getReleaseSnapshot());
    }

    private static Map<String, Integer> stats(String json) {
        if (json == null) {
            return Map.of();
        }
        try {
            var node = JsonMapper.shared().readTree(json);
            return Map.of("visit", node.path("visit").asInt(0),
                "upvote", node.path("upvote").asInt(0),
                "approvedComment", node.path("approvedComment").asInt(0));
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    private static List<Site.CommentInfo> comments(List<Comment> comments, List<Reply> replies) {
        var result = new ArrayList<Site.CommentInfo>();
        var postOf = new java.util.HashMap<String, String>();
        for (var c : comments) {
            var ref = c.getSpec().getSubjectRef();
            var post = ref != null && Post.KIND.equals(ref.getKind()) ? ref.getName() : null;
            postOf.put(c.getMetadata().getName(), post == null ? "" : post);
            add(result, c.getSpec(), c.getMetadata().getCreationTimestamp(), post);
        }
        for (var r : replies) {
            var post = postOf.get(r.getSpec().getCommentName());
            add(result, r.getSpec(), r.getMetadata().getCreationTimestamp(),
                post == null || post.isEmpty() ? null : post);
        }
        return result;
    }

    private static void add(List<Site.CommentInfo> target, Comment.BaseCommentSpec spec,
        Instant created, String post) {
        var time = spec.getCreationTime() == null ? created : spec.getCreationTime();
        if (Boolean.TRUE.equals(spec.getApproved()) && !Boolean.TRUE.equals(spec.getHidden())
            && time != null) {
            target.add(new Site.CommentInfo(time, post));
        }
    }

    private static List<String> names(List<String> ids, Map<String, String> names) {
        return ids == null ? List.of()
            : ids.stream().map(names::get).filter(Objects::nonNull).toList();
    }

    /** 永久連結可能是完整網址，也可能經過編碼；統一成解碼後的路徑。 */
    static String decodedPath(String permalink) {
        var path = permalink;
        try {
            if (permalink.startsWith("http")) {
                path = URI.create(permalink).getRawPath();
            }
            path = URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            // 保留原值，頂多這篇文章對不上路徑
        }
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1)
            : path;
    }
}

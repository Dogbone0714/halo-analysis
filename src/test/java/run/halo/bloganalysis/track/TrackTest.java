package run.halo.bloganalysis.track;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import run.halo.bloganalysis.Settings.IpSource;

class TrackTest {

    static final String IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) "
        + "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1";
    static final String CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
        + "(KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36";

    @Test
    void recognizesBotsButNotReaders() {
        for (var bot : new String[] {null, "", "curl/8.0",
            "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
            "Mozilla/5.0 (compatible; bingbot/2.0; +http://www.bing.com/bingbot.htm)",
            "Mozilla/5.0 AppleWebKit/537.36 (KHTML, like Gecko; compatible; GPTBot/1.2)",
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)",
            CHROME.replace("Chrome/", "HeadlessChrome/")}) {
            assertThat(UserAgents.isBot(bot)).as(String.valueOf(bot)).isTrue();
        }
        for (var reader : new String[] {IPHONE, CHROME, IPHONE + " Line/14.0",
            "Mozilla/5.0 (Linux; Android 14; CUBOT X70) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/130.0.0.0 Mobile Safari/537.36"}) {
            assertThat(UserAgents.isBot(reader)).as(reader).isFalse();
        }
    }

    @Test
    void readsDevice() {
        assertThat(UserAgents.device(IPHONE)).isEqualTo("手機");
        assertThat(UserAgents.os(IPHONE)).isEqualTo("iOS");
        assertThat(UserAgents.browser(IPHONE)).isEqualTo("Safari");
        assertThat(UserAgents.device(CHROME)).isEqualTo("電腦");
        assertThat(UserAgents.browser(CHROME)).isEqualTo("Chrome");
    }

    @Test
    void classifiesSources() {
        assertThat(source(null, "www.google.com.tw")).isEqualTo("Google");
        assertThat(source(null, "l.facebook.com")).isEqualTo("Facebook");
        assertThat(source(null, "www.ptt.cc")).isEqualTo("PTT");
        assertThat(source(null, "l.threads.com")).isEqualTo("Threads");
        assertThat(source(null, "tw.search.yahoo.com")).isEqualTo("Yahoo 奇摩");
        assertThat(source(null, "mail.google.com")).isEqualTo("電子郵件");
        assertThat(source(null, "netflix.com")).isEqualTo("netflix.com");
        assertThat(source(null, "blog.example.tw")).isEqualTo(Sources.INTERNAL);
        assertThat(source(null, null)).isEqualTo(Sources.DIRECT);
        assertThat(source("FB", "www.google.com")).isEqualTo("Facebook");
        assertThat(Sources.classify(null, null, "blog.example.tw", IPHONE + " Line/14.0"))
            .isEqualTo("LINE");
    }

    private static String source(String utm, String host) {
        return Sources.classify(utm, host, "blog.example.tw", CHROME);
    }

    @Test
    void normalizesPaths() {
        assertThat(CollectEndpoint.path("/archives/%E6%B8%AC%E8%A9%A6/?a=1#b"))
            .isEqualTo("/archives/測試");
        assertThat(CollectEndpoint.path("/")).isEqualTo("/");
        assertThat(CollectEndpoint.path("/a+b")).isEqualTo("/a+b");
        assertThat(CollectEndpoint.path("https://evil.example/")).isNull();
        assertThat(CollectEndpoint.path("/%zz")).isNull();
    }

    @Test
    void readsIpFromCloudflareOnlyWhenAppropriate() {
        var direct = MockServerHttpRequest.get("/")
            .remoteAddress(new java.net.InetSocketAddress("198.51.100.7", 1));
        assertThat(ClientInfo.ip(direct.build(), IpSource.AUTO)).isEqualTo("198.51.100.7");
        direct.header("CF-Connecting-IP", "203.0.113.9");
        assertThat(ClientInfo.ip(direct.build(), IpSource.AUTO)).isEqualTo("198.51.100.7");
        assertThat(ClientInfo.ip(direct.build(), IpSource.CLOUDFLARE)).isEqualTo("203.0.113.9");
        direct.header("CF-Ray", "abc-TPE");
        assertThat(ClientInfo.ip(direct.build(), IpSource.AUTO)).isEqualTo("203.0.113.9");
        assertThat(ClientInfo.ip(direct.build(), IpSource.HALO)).isEqualTo("198.51.100.7");
    }

    @Test
    void treatsOnlyPrivilegedRolesAsStaff() {
        assertThat(staff("ROLE_anonymous")).isFalse();
        assertThat(staff("ROLE_authenticated", "ROLE_guest")).isFalse();
        assertThat(staff("ROLE_authenticated", "ROLE_super-role")).isTrue();
    }

    private static boolean staff(String... roles) {
        return ClientInfo.isStaff(UsernamePasswordAuthenticationToken.authenticated("u", "",
            AuthorityUtils.createAuthorityList(roles)));
    }

    @Test
    void recognizesInteractions() {
        var api = "/apis/api.halo.run/v1alpha1/";
        assertThat(type(api + "trackers/upvote")).isEqualTo("upvote");
        assertThat(type(api + "comments")).isEqualTo("comment");
        assertThat(type(api + "comments/c1/reply")).isEqualTo("comment");
        assertThat(type(api + "trackers/counter")).isNull();
    }

    private static String type(String path) {
        return InteractionWebFilter.type(MockServerHttpRequest.post(path).build());
    }
}

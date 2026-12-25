package run.halo.bloganalysis.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class ExclusionsTest {

    @Test
    void normalizesAndRejectsInvalidRules() {
        assertThat(Exclusions.normalize(" 203.0.113.5 ")).isEqualTo("203.0.113.5");
        assertThat(Exclusions.normalize("203.0.113.0/24")).isEqualTo("203.0.113.0/24");
        assertThat(Exclusions.normalize("2001:db8::1")).isEqualTo("2001:db8:0:0:0:0:0:1");
        for (var bad : new String[] {null, "", "example.com", "1", "1.2.3", "300.1.1.1", "1.2.3.4/0",
            "1.2.3.4/33", "1.2.3.4/x", "1.2.3.4/8/8", "::1/129"}) {
            assertThat(Exclusions.normalize(bad)).as(String.valueOf(bad)).isNull();
        }
    }

    @Test
    void matchesAddressRangeAndVisitor() {
        var e = new Exclusions(Set.of("v"), Set.of("10.0.0.0/9", "2001:db8:0:0:0:0:0:0/64"));
        assertThat(e.matchesIp("10.127.1.1")).isTrue();
        assertThat(e.matchesIp("10.128.1.1")).isFalse();
        assertThat(e.matchesIp("2001:db8:0:0:1:2:3:4")).isTrue();
        assertThat(e.matchesIp("2001:db8:0:1:0:0:0:1")).isFalse();
        assertThat(e.matchesIp(null)).isFalse();
        assertThat(e.matches("v", null)).isTrue();
    }
}

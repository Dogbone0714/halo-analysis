package run.halo.bloganalysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import run.halo.bloganalysis.Settings.IpSource;

class SettingsTest {

    @Test
    void usesDefaultsForMissingOrInvalidValues() {
        assertThat(Settings.from(Map.of())).isEqualTo(Settings.DEFAULT);
        assertThat(Settings.from(Map.of("ipSource", "NOPE", "ipRetentionDays", "abc")))
            .isEqualTo(Settings.DEFAULT);
    }

    @Test
    void readsValues() {
        var s = Settings.from(Map.of("enabled", false, "excludeAdmins", "false",
            "excludePaths", " /a \nbad\n/b", "ipSource", "HALO", "ipRetentionDays", "0"));
        assertThat(s.enabled()).isFalse();
        assertThat(s.excludeAdmins()).isFalse();
        assertThat(s.excludePaths()).containsExactly("/a", "/b");
        assertThat(s.ipSource()).isEqualTo(IpSource.HALO);
        assertThat(s.ipRetentionDays()).isZero();
    }
}

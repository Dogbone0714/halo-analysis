package run.halo.bloganalysis.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AnalysisServiceTest {

    @Test
    void doesNotTreatTaiVariantAsWordingMistake() {
        assertThat(AnalysisService.keepTai("台南散步", "臺南散步")).isEqualTo("台南散步");
        assertThat(AnalysisService.keepTai("臺灣與台南", "臺灣與臺南")).isEqualTo("臺灣與台南");
        assertThat(AnalysisService.keepTai("台灣視頻教學", "臺灣影片教學")).isEqualTo("台灣影片教學");
        assertThat(AnalysisService.keepTai("台灣博客", "臺灣部落格")).isEqualTo("台灣部落格");
    }
}

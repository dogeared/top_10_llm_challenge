package dev.dogeared.admin.ui;

import dev.dogeared.model.PrizeFunnel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FunnelTabTest {

    @Test
    void summarize_showsStepConversion() {
        PrizeFunnel f = new PrizeFunnel("evt", 10, 5, 4, List.of());

        assertThat(FunnelTab.summarize(f))
            .isEqualTo("Solved: 10  →  Proof submitted: 5 (50%)  →  Gift card ordered: 4 (80%)");
    }

    @Test
    void summarize_flagsMissingSolvedCountAndSkipsPercent() {
        PrizeFunnel f = new PrizeFunnel("evt", null, 5, 0, List.of());

        assertThat(FunnelTab.summarize(f))
            .isEqualTo("Solved: " + FunnelTab.SOLVED_UNAVAILABLE
                + "  →  Proof submitted: 5  →  Gift card ordered: 0 (0%)");
    }

    @Test
    void summarize_avoidsDivideByZero() {
        PrizeFunnel f = new PrizeFunnel("evt", 0, 0, 0, List.of());

        assertThat(FunnelTab.summarize(f)).doesNotContain("%");
    }
}

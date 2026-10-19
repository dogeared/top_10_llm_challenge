package dev.dogeared.admin.ui;

import dev.dogeared.model.PrizeFunnel;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FunnelCsvTest {

    private static String render(PrizeFunnel f) {
        return new String(FunnelCsv.render(f), StandardCharsets.UTF_8);
    }

    @Test
    void rendersHeaderAndOneRowPerPlayer() {
        PrizeFunnel f = new PrizeFunnel("telus", 5, 2, 1, List.of(
            new PrizeFunnel.Player("GITHUB", "alice", "c1", "2026-10-01T00:00:00Z", "USD", "ord-1", "po-1"),
            new PrizeFunnel.Player("GITLAB", "bob", "c2", "2026-10-02T00:00:00Z", "CAD", null, null)));

        assertThat(render(f)).isEqualTo("﻿"
            + "event,scm,account,proof_submitted_at,currency,gift_card,egifter_order_id,po_number\r\n"
            + "telus,GITHUB,alice,2026-10-01T00:00:00Z,USD,ordered,ord-1,po-1\r\n"
            + "telus,GITLAB,bob,2026-10-02T00:00:00Z,CAD,not ordered,,\r\n");
    }

    @Test
    void emptyFunnelStillHasHeader() {
        assertThat(render(new PrizeFunnel("telus", null, 0, 0, List.of())))
            .isEqualTo("﻿" + String.join(",", FunnelCsv.HEADER) + "\r\n");
    }

    @Test
    void unknownProviderWithNoUsernameIsBlankNotNull() {
        PrizeFunnel f = new PrizeFunnel("telus", null, 1, 0, List.of(
            new PrizeFunnel.Player("unknown", null, "c1", null, null, null, null)));

        assertThat(render(f)).contains("telus,unknown,,,,not ordered,,\r\n");
    }

    @Test
    void quotesCommasQuotesAndNewlines() {
        assertThat(FunnelCsv.cell("a,b")).isEqualTo("\"a,b\"");
        assertThat(FunnelCsv.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(FunnelCsv.cell("a\nb")).isEqualTo("\"a\nb\"");
    }

    @Test
    void defusesSpreadsheetFormulas() {
        assertThat(FunnelCsv.cell("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(FunnelCsv.cell("+1")).isEqualTo("'+1");
        assertThat(FunnelCsv.cell("-1")).isEqualTo("'-1");
        assertThat(FunnelCsv.cell("@sum")).isEqualTo("'@sum");
        assertThat(FunnelCsv.cell("plain")).isEqualTo("plain");
    }

    @Test
    void fileNameIsSafe() {
        assertThat(FunnelCsv.fileName("telus")).isEqualTo("funnel-telus.csv");
        assertThat(FunnelCsv.fileName("../a b")).isEqualTo("funnel-.._a_b.csv");
    }
}

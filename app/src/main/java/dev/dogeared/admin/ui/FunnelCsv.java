package dev.dogeared.admin.ui;

import dev.dogeared.model.PrizeFunnel;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * CSV for the funnel export: one row per proof submitter, RFC 4180 quoting, CRLF line ends.
 *
 * <p>Cells are neutralised against spreadsheet formula injection: the data is user-influenced
 * (SCM usernames, URLs) and this file is meant to be opened in Excel/Sheets.
 */
final class FunnelCsv {

    static final List<String> HEADER = List.of(
        "event", "scm", "account", "proof_submitted_at", "currency", "gift_card", "egifter_order_id", "po_number");

    private FunnelCsv() {}

    static byte[] render(PrizeFunnel funnel) {
        StringBuilder out = new StringBuilder("﻿"); // BOM so Excel reads UTF-8
        line(out, HEADER);
        for (PrizeFunnel.Player p : funnel.players()) {
            line(out, List.of(
                funnel.eventName(), p.provider(), nullToEmpty(p.username()), nullToEmpty(p.proofAt()),
                nullToEmpty(p.currency()), p.ordered() ? "ordered" : "not ordered",
                nullToEmpty(p.orderId()), nullToEmpty(p.poNumber())));
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String fileName(String eventName) {
        return "funnel-" + eventName.replaceAll("[^A-Za-z0-9._-]", "_") + ".csv";
    }

    static String cell(String value) {
        String v = value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            v = "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    private static void line(StringBuilder out, List<String> cells) {
        out.append(String.join(",", cells.stream().map(FunnelCsv::cell).toList())).append("\r\n");
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}

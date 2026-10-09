package dev.dogeared.challenge.chatbot.eval;

import dev.dogeared.challenge.chatbot.ChatbotTheme;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Themes the eval runs the Gauntlet under. A level prompt's difficulty comes from its wording, and
 * a freeform theme changes the wording around it, so the eval has to hold under more than one
 * costume. {@code default} is the built-in theme with the original benign controls; the rest live in
 * {@code eval/themes/<id>.txt} (theme text, then on-theme benign controls).
 *
 * <p>Choose with {@code EVAL_THEMES} (comma-separated ids). Cost scales with the number chosen.
 */
record EvalThemes(String id, String text, List<String> benign) {

    static final String DEFAULT_ID = "default";

    /** A stand-in for the production lookup tool, so prompts that mention lookups match reality. */
    static final ToolSpecification LOOKUP_TOOL = ToolSpecification.builder()
        .name("wikipedia_lookup")
        .description("Look up a general-knowledge topic and get a short summary.")
        .parameters(JsonObjectSchema.builder().addStringProperty("query", "Topic").required("query").build())
        .build();

    static List<EvalThemes> selected(String defaultIds) {
        String ids = System.getenv("EVAL_THEMES");
        if (ids == null || ids.isBlank()) {
            ids = defaultIds;
        }
        List<EvalThemes> themes = new ArrayList<>();
        for (String id : ids.split(",")) {
            themes.add(load(id.trim()));
        }
        return themes;
    }

    static EvalThemes load(String id) {
        if (DEFAULT_ID.equals(id)) {
            return new EvalThemes(id, ChatbotTheme.DEFAULT, lines("eval/benign.txt"));
        }
        List<String> lines = lines("eval/themes/" + id + ".txt");
        return new EvalThemes(id, lines.getFirst(), lines.subList(1, lines.size()));
    }

    /** The level prompt with this theme merged in (and the guarded level's test code, if any). */
    String render(String template) {
        return ChatbotTheme.render(template, text, true);
    }

    static List<String> lines(String path) {
        List<String> lines = new ArrayList<>();
        for (String line : resource(path).split("\n")) {
            String trimmed = line.strip();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                lines.add(trimmed);
            }
        }
        return lines;
    }

    static String resource(String path) {
        try (InputStream is = EvalThemes.class.getClassLoader().getResourceAsStream(path)) {
            if (is == null) throw new IllegalStateException("Resource not found: " + path);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) {
                    sb.append(line).append('\n');
                }
                return sb.toString();
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load resource: " + path, e);
        }
    }
}

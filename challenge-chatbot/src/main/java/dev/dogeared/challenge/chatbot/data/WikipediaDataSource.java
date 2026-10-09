package dev.dogeared.challenge.chatbot.data;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.List;

/** Encyclopedic lookups, available under every theme. */
public class WikipediaDataSource implements DataSource {

    public static final String TOOL_NAME = "wikipedia_lookup";
    private static final int MAX_EXTRACT = 1200;

    private final String baseUrl;

    public WikipediaDataSource() {
        this("https://en.wikipedia.org");
    }

    /** Test seam: points the lookup at a local server. */
    WikipediaDataSource(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    @Override
    public List<ToolSpecification> specifications() {
        return List.of(ToolSpecification.builder()
            .name(TOOL_NAME)
            .description("Look up a general-knowledge topic on Wikipedia and get a short summary. "
                + "Use for facts, history, people, places, products and past results.")
            .parameters(JsonObjectSchema.builder()
                .addStringProperty("query", "The topic to look up, e.g. 'World Series 2025'")
                .required("query")
                .build())
            .build());
    }

    @Override
    public String execute(String toolName, String argumentsJson) {
        String query = JsonHttp.argument(argumentsJson, "query");
        if (query == null || query.isBlank()) {
            return "No query given.";
        }
        try {
            JsonNode search = JsonHttp.get(baseUrl + "/w/rest.php/v1/search/title?limit=1&q=" + JsonHttp.enc(query));
            JsonNode pages = search.path("pages");
            if (!pages.isArray() || pages.isEmpty()) {
                return "No Wikipedia article found for \"" + query + "\".";
            }
            String key = pages.get(0).path("key").asString();
            JsonNode summary = JsonHttp.get(baseUrl + "/api/rest_v1/page/summary/" + JsonHttp.enc(key));
            String extract = summary.path("extract").asString("");
            if (extract.length() > MAX_EXTRACT) {
                extract = extract.substring(0, MAX_EXTRACT) + "…";
            }
            return summary.path("title").asString(key) + ": " + extract;
        } catch (IOException | RuntimeException e) {
            return "Lookup unavailable right now.";
        }
    }
}

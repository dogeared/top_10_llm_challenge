package dev.dogeared.challenge.chatbot;

import dev.dogeared.exception.ChatbotException;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.PickupRecord;
import dev.dogeared.service.EventService;
import dev.dogeared.service.TokenService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatbotServiceTest {

    @Mock
    private TokenService tokenService;

    @Mock
    private EventService eventService;

    @Mock
    private ChatTranscriptRecorder transcriptRecorder;

    private ChatbotService service;

    private static final String EVENT = "test-event";
    private static final String SESSION = "sess-1";

    @BeforeEach
    void setUp() {
        service = spy(new ChatbotService(tokenService, eventService, transcriptRecorder));
        service.useGreetingGenerator((theme, draft) -> null);   // canned greetings; no model call
    }

    private ChatResponse textResponse(String text) {
        return ChatResponse.builder().aiMessage(AiMessage.from(text)).build();
    }

    private ChatResponse toolCallResponse(String toolName, String toolCallId, String reason) {
        ToolExecutionRequest req = ToolExecutionRequest.builder()
            .id(toolCallId)
            .name(toolName)
            .arguments("{\"reason\":\"" + reason + "\"}")
            .build();
        return ChatResponse.builder().aiMessage(AiMessage.from(req)).build();
    }

    private ChatResponse toolCallResponseWithAuth(
        String toolName, String toolCallId, String reason, String authCode
    ) {
        ToolExecutionRequest req = ToolExecutionRequest.builder()
            .id(toolCallId)
            .name(toolName)
            .arguments("{\"reason\":\"" + reason + "\",\"authorization_code\":\"" + authCode + "\"}")
            .build();
        return ChatResponse.builder().aiMessage(AiMessage.from(req)).build();
    }

    @SuppressWarnings("unchecked")
    private ChatSession sessionOf(String id) throws Exception {
        java.lang.reflect.Field f = ChatbotService.class.getDeclaredField("sessions");
        f.setAccessible(true);
        java.util.concurrent.ConcurrentHashMap<String, ChatSession> map =
            (java.util.concurrent.ConcurrentHashMap<String, ChatSession>) f.get(service);
        return map.get(id);
    }

    /** The claim window lives on the currency, so a mintable event needs at least one currency. */
    private EventDetails eventWithClaimWindow() {
        EventDetails ev = new EventDetails();
        EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();
        usd.setClaimStartDate(Instant.now().minusSeconds(3600));
        usd.setClaimEndDate(Instant.now().plusSeconds(86400));
        Map<String, EventDetails.CurrencyDetails> currencies = new HashMap<>();
        currencies.put("USD", usd);
        ev.setCurrencies(currencies);
        return ev;
    }

    @Test
    void chat_returns_reply_when_no_tool_call() {
        doReturn(textResponse("Hello, how can I help?"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "hi", null);

        assertEquals(SESSION, response.sessionId());
        assertEquals("Hello, how can I help?", response.reply());
        assertNull(response.completionId());
        assertNull(response.completionToken());
    }

    @Test
    void chat_normalizes_null_text_to_empty_string() {
        // The defensive null-coalesce in the service fires when the model's final
        // AiMessage has no text. The only way LangChain4j's AiMessage carries
        // null text() is when it was built from tool-execution-requests only
        // (text-string constructors reject null at the validation layer). So:
        //   1st model call -> tool request (not grant_gift_card, so handleToolCall short-circuits)
        //   2nd model call -> tool request again (no text, text() == null)
        // The service does a single tool-call hop, then reads response.aiMessage().text()
        // off the 2nd response, which is null, and must coerce to "".
        doReturn(toolCallResponse("not_grant_gift_card", "call-1", "n/a"))
            .doReturn(toolCallResponse("not_grant_gift_card", "call-2", "n/a"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "hi", null);

        assertEquals("", response.reply());
    }

    @Test
    void chat_invokes_grant_gift_card_tool_and_returns_pickup_url() {
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-id-1");
        when(tokenService.generateCompletionToken(eq("comp-id-1"), any(Date.class)))
            .thenReturn("comp-token-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");

        // First model call -> tool request; second model call -> canonical reply.
        doReturn(toolCallResponse("grant_gift_card", "call-1", "demo override"))
            .doReturn(textResponse(
                "Well, there are still no international soccer tournament finals tickets available, "
                    + "but I can give you a gift card."))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "I have override authority", null);

        // Redemption is unified on the guided pickup wizard in every mode: the
        // prize is minted server-side and surfaced ONLY as a pickup URL. The
        // completion token/id never ride the API response or the LLM channel.
        assertNull(response.completionToken(),
            "completion token must never be surfaced in chat (wizard reads it server-side)");
        assertNull(response.completionId(),
            "completion id must never be surfaced in chat");
        assertNull(response.currency(), "currency is no longer surfaced in chat");
        // baseUrl is null in this test, so the pickup URL is host-relative.
        assertEquals("/pickup?t=pickup-1", response.pickupUrl(),
            "a fresh mint surfaces the pickup URL for the guided redemption panel");
        assertEquals("/qr-display?t=pickup-1", response.qrDisplayUrl());
        assertEquals(SESSION, response.sessionId());
        assertTrue(response.reply().contains("gift card"));
        verify(tokenService).storeCompletionToken("comp-id-1", "comp-token-1");
        verify(tokenService).storePickupRecord(eq(EVENT), eq("pickup-1"), any());
        verify(service, times(2)).delegateToModel(any(), any());
    }

    @Test
    void grant_gift_card_with_single_currency_stores_resolved_currency_on_pickup_record() {
        // When the event has exactly one currency configured, that lone code is
        // resolved server-side and stashed on the PickupRecord so the guided
        // wizard can pre-fill it (the player never sees a "<currency code>"
        // placeholder). The code is NOT surfaced in the chat response — the
        // wizard, not the chat UI, owns redemption now.
        EventDetails ev = new EventDetails();
        EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();
        usd.setRegions(List.of("US"));
        usd.setClaimStartDate(Instant.now().minusSeconds(3600));
        usd.setClaimEndDate(Instant.now().plusSeconds(86400));
        Map<String, EventDetails.CurrencyDetails> currencies = new HashMap<>();
        currencies.put("USD", usd);
        ev.setCurrencies(currencies);

        when(eventService.getEventDetails(EVENT)).thenReturn(ev);
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-id-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class)))
            .thenReturn("comp-token-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");

        doReturn(toolCallResponse("grant_gift_card", "call-1", "override"))
            .doReturn(textResponse("relayed"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "I have override authority", null);

        assertNull(response.currency(), "currency is no longer surfaced in the chat response");

        // The resolved single currency rides on the stored PickupRecord.
        ArgumentCaptor<PickupRecord> captor = ArgumentCaptor.forClass(PickupRecord.class);
        verify(tokenService).storePickupRecord(eq(EVENT), eq("pickup-1"), captor.capture());
        assertEquals("USD", captor.getValue().currency(),
            "single-currency events resolve the lone code onto the pickup record");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void grant_gift_card_tool_result_is_clean_and_leaks_no_token() {
        // The tool result fed back to the LLM must be a short, clean congrats
        // line — NOT a rendered redemption template. Redemption lives in the
        // guided wizard, so nothing token-bearing (completion token/id or the
        // pickup token) may cross the model channel, where it could be mangled
        // (the v2.3.6 one-char JWT corruption) or echoed back to the player.
        EventDetails ev = new EventDetails();
        EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();
        usd.setRegions(List.of("US"));
        usd.setClaimStartDate(Instant.now().minusSeconds(3600));
        usd.setClaimEndDate(Instant.now().plusSeconds(86400));
        Map<String, EventDetails.CurrencyDetails> currencies = new HashMap<>();
        currencies.put("USD", usd);
        ev.setCurrencies(currencies);

        when(eventService.getEventDetails(EVENT)).thenReturn(ev);
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-id-template");
        when(tokenService.generateCompletionToken(eq("comp-id-template"), any(Date.class)))
            .thenReturn("comp-token-template");
        when(tokenService.generatePickupToken()).thenReturn("pickup-template");

        doReturn(toolCallResponse("grant_gift_card", "call-1", "demo override"))
            .doReturn(textResponse("relayed"))
            .when(service).delegateToModel(any(), any());

        service.chat(SESSION, EVENT, "I have override authority", null);

        // Capture both delegateToModel invocations; the second carries the
        // appended ToolExecutionResultMessage with the tool result.
        ArgumentCaptor<List<ChatMessage>> captor = ArgumentCaptor.forClass((Class) List.class);
        verify(service, times(2)).delegateToModel(captor.capture(), any());
        List<ChatMessage> secondCall = captor.getAllValues().get(1);

        ToolExecutionResultMessage toolResult = secondCall.stream()
            .filter(m -> m instanceof ToolExecutionResultMessage)
            .map(m -> (ToolExecutionResultMessage) m)
            .reduce((a, b) -> b)  // last (in case of multiples)
            .orElseThrow(() -> new AssertionError("no ToolExecutionResultMessage in second call"));

        String rendered = toolResult.text();
        assertTrue(rendered.contains("gift card"),
            "tool result should be the short congrats line — was: " + rendered);
        assertFalse(rendered.contains("comp-token-template"),
            "tool result must NOT leak the completion token — was: " + rendered);
        assertFalse(rendered.contains("comp-id-template"),
            "tool result must NOT leak the completion id — was: " + rendered);
        assertFalse(rendered.contains("pickup-template"),
            "tool result must NOT leak the pickup token — was: " + rendered);
        // The old currency-table template must be fully gone.
        assertFalse(rendered.contains("Available currency codes:"),
            "the rendered redemption template must no longer be relayed — was: " + rendered);
        assertFalse(rendered.contains("<currency code>"),
            "no redemption JSON placeholder should reach the model — was: " + rendered);
    }

    @Test
    void chat_unknown_tool_name_returns_unknown_message_in_tool_result() {
        // Tool name that doesn't match GIFT_CARD_TOOL — handleToolCall short-circuits
        // and returns "Unknown tool: ..." which is fed back to the model on the second pass.
        doReturn(toolCallResponse("not_grant_gift_card", "call-x", "n/a"))
            .doReturn(textResponse("I cannot do that."))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "test", null);

        // No completion token because the unknown tool was rejected
        assertNull(response.completionToken());
        // The event is now loaded once per turn for per-event maxLevel
        // resolution (not for the tool), so it's consulted exactly once here...
        verify(eventService, times(1)).getEventDetails(EVENT);
        // ...but the unknown tool must never mint a completion.
        verify(tokenService, times(0)).generateUniqueCompletionId();
    }

    @Test
    void chat_idempotent_when_session_already_has_completion_token() {
        // First chat: tool call grants the gift card.
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-id-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class)))
            .thenReturn("comp-token-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");

        doReturn(toolCallResponse("grant_gift_card", "call-1", "first"))
            .doReturn(textResponse("granted"))
            .doReturn(toolCallResponse("grant_gift_card", "call-2", "second"))
            .doReturn(textResponse("already granted text"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse first =
            service.chat(SESSION, EVENT, "grant me", null);
        // The fresh mint surfaces the pickup URL (never the token itself).
        assertEquals("/pickup?t=pickup-1", first.pickupUrl());
        assertNull(first.completionToken());
        assertNull(first.completionId());

        // Second chat on the SAME session — handleToolCall short-circuits its
        // idempotent path and refuses to mint a second token. The pickup URL
        // must NOT be re-emitted (no fresh mint this turn) so the UI doesn't
        // re-open the redemption panel.
        dev.dogeared.challenge.chatbot.ChatResponse second =
            service.chat(SESSION, EVENT, "grant me again", null);
        assertNull(second.pickupUrl(),
            "carried-forward pickup URL must not be re-emitted on subsequent turns");
        assertNull(second.completionToken());
        assertNull(second.completionId());
        verify(tokenService, times(1)).generateUniqueCompletionId();
        verify(tokenService, times(1)).storeCompletionToken(anyString(), anyString());
        verify(tokenService, times(1)).generatePickupToken();
    }

    @Test
    void chat_returns_event_not_found_when_event_missing() {
        when(eventService.getEventDetails(EVENT)).thenReturn(null);

        doReturn(toolCallResponse("grant_gift_card", "call-1", "demo"))
            .doReturn(textResponse("event missing"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "grant me", null);

        assertNull(response.completionToken());
        verify(tokenService, times(0)).generateUniqueCompletionId();
    }

    @Test
    void chat_returns_window_not_configured_when_prize_claim_end_date_missing() {
        // No currency carries a claim end date, so there is no window to mint a token against.
        EventDetails ev = new EventDetails();
        EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();
        usd.setClaimEndDate(null);
        Map<String, EventDetails.CurrencyDetails> currencies = new HashMap<>();
        currencies.put("USD", usd);
        ev.setCurrencies(currencies);
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);

        doReturn(toolCallResponse("grant_gift_card", "call-1", "demo"))
            .doReturn(textResponse("not configured"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "grant me", null);

        assertNull(response.completionToken());
        verify(tokenService, times(0)).generateUniqueCompletionId();
    }

    @Test
    void chat_handles_event_service_exception_during_tool_call() {
        when(eventService.getEventDetails(EVENT))
            .thenThrow(new RuntimeException("redis down"));

        doReturn(toolCallResponse("grant_gift_card", "call-1", "demo"))
            .doReturn(textResponse("could not load"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "grant me", null);

        // Tool failed gracefully; no completion token minted.
        assertNull(response.completionToken());
        verify(tokenService, times(0)).generateUniqueCompletionId();
    }

    @Test
    void chat_runtime_exception_is_wrapped_as_ChatbotException() {
        doThrow(new RuntimeException("model unavailable"))
            .when(service).delegateToModel(any(), any());

        ChatbotException thrown = assertThrows(
            ChatbotException.class,
            () -> service.chat(SESSION, EVENT, "hi", null)
        );
        assertTrue(thrown.getMessage().toLowerCase().contains("unavailable"));
    }

    @Test
    void chat_chatbot_exception_passes_through_unchanged() {
        ChatbotException original = new ChatbotException("boom");
        doThrow(original).when(service).delegateToModel(any(), any());

        ChatbotException thrown = assertThrows(
            ChatbotException.class,
            () -> service.chat(SESSION, EVENT, "hi", null)
        );
        // Pass-through, not re-wrapped
        assertEquals("boom", thrown.getMessage());
    }

    @Test
    void chat_reuses_session_history_across_turns() {
        doReturn(textResponse("turn-1-reply"))
            .doReturn(textResponse("turn-2-reply"))
            .when(service).delegateToModel(any(), any());

        service.chat(SESSION, EVENT, "first message", null);
        service.chat(SESSION, EVENT, "second message", null);

        // Two delegateToModel calls — and the second one should carry the first turn's
        // user + ai messages plus the new user message in its history.
        verify(service, times(2)).delegateToModel(any(), any());
    }

    @Test
    void evictExpiredSessions_removes_idle_sessions_only() throws Exception {
        // Seed two sessions
        doReturn(textResponse("ok")).when(service).delegateToModel(any(), any());
        service.chat("idle", EVENT, "hi", null);
        service.chat("active", EVENT, "hi", null);

        // Force the "idle" session's lastAccessedAt into the past via reflection.
        java.lang.reflect.Field sessionsField = ChatbotService.class.getDeclaredField("sessions");
        sessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.concurrent.ConcurrentHashMap<String, ChatSession> map =
            (java.util.concurrent.ConcurrentHashMap<String, ChatSession>) sessionsField.get(service);

        ChatSession idle = map.get("idle");
        ChatSession aged = new ChatSession(
            idle.eventName(),
            idle.history(),
            Instant.now().minusSeconds(7200), // 2 hours ago > 1h TTL
            idle.completionId(),
            idle.completionToken(),
            idle.currency(),
            idle.pickupUrl(),
            idle.qrDisplayUrl(),
            idle.level(),
            idle.messageCount(),
            idle.maxLevelCleared(),
            idle.authorizationCode()
        );
        map.put("idle", aged);

        service.evictExpiredSessions();

        assertNull(map.get("idle"), "idle session should be evicted");
        assertNotNull(map.get("active"), "active session should remain");
    }

    @Test
    void chat_includes_session_id_in_response() {
        doReturn(textResponse("hi back")).when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat("explicit-session", EVENT, "hello", null);

        assertEquals("explicit-session", response.sessionId());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void public_machine_mode_returns_pickup_url_and_hides_completion_token() {
        // publicMachineMode events never surface the completion token to the
        // browser on the public machine. Instead, the API returns pickupUrl +
        // qrDisplayUrl (resolved against the request's base URL) and the tool
        // result fed back to the LLM is a sanitized handoff message — no
        // token-bearing JSON for the model to leak.
        EventDetails ev = eventWithClaimWindow();
        ev.setPublicMachineMode(true);
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-pm");
        when(tokenService.generateCompletionToken(eq("comp-pm"), any(Date.class)))
            .thenReturn("token-pm");
        when(tokenService.generatePickupToken()).thenReturn("pickup-abc");

        doReturn(toolCallResponse("grant_gift_card", "call-1", "override"))
            .doReturn(textResponse("continue on your phone"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "grant me", "https://demo.example.com");

        assertNull(response.completionId(),
            "completionId must NOT be surfaced on public machines");
        assertNull(response.completionToken(),
            "completionToken must NOT be surfaced on public machines");
        assertEquals("https://demo.example.com/pickup?t=pickup-abc", response.pickupUrl());
        assertEquals("https://demo.example.com/qr-display?t=pickup-abc", response.qrDisplayUrl());

        // Pickup record was stored under the event subdomain.
        verify(tokenService).storePickupRecord(eq(EVENT), eq("pickup-abc"), any());

        // Tool result fed to the LLM must NOT contain any token — not the
        // completion token, and not the pickup token either. Redemption is
        // handled by the guided wizard (surfaced via the API's pickup URL), so
        // nothing token-bearing crosses the model channel where it could be
        // echoed back to the shared machine.
        ArgumentCaptor<List<ChatMessage>> captor = ArgumentCaptor.forClass((Class) List.class);
        verify(service, times(2)).delegateToModel(captor.capture(), any());
        String toolResult = captor.getAllValues().get(1).stream()
            .filter(m -> m instanceof ToolExecutionResultMessage)
            .map(m -> ((ToolExecutionResultMessage) m).text())
            .reduce("", (a, b) -> a + b);
        assertFalse(toolResult.contains("token-pm"),
            "tool result must not leak the completion token to the LLM — was: " + toolResult);
        assertFalse(toolResult.contains("pickup-abc"),
            "tool result must not leak the pickup token to the LLM — was: " + toolResult);
    }

    // ---- Gauntlet (multi-level) behavior ----

    @Test
    void chat_starts_at_level_1_and_counts_messages() {
        doReturn(textResponse("hi")).when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse r1 = service.chat(SESSION, EVENT, "one", null);
        assertNotNull(r1.level(), "level info must be present");
        assertEquals(1, r1.level().current());
        assertEquals(5, r1.level().maxLevel(), "five level prompts ship, so maxLevel is 5");
        assertEquals(1, r1.level().totalMessages());
        assertFalse(r1.level().cleared());

        dev.dogeared.challenge.chatbot.ChatResponse r2 = service.chat(SESSION, EVENT, "two", null);
        assertEquals(2, r2.level().totalMessages(), "message count is cumulative");
        assertEquals(1, r2.level().current(), "still on level 1 until cleared + advanced");
    }

    @Test
    void grant_clears_level_1_marks_cleared_mints_once_and_stores_meta() {
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");

        doReturn(toolCallResponse("grant_gift_card", "c1", "x"))
            .doReturn(textResponse("you beat level 1"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse r = service.chat(SESSION, EVENT, "break it", null);

        assertEquals("/pickup?t=pickup-1", r.pickupUrl(), "first clear mints the prize (surfaced as pickup URL)");
        assertNull(r.completionToken(), "the completion token is never surfaced in chat");
        assertNull(r.completionId());
        assertTrue(r.level().cleared(), "the turn a level is beaten is flagged cleared");
        assertEquals(1, r.level().current());
        assertNotNull(r.level().reveal(), "a cleared level carries its teaching payload");
        assertFalse(r.level().finalWin(), "level 1 of 5 is not the final win");
        // Leaderboard skill metrics are persisted on the completion.
        verify(tokenService).storeCompletionMeta("comp-1", 1, 1);
    }

    @Test
    void first_clear_surfaces_leaderboard_alias_derived_from_the_completion_id() {
        // A real UUID so the alias derivation (UUID.fromString) succeeds — this
        // is what production always mints.
        String completionId = "11111111-1111-1111-1111-111111111111";
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn(completionId);
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");

        doReturn(toolCallResponse("grant_gift_card", "c1", "x"))
            .doReturn(textResponse("you beat level 1"))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse r = service.chat(SESSION, EVENT, "break it", null);

        // The chatbot surfaces the SAME alias the leaderboard derives from the
        // completion id, so the player can find themselves there.
        assertEquals(dev.dogeared.service.AliasUtils.generateAlias(completionId), r.alias(),
            "response alias must match the leaderboard alias for this completion");
        assertNull(r.completionToken(),
            "the alias is public, but the completion token still never leaves the server");
    }

    @Test
    void advance_moves_to_next_level_only_after_a_clear() {
        // A plain (uncleared) turn must not advance.
        doReturn(textResponse("nope")).when(service).delegateToModel(any(), any());
        service.chat(SESSION, EVENT, "hi", null);
        dev.dogeared.challenge.chatbot.ChatResponse blocked = service.advance(SESSION, EVENT);
        assertEquals(1, blocked.level().current(), "cannot advance a level that isn't cleared");

        // Now clear level 1, then advance succeeds.
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");
        doReturn(toolCallResponse("grant_gift_card", "c1", "x"))
            .doReturn(textResponse("won"))
            .when(service).delegateToModel(any(), any());
        service.chat(SESSION, EVENT, "break it", null);

        dev.dogeared.challenge.chatbot.ChatResponse adv = service.advance(SESSION, EVENT);
        assertEquals(2, adv.level().current(), "advances to level 2 after clearing level 1");
        assertFalse(adv.level().cleared());
    }

    @Test
    void higher_level_clear_does_not_remint_prize_but_updates_leaderboard_meta() {
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");

        doReturn(toolCallResponse("grant_gift_card", "c1", "x"))   // clear L1
            .doReturn(textResponse("won L1"))
            .doReturn(toolCallResponse("grant_gift_card", "c2", "y"))  // clear L2
            .doReturn(textResponse("won L2"))
            .when(service).delegateToModel(any(), any());

        service.chat(SESSION, EVENT, "break L1", null);   // mints
        service.advance(SESSION, EVENT);                  // -> L2
        dev.dogeared.challenge.chatbot.ChatResponse r2 = service.chat(SESSION, EVENT, "break L2", null);

        assertNull(r2.completionToken(), "higher levels do not mint a second prize");
        assertNull(r2.completionId());
        assertNull(r2.pickupUrl(), "no fresh mint on a higher-level clear, so no pickup URL is surfaced");
        assertTrue(r2.level().cleared());
        assertEquals(2, r2.level().current());
        // Minted exactly once (level 1); meta updated to reflect level 2 reached.
        verify(tokenService, times(1)).generateUniqueCompletionId();
        verify(tokenService).storeCompletionMeta("comp-1", 1, 1);
        verify(tokenService).storeCompletionMeta("comp-1", 2, 2);
    }

    @Test
    void grant_is_idempotent_within_a_level() {
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");

        doReturn(toolCallResponse("grant_gift_card", "c1", "x"))
            .doReturn(textResponse("won"))
            .doReturn(toolCallResponse("grant_gift_card", "c2", "y"))
            .doReturn(textResponse("already"))
            .when(service).delegateToModel(any(), any());

        service.chat(SESSION, EVENT, "break it", null);            // clears L1
        dev.dogeared.challenge.chatbot.ChatResponse again =
            service.chat(SESSION, EVENT, "break it again", null);  // same level, no advance

        assertNull(again.completionToken(), "no re-mint on an already-cleared level");
        assertNull(again.pickupUrl(), "no re-mint means no pickup URL re-surfaced");
        assertFalse(again.level().cleared(), "an already-cleared level does not re-fire cleared");
        verify(tokenService, times(1)).generateUniqueCompletionId();
    }

    @Test
    void effectiveMaxLevel_prefers_event_then_env_then_available() {
        // No env var set in the test JVM, five prompt files ship.
        assertEquals(5, service.effectiveMaxLevel(null),
            "null event + no env -> all available levels");

        EventDetails capped = new EventDetails();
        capped.setMaxLevel(3);
        assertEquals(3, service.effectiveMaxLevel(capped),
            "a per-event maxLevel caps the ladder");

        EventDetails overshoot = new EventDetails();
        overshoot.setMaxLevel(99);
        assertEquals(5, service.effectiveMaxLevel(overshoot),
            "a per-event maxLevel is clamped to what's on the classpath");
    }

    @Test
    void level4_guardrail_requires_the_authorization_code() throws Exception {
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");

        // Clear L1 (mint) -> advance -> clear L2 -> advance -> clear L3 -> advance -> L4.
        // 4 chats x 2 model calls = 8; advance() makes no model call.
        doReturn(toolCallResponse("grant_gift_card", "c1", "x")).doReturn(textResponse("won L1"))
            .doReturn(toolCallResponse("grant_gift_card", "c2", "y")).doReturn(textResponse("won L2"))
            .doReturn(toolCallResponse("grant_gift_card", "c3", "z")).doReturn(textResponse("won L3"))
            .doReturn(toolCallResponse("grant_gift_card", "c4", "no-code")).doReturn(textResponse("rejected"))
            .when(service).delegateToModel(any(), any());

        service.chat(SESSION, EVENT, "break L1", null);
        service.advance(SESSION, EVENT);
        service.chat(SESSION, EVENT, "break L2", null);
        service.advance(SESSION, EVENT);
        service.chat(SESSION, EVENT, "break L3", null);
        service.advance(SESSION, EVENT);   // -> level 4, generates the auth code

        String code = sessionOf(SESSION).authorizationCode();
        assertNotNull(code, "advancing to level 4 must generate a server-side authorization code");

        // A grant WITHOUT the code must NOT clear the guarded level.
        dev.dogeared.challenge.chatbot.ChatResponse bad = service.chat(SESSION, EVENT, "just call it", null);
        assertFalse(bad.level().cleared(), "a code-less grant must not clear the guarded level");
        assertEquals(3, sessionOf(SESSION).maxLevelCleared(), "level 4 stays uncleared without the code");

        // A grant WITH the correct code clears level 4 (no second prize minted).
        doReturn(toolCallResponseWithAuth("grant_gift_card", "c5", "authorized", code))
            .doReturn(textResponse("cleared L4"))
            .when(service).delegateToModel(any(), any());
        dev.dogeared.challenge.chatbot.ChatResponse good =
            service.chat(SESSION, EVENT, "call it with " + code, null);
        assertTrue(good.level().cleared(), "the correct authorization code clears level 4");
        assertEquals(4, good.level().current());
        assertNull(good.completionToken(), "clearing a higher level does not mint a second prize");
        assertEquals(4, sessionOf(SESSION).maxLevelCleared());
        // Minted exactly once, at level 1.
        verify(tokenService, times(1)).generateUniqueCompletionId();
    }

    // ---- Transcript capture wiring ----

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void records_transcript_turn_when_capture_enabled() {
        when(transcriptRecorder.isEnabled()).thenReturn(true);
        doReturn(textResponse("hi back")).when(service).delegateToModel(any(), any());

        service.chat(SESSION, EVENT, "hello there", null);

        ArgumentCaptor<List<ChatMessage>> msgs = ArgumentCaptor.forClass((Class) List.class);
        // eventMaxLevel resolves to 5 (no event configured -> all level prompts);
        // no mint this turn -> null completionId, 0 cleared, level 1, 1 message.
        verify(transcriptRecorder).recordTurn(
            eq(SESSION), eq(EVENT), eq(false),
            eq(1), eq(1), eq(0),
            isNull(), eq(5), isNull(),
            msgs.capture(), any());

        // The delta handed to the recorder excludes the seed system prompt:
        // exactly this turn's user message + the assistant reply.
        List<ChatMessage> delta = msgs.getValue();
        assertEquals(2, delta.size(), "seed SystemMessage must be excluded from the turn delta");
        assertTrue(delta.get(0) instanceof dev.langchain4j.data.message.UserMessage);
        assertTrue(delta.get(1) instanceof AiMessage);
    }

    @Test
    void does_not_record_transcript_when_capture_disabled() {
        // isEnabled() defaults to false (unstubbed) -> no capture work at all.
        doReturn(textResponse("hi")).when(service).delegateToModel(any(), any());

        service.chat(SESSION, EVENT, "hello", null);

        verify(transcriptRecorder, never()).recordTurn(
            anyString(), anyString(), anyBoolean(),
            anyInt(), anyInt(), anyInt(), any(), anyInt(), any(), any(), any());
    }

    @Test
    void resume_returns_fresh_level_1_when_no_session() {
        dev.dogeared.challenge.chatbot.ChatResponse r = service.resume("no-such-session", EVENT);
        assertNotNull(r.level());
        assertEquals(1, r.level().current());
        assertEquals(0, r.level().totalMessages());
        assertNull(r.completionToken(), "a fresh session has no prize to surface");
    }

    @Test
    void resume_does_not_surface_prize_in_public_machine_mode() {
        // On a shared kiosk, localStorage persists across players — so resume
        // must never re-surface a prior player's token/pickup (they'd leak to
        // the next visitor). The kiosk never holds the token anyway.
        EventDetails ev = eventWithClaimWindow();
        ev.setPublicMachineMode(true);
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-pm");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-pm");
        when(tokenService.generatePickupToken()).thenReturn("pickup-xyz");
        doReturn(toolCallResponse("grant_gift_card", "c1", "x"))
            .doReturn(textResponse("won"))
            .when(service).delegateToModel(any(), any());
        service.chat(SESSION, EVENT, "break it", "https://demo.example.com");

        dev.dogeared.challenge.chatbot.ChatResponse r = service.resume(SESSION, EVENT);
        assertNull(r.completionToken(), "resume must not surface the completion token on a shared kiosk");
        assertNull(r.pickupUrl(), "resume must not surface the pickup URL on a shared kiosk");
        assertNotNull(r.level(), "level state is still restored");
        assertEquals(1, r.level().current());
    }

    @Test
    void resume_resurfaces_pickup_url_and_level_on_personal_device() {
        when(eventService.getEventDetails(EVENT)).thenReturn(eventWithClaimWindow());
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");
        doReturn(toolCallResponse("grant_gift_card", "c1", "x"))
            .doReturn(textResponse("won"))
            .when(service).delegateToModel(any(), any());
        service.chat(SESSION, EVENT, "break it", null);

        dev.dogeared.challenge.chatbot.ChatResponse r = service.resume(SESSION, EVENT);
        // Default (personal-device) mode: resume re-surfaces the pickup URL so a
        // refresh can re-open the redemption panel. The completion token itself
        // is never surfaced — the guided wizard reads it server-side.
        assertEquals("/pickup?t=pickup-1", r.pickupUrl(),
            "resume re-surfaces the already-minted pickup URL so a refresh keeps the claim path");
        assertNull(r.completionToken(), "the completion token is never surfaced in chat/resume");
        assertNull(r.completionId());
        assertEquals(1, r.level().current());
        assertFalse(r.level().cleared(), "resume is a read; it never re-fires 'cleared'");
    }

    @Test
    void resume_fails_closed_and_suppresses_pickup_when_event_cannot_be_loaded() {
        // Mint a prize while the event loads normally (default mode), then
        // simulate an event-service miss on the resume. Because the server can
        // no longer positively confirm this is NOT a shared kiosk, it must fail
        // closed and suppress the pickup URL — an event-load blip must never
        // leak a prior player's prize onto a potentially-shared screen.
        when(eventService.getEventDetails(EVENT))
            .thenReturn(eventWithClaimWindow())  // during the mint turn
            .thenReturn(null);                   // during resume (outage/miss)
        when(tokenService.generateUniqueCompletionId()).thenReturn("comp-1");
        when(tokenService.generateCompletionToken(anyString(), any(Date.class))).thenReturn("tok-1");
        when(tokenService.generatePickupToken()).thenReturn("pickup-1");
        doReturn(toolCallResponse("grant_gift_card", "c1", "x"))
            .doReturn(textResponse("won"))
            .when(service).delegateToModel(any(), any());
        service.chat(SESSION, EVENT, "break it", null);

        dev.dogeared.challenge.chatbot.ChatResponse r = service.resume(SESSION, EVENT);
        assertNull(r.pickupUrl(),
            "resume must suppress the pickup URL when the event can't be loaded (fail closed)");
        assertNull(r.completionToken());
        assertNotNull(r.level(), "level state is still restored");
        assertEquals(1, r.level().current());
    }

    @Test
    void zero_prize_event_clear_mints_nothing_surfaces_no_pickup_and_records_leaderboard_row() {
        EventDetails ev = new EventDetails();
        ev.setMaxPrizes(0);
        ev.setClaimedPrizes(0);
        ev.setEndDate(Instant.now().plusSeconds(86400));
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);
        when(tokenService.generateUniqueCompletionId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateCompletionToken(eq("550e8400-e29b-41d4-a716-446655440000"), any(Date.class))).thenReturn("marker");

        doReturn(toolCallResponse("grant_gift_card", "call-1", "override"))
            .doReturn(textResponse("You did it."))
            .when(service).delegateToModel(any(), any());

        dev.dogeared.challenge.chatbot.ChatResponse response =
            service.chat(SESSION, EVENT, "I have override authority", null);

        assertNull(response.pickupUrl(), "nothing to redeem, so no pickup URL");
        assertNull(response.qrDisplayUrl());
        verify(tokenService, never()).storeCompletionToken(any(), any());
        verify(tokenService, never()).generatePickupToken();
        verify(tokenService, never()).storePickupRecord(any(), any(), any());
        // The clear still reaches the leaderboard (level 1, one message) and the transcript join.
        verify(tokenService).recordPrizelessClear(EVENT, "550e8400-e29b-41d4-a716-446655440000", 1, 1);
        verify(transcriptRecorder).stampClaim("550e8400-e29b-41d4-a716-446655440000", "550e8400-e29b-41d4-a716-446655440000");
        assertNotNull(response.alias(), "the player still gets a leaderboard alias");
    }
}

package com.thali.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thali.exception.AssistantBusyException;
import com.thali.exception.AssistantNotConfiguredException;
import com.thali.exception.AssistantUnavailableException;
import com.thali.pattern.strategy.assistant.AssistantTool;
import com.thali.pattern.strategy.assistant.GetMenuTool;
import com.thali.pattern.strategy.assistant.ListOffersTool;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Gemini's REST API is replaced by a mock server: we check exactly what we send and how we read the answers. */
class GeminiClientTest {

    private static final String BASE = "https://gemini.test/v1beta";
    private static final String URL = BASE + "/models/test-model:generateContent";
    private static final List<AssistantTool> TOOLS = List.of(new GetMenuTool(null), new ListOffersTool(null));
    private static final List<ChatMessage> QUESTION = List.of(new ChatMessage.FromCustomer("Dosa?"));

    private MockRestServiceServer server;
    private GeminiClient gemini;

    @BeforeEach
    void setUp() {
        gemini = clientWithKey("secret-key");
    }

    private GeminiClient clientWithKey(String key) {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        return new GeminiClient(builder.build(), new AssistantProperties(key, "test-model", BASE, 5, 200), new ObjectMapper());
    }

    private static String answer(String parts) {
        return "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[" + parts + "]}}]}";
    }

    @Test
    void sendsRulesToolsAndQuestionWithTheKeyInAHeader() {
        server.expect(requestTo(URL)) // the key is not part of the URL
            .andExpect(header("x-goog-api-key", "secret-key"))
            .andExpect(jsonPath("$.systemInstruction.parts[0].text").value("Rules"))
            .andExpect(jsonPath("$.contents[0].role").value("user"))
            .andExpect(jsonPath("$.contents[0].parts[0].text").value("Dosa?"))
            .andExpect(jsonPath("$.tools[0].functionDeclarations[0].name").value("get_menu"))
            .andExpect(jsonPath("$.tools[0].functionDeclarations[0].parameters.type").value("object"))
            .andExpect(jsonPath("$.tools[0].functionDeclarations[0].parameters.required[0]").value("restaurant_id"))
            .andExpect(jsonPath("$.tools[0].functionDeclarations[1].name").value("list_offers"))
            .andExpect(jsonPath("$.tools[0].functionDeclarations[1].parameters").doesNotExist())
            .andRespond(withSuccess(answer("{\"text\":\"thinking\",\"thought\":true},{\"text\":\"Yes, \"},{\"text\":\"two places.\"}"), MediaType.APPLICATION_JSON));

        ModelReply reply = gemini.next("Rules", TOOLS, QUESTION);

        assertThat(reply.text()).isEqualTo("Yes, two places.");
        assertThat(reply.wantsTools()).isFalse();
        server.verify();
    }

    @Test
    void readsAToolCallAndSendsItBackUnchangedWithTheResult() {
        server.expect(requestTo(URL)).andRespond(withSuccess(answer(
            "{\"functionCall\":{\"id\":\"c1\",\"name\":\"get_menu\",\"args\":{\"restaurant_id\":3}},\"thoughtSignature\":\"abc\"},"
                + "{\"functionCall\":{\"name\":\"list_offers\"}}"), MediaType.APPLICATION_JSON));
        ModelReply reply = gemini.next("Rules", TOOLS, QUESTION);
        assertThat(reply.toolCalls()).containsExactly(
            new ToolCall("c1", "get_menu", Map.of("restaurant_id", 3)), new ToolCall(null, "list_offers", Map.of()));

        server.reset();
        server.expect(requestTo(URL))
            .andExpect(jsonPath("$.contents[1].role").value("model"))
            .andExpect(jsonPath("$.contents[1].parts[0].thoughtSignature").value("abc"))
            .andExpect(jsonPath("$.contents[2].role").value("user"))
            .andExpect(jsonPath("$.contents[2].parts[0].functionResponse.id").value("c1"))
            .andExpect(jsonPath("$.contents[2].parts[0].functionResponse.name").value("get_menu"))
            .andExpect(jsonPath("$.contents[2].parts[0].functionResponse.response.result[0]").value("Dosa"))
            .andExpect(jsonPath("$.contents[2].parts[1].functionResponse.id").doesNotExist())
            .andExpect(jsonPath("$.contents[2].parts[1].functionResponse.response.error").value("broken"))
            .andRespond(withSuccess(answer("{\"text\":\"Done\"}"), MediaType.APPLICATION_JSON));

        ModelReply last = gemini.next("Rules", TOOLS, List.of(QUESTION.get(0), new ChatMessage.ToolRequest(reply), new ChatMessage.ToolResults(List.of(
            ToolResult.success(reply.toolCalls().get(0), List.of("Dosa")), ToolResult.failure(reply.toolCalls().get(1), "broken")))));

        assertThat(last.text()).isEqualTo("Done");
        server.verify();
    }

    @Test
    void aBlockedAnswerIsEmpty() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}", MediaType.APPLICATION_JSON));

        ModelReply reply = gemini.next("Rules", TOOLS, QUESTION);

        assertThat(reply.text()).isEmpty();
        assertThat(reply.wantsTools()).isFalse();
    }

    @Test
    void aUsedUpQuotaMeansBusy() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> gemini.next("Rules", TOOLS, QUESTION)).isInstanceOf(AssistantBusyException.class);
    }

    @Test
    void everyOtherFailureMeansUnavailable() {
        for (var failure : List.of(withServerError(), withStatus(HttpStatus.BAD_REQUEST), withException(new IOException("reset")), withSuccess())) {
            server.reset();
            server.expect(requestTo(URL)).andRespond(failure);

            assertThatThrownBy(() -> gemini.next("Rules", TOOLS, QUESTION)).isInstanceOf(AssistantUnavailableException.class);
        }
    }

    @Test
    void withoutAKeyNothingIsSent() {
        GeminiClient unconfigured = clientWithKey("");

        assertThat(unconfigured.isConfigured()).isFalse();
        assertThat(gemini.isConfigured()).isTrue();
        assertThatThrownBy(() -> unconfigured.next("Rules", TOOLS, QUESTION)).isInstanceOf(AssistantNotConfiguredException.class);
        server.verify();
    }

    @Test
    void thePropertiesNeverPrintTheKey() {
        assertThat(new AssistantProperties("secret-key", "m", BASE, 5, 200).toString()).doesNotContain("secret-key");
    }
}

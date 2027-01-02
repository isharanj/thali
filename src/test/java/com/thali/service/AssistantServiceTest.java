package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.thali.assistant.ChatMessage;
import com.thali.assistant.ToolResult;
import com.thali.dto.AssistantRequest;
import com.thali.dto.AssistantRole;
import com.thali.dto.AssistantTurn;
import com.thali.exception.AssistantBusyException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.pattern.strategy.assistant.AssistantTool;
import com.thali.pattern.strategy.assistant.AssistantToolFactory;
import com.thali.pattern.strategy.assistant.ToolArguments;
import com.thali.support.FakeAssistantClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AssistantServiceTest {

    private static final String EMAIL = "asha@example.com";

    /** Answers with who asked and for what, and knows no dish number 404. */
    private static final AssistantTool ECHO = new AssistantTool() {
        @Override
        public String name() {
            return "echo";
        }

        @Override
        public String description() {
            return "For the test";
        }

        @Override
        public Object run(String customerEmail, ToolArguments arguments) {
            if (arguments.requiredId("id") == 404) {
                throw new ResourceNotFoundException("Dish not found");
            }
            return customerEmail + ":" + arguments.requiredId("id");
        }
    };

    private final FakeAssistantClient client = new FakeAssistantClient();
    private final AssistantRateLimiter rateLimiter = mock(AssistantRateLimiter.class);
    private final AssistantService service = new AssistantService(client, new AssistantToolFactory(List.of(ECHO)), rateLimiter);

    private String ask(String message) {
        return service.ask(EMAIL, new AssistantRequest(message, null)).reply();
    }

    private ToolResult firstToolResult() {
        List<ChatMessage> secondCall = client.received().get(1);
        return ((ChatMessage.ToolResults) secondCall.get(secondCall.size() - 1)).results().get(0);
    }

    @Test
    void saysThatItIsSwitchedOn() {
        assertThat(service.status().available()).isTrue();
    }

    @Test
    void answersDirectlyWhenNoToolIsNeeded() {
        client.willAnswer("Hello!");

        assertThat(ask("  Hi  ")).isEqualTo("Hello!");
        assertThat(client.received()).containsExactly(List.of(new ChatMessage.FromCustomer("Hi")));
    }

    @Test
    void runsTheToolForTheLoggedInCustomerWhateverTheModelSends() {
        client.willCallTool("echo", Map.of("id", 7, "customerEmail", "victim@example.com"));
        client.willAnswer("Done");

        assertThat(ask("Dish 7?")).isEqualTo("Done");
        assertThat(firstToolResult().failed()).isFalse();
        assertThat(firstToolResult().content()).isEqualTo(EMAIL + ":7");
        assertThat(client.received().get(1)).hasSize(3).element(1).isInstanceOf(ChatMessage.ToolRequest.class);
    }

    @Test
    void tellsTheModelAboutItsMistakesInsteadOfFailing() {
        for (var mistake : Map.of("echo", Map.<String, Object>of("id", 404), "made_up", Map.<String, Object>of()).entrySet()) {
            client.reset();
            client.willCallTool(mistake.getKey(), mistake.getValue());
            client.willAnswer("Sorry");

            assertThat(ask("?")).isEqualTo("Sorry");
            assertThat(firstToolResult().failed()).isTrue();
        }
        client.reset();
        client.willCallTool("echo", Map.of("id", "abc"));
        client.willAnswer("Sorry");
        ask("?");
        assertThat(firstToolResult().content()).isEqualTo("id must be a number");
    }

    @Test
    void stopsAModelThatNeverStopsAskingForTools() {
        for (int i = 0; i <= AssistantService.MAX_TOOL_ROUNDS; i++) {
            client.willCallTool("echo", Map.of("id", 1));
        }

        assertThat(ask("Loop")).isEqualTo(AssistantService.NO_ANSWER);
        assertThat(client.received()).hasSize(AssistantService.MAX_TOOL_ROUNDS + 1);
    }

    @Test
    void anEmptyAnswerBecomesAPoliteSentence() {
        client.willAnswer("");

        assertThat(ask("?")).isEqualTo(AssistantService.NO_ANSWER);
    }

    @Test
    void sendsTheHistoryButNeverStartsWithTheAssistant() {
        client.willAnswer("Ok");
        List<AssistantTurn> history = List.of(
            new AssistantTurn(AssistantRole.ASSISTANT, "cut off"),
            new AssistantTurn(AssistantRole.CUSTOMER, "Dosa?"),
            new AssistantTurn(AssistantRole.ASSISTANT, "Two places"));

        service.ask(EMAIL, new AssistantRequest("The second", history));

        assertThat(client.received().get(0)).containsExactly(new ChatMessage.FromCustomer("Dosa?"),
            new ChatMessage.FromAssistant("Two places"), new ChatMessage.FromCustomer("The second"));
    }

    @Test
    void overTheLimitTheModelIsNotCalled() {
        doThrow(new AssistantBusyException("slow down")).when(rateLimiter).countMessage(anyString());

        assertThatThrownBy(() -> ask("Hi")).isInstanceOf(AssistantBusyException.class);
        assertThat(client.received()).isEmpty();
    }
}

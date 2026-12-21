package com.paperless.genai.genai;

import com.google.genai.errors.ApiException;
import com.paperless.genai.exception.GenAiRateLimitException;
import com.paperless.genai.exception.GenAiRequestException;
import com.paperless.genai.exception.GenAiUnavailableException;
import com.paperless.genai.service.SummaryGenerator;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Starts the whole application context, because only then the retry and circuit breaker annotations are active.
 * The test application.yaml has short waits.
 */
@Tag("integration")
@SpringBootTest
class GeminiSummaryGeneratorResilienceTest {

    @Autowired
    private SummaryGenerator summaryGenerator;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @MockitoBean
    private ChatModel chatModel;

    @BeforeEach
    void setUp() {
        // The circuit is shared by all tests, so every test starts with a closed circuit
        circuitBreakerRegistry.circuitBreaker("gemini").reset();
        // ChatClient reads the default options of the model for every request
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
    }

    // GIVEN ein Modell, das immer mit dem Gemini-Status 503 fehlschlägt
    // WHEN die Zusammenfassung erstellt wird
    // THEN wird das Modell 4 Mal aufgerufen und danach eine GenAiUnavailableException geworfen
    @Test
    void summarize_Status503_IsCalledFourTimes() {
        when(chatModel.call(any(Prompt.class))).thenThrow(wrapped(new ApiException(503, "UNAVAILABLE", "overloaded")));

        assertThrows(GenAiUnavailableException.class, () -> summaryGenerator.summarize("Hello World"));

        verify(chatModel, times(4)).call(any(Prompt.class));
    }

    // GIVEN ein Modell, das mit dem Gemini-Status 400 fehlschlägt
    // WHEN die Zusammenfassung erstellt wird
    // THEN wird das Modell nur einmal aufgerufen, weil ein falscher Request nicht wiederholt wird
    @Test
    void summarize_Status400_IsCalledOnce() {
        when(chatModel.call(any(Prompt.class))).thenThrow(wrapped(new ApiException(400, "INVALID_ARGUMENT", "bad key")));

        assertThrows(GenAiRequestException.class, () -> summaryGenerator.summarize("Hello World"));

        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    // GIVEN ein Modell, das immer mit dem Gemini-Status 429 fehlschlägt
    // WHEN die Zusammenfassung mehrmals erstellt wird
    // THEN wird das Modell pro Aufruf 4 Mal aufgerufen und der Circuit Breaker bleibt geschlossen
    @Test
    void summarize_Status429_IsRetriedAndCircuitStaysClosed() {
        when(chatModel.call(any(Prompt.class))).thenThrow(wrapped(new ApiException(429, "RESOURCE_EXHAUSTED", "quota")));

        assertThrows(GenAiRateLimitException.class, () -> summaryGenerator.summarize("Hello World"));
        assertThrows(GenAiRateLimitException.class, () -> summaryGenerator.summarize("Hello World"));

        verify(chatModel, times(8)).call(any(Prompt.class));
        assertEquals(CircuitBreaker.State.CLOSED, circuitBreakerRegistry.circuitBreaker("gemini").getState());
    }

    // GIVEN ein Modell, das immer mit dem Gemini-Status 503 fehlschlägt
    // WHEN die Zusammenfassung so oft erstellt wird, bis die Fehlerquote den Circuit Breaker öffnet
    // THEN wird das Modell nicht mehr aufgerufen und eine CallNotPermittedException geworfen
    @Test
    void summarize_CircuitOpens_ModelIsNoLongerCalled() {
        when(chatModel.call(any(Prompt.class))).thenThrow(wrapped(new ApiException(503, "UNAVAILABLE", "overloaded")));

        // First job: 4 failed attempts (below the minimum of 5 calls)
        assertThrows(GenAiUnavailableException.class, () -> summaryGenerator.summarize("Hello World"));
        // Second job: the fifth failed attempt opens the circuit, the next attempt is rejected and not retried
        assertThrows(CallNotPermittedException.class, () -> summaryGenerator.summarize("Hello World"));
        // Third job: rejected at once
        assertThrows(CallNotPermittedException.class, () -> summaryGenerator.summarize("Hello World"));

        verify(chatModel, times(5)).call(any(Prompt.class));
    }

    // Spring AI wraps the SDK error in a RuntimeException
    private RuntimeException wrapped(Throwable cause) {
        return new RuntimeException("Failed to generate content", cause);
    }
}

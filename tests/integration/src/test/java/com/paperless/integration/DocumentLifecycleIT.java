package com.paperless.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.awaitility.core.ConditionTimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

class DocumentLifecycleIT {

    private static final Path HELLO_PDF = Path.of("..", "sample-documents", "HelloWorld.pdf");

    private static RestClient client;

    private Long createdId;

    private record DocumentDto(Long id, String ocrText, String summary, String currentStatus) {
    }

    private record HistoryDto(String status, String comment) {
    }

    private record SearchHit(Long id) {
    }

    @BeforeAll
    static void connect() {
        client = RestClient.builder()
                .baseUrl(System.getProperty("paperless.baseUrl", "http://localhost") + "/api/v1")
                .build();
        await().atMost(Duration.ofMinutes(5))
                .pollInterval(Duration.ofSeconds(3))
                .ignoreExceptions()
                .alias("The stack is not reachable, start it as described in the README (End-to-end integration test)")
                .until(() -> client.get().uri("/health").retrieve().toBodilessEntity()
                        .getStatusCode().is2xxSuccessful());
    }

    @AfterEach
    void cleanUp() {
        if (createdId != null) {
            client.delete().uri("/documents/{id}", createdId).retrieve().toBodilessEntity();
        }
    }

    // GIVEN der laufende Stack mit allen Diensten und ein Beispiel-PDF mit dem Text Hello World
    // WHEN das Dokument hochgeladen, gesucht, manuell abgeschlossen und gelöscht wird
    // THEN durchläuft es OCR und Zusammenfassung, ist auffindbar, hat die volle Historie und ist danach weg
    @Test
    void documentLifecycle_UploadToDelete() {
        DocumentDto uploaded = upload("Integration test " + UUID.randomUUID());
        createdId = uploaded.id();
        assertThat(uploaded.currentStatus()).isEqualTo("RECEIVED");

        DocumentDto document = waitForStatus(createdId, "REVIEW_PENDING");
        assertThat(document.ocrText()).containsIgnoringCase("hello world");
        assertThat(document.summary())
                .as("no summary: start the stack with docker-compose.integration.yml as the README says,"
                        + " or set a real GEMINI_API_KEY")
                .isNotBlank();

        List<HistoryDto> history = historyOf(createdId);
        assertThat(history).extracting(HistoryDto::status, HistoryDto::comment).containsExactly(
                tuple("REVIEW_PENDING", "Summary generated"),
                tuple("SUMMARIZING", "OCR completed"),
                tuple("PROCESSING", "OCR started"),
                tuple("RECEIVED", "Document file uploaded"));

        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    assertThat(searchIds("Hello")).contains(createdId);
                    assertThat(searchIds("Helo")).contains(createdId);
                });

        client.post().uri("/documents/{id}/status", createdId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", "COMPLETED", "comment", "Checked by the integration test"))
                .retrieve().toBodilessEntity();
        assertThat(getDocument(createdId).currentStatus()).isEqualTo("COMPLETED");

        HttpStatusCode deleted = client.delete().uri("/documents/{id}", createdId)
                .retrieve().toBodilessEntity().getStatusCode();
        assertThat(deleted.value()).isEqualTo(204);
        HttpStatusCode afterDelete = client.get().uri("/documents/{id}", createdId)
                .exchange((request, response) -> response.getStatusCode());
        assertThat(afterDelete.value()).isEqualTo(404);
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> assertThat(searchIds("Hello")).doesNotContain(createdId));
    }

    private DocumentDto upload(String title) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new FileSystemResource(HELLO_PDF));
        form.add("title", title);
        return client.post().uri("/documents/upload")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form)
                .retrieve().body(DocumentDto.class);
    }

    private DocumentDto getDocument(Long id) {
        return client.get().uri("/documents/{id}", id).retrieve().body(DocumentDto.class);
    }

    private DocumentDto waitForStatus(Long id, String expected) {
        String[] lastStatus = {"none"};
        try {
            await().atMost(Duration.ofSeconds(180)).pollInterval(Duration.ofSeconds(2))
                    .until(() -> {
                        lastStatus[0] = getDocument(id).currentStatus();
                        return expected.equals(lastStatus[0]);
                    });
        } catch (ConditionTimeoutException e) {
            throw new AssertionError("Document " + id + " did not reach " + expected
                    + ", last status was " + lastStatus[0], e);
        }
        return getDocument(id);
    }

    private List<Long> searchIds(String query) {
        List<SearchHit> hits = client.get().uri("/documents/search?query={q}", query)
                .retrieve().body(new ParameterizedTypeReference<>() {
                });
        return hits.stream().map(SearchHit::id).toList();
    }

    private List<HistoryDto> historyOf(Long id) {
        return client.get().uri("/documents/{id}/history", id)
                .retrieve().body(new ParameterizedTypeReference<>() {
                });
    }
}

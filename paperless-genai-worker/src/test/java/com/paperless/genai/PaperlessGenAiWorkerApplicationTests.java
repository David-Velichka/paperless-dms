package com.paperless.genai;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@Tag("integration")
@SpringBootTest
class PaperlessGenAiWorkerApplicationTests {

    // GIVEN ein vollständig konfigurierter Spring Boot Anwendungskontext des Workers
    // WHEN der Anwendungskontext geladen wird
    // THEN lädt die Anwendung erfolgreich ohne Fehler
    @Test
    void contextLoads() {
    }

}

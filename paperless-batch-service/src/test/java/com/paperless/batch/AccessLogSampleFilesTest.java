package com.paperless.batch;

import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AccessLogSampleFilesTest {

    private static final Path XSD = Path.of("..", "docs", "access-log.xsd");
    private static final Path VALID_SAMPLE = Path.of("..", "tests", "sample-access-logs", "access-log-2026-12-17.xml");
    private static final Path INVALID_SAMPLE = Path.of("..", "tests", "sample-access-logs", "access-log-2026-12-18.xml");

    private Validator validator() throws SAXException {
        Schema schema = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
                .newSchema(XSD.toFile());
        return schema.newValidator();
    }

    // GIVEN die Beispieldatei access-log-2026-12-17.xml mit zehn gültigen Einträgen
    // WHEN sie gegen das Schema access-log.xsd geprüft wird
    // THEN ist sie gültig
    @Test
    void firstSample_IsValid() throws SAXException {
        Validator validator = validator();

        assertDoesNotThrow(() -> validator.validate(new StreamSource(VALID_SAMPLE.toFile())));
    }

    // GIVEN die Beispieldatei access-log-2026-12-18.xml mit absichtlich zwei ungültigen Einträgen
    // WHEN sie gegen das Schema access-log.xsd geprüft wird
    // THEN ist sie ungültig
    @Test
    void secondSample_IsInvalid() throws SAXException {
        Validator validator = validator();

        assertThrows(SAXException.class, () -> validator.validate(new StreamSource(INVALID_SAMPLE.toFile())));
    }
}

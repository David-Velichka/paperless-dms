package com.paperless.batch.processing;

import com.paperless.batch.dal.entity.DocumentAccessEntity;
import com.paperless.batch.mapper.DocumentAccessMapper;
import com.paperless.batch.xml.AccessLogEntry;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.infrastructure.item.ItemProcessor;

import java.time.DateTimeException;
import java.util.Set;
import java.util.TreeSet;

/**
 * Validates and maps one entry. An invalid entry is skipped (null) and only the names
 * of the invalid fields are logged, never their values.
 */
@RequiredArgsConstructor
@Slf4j
public class AccessLogEntryProcessor implements ItemProcessor<AccessLogEntry, DocumentAccessEntity> {

    private final Validator validator;
    private final DocumentAccessMapper mapper;
    private final String fileName;

    @Override
    public DocumentAccessEntity process(AccessLogEntry entry) {
        Set<ConstraintViolation<AccessLogEntry>> violations = validator.validate(entry);
        if (!violations.isEmpty()) {
            Set<String> fields = new TreeSet<>();
            violations.forEach(violation -> fields.add(violation.getPropertyPath().toString()));
            log.warn("Skipped invalid access log entry fileName={} fields={}", fileName, fields);
            return null;
        }
        try {
            return mapper.toEntity(entry, fileName);
        } catch (IllegalArgumentException | DateTimeException e) {
            // NumberFormatException: id beyond the Long range, DateTimeException: impossible date or time
            String field = e instanceof NumberFormatException ? "documentId"
                    : e instanceof DateTimeException ? "accessedAt" : "action";
            log.warn("Skipped invalid access log entry fileName={} fields=[{}]", fileName, field);
            return null;
        }
    }
}

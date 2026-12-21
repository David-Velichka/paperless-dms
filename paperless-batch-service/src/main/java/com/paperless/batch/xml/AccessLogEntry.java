package com.paperless.batch.xml;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One access element of an access log file. All fields are strings, so a wrong value
 * is skipped by the processor instead of failing the whole file. The rules mirror the XSD.
 */
@XmlRootElement(name = "access")
@XmlAccessorType(XmlAccessType.FIELD)
@Getter
@NoArgsConstructor
public class AccessLogEntry {

    @NotBlank
    @Pattern(regexp = "[1-9][0-9]*")
    private String documentId;

    @NotBlank
    @Size(max = 100)
    private String user;

    @NotBlank
    @Pattern(regexp = "VIEW|DOWNLOAD")
    private String action;

    @NotBlank
    @Pattern(regexp = ".+(Z|[+-][0-9]{2}:[0-9]{2})")
    private String accessedAt;

    public AccessLogEntry(String documentId, String user, String action, String accessedAt) {
        this.documentId = documentId;
        this.user = user;
        this.action = action;
        this.accessedAt = accessedAt;
    }
}

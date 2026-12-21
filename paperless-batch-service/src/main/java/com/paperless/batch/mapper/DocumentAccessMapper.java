package com.paperless.batch.mapper;

import com.paperless.batch.dal.entity.DocumentAccessEntity;
import com.paperless.batch.xml.AccessLogEntry;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface DocumentAccessMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "importedAt", ignore = true)
    @Mapping(target = "userName", source = "entry.user")
    @Mapping(target = "sourceFile", source = "sourceFile")
    DocumentAccessEntity toEntity(AccessLogEntry entry, String sourceFile);
}

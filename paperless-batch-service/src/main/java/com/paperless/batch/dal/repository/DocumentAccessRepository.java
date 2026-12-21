package com.paperless.batch.dal.repository;

import com.paperless.batch.dal.entity.DocumentAccessEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentAccessRepository extends JpaRepository<DocumentAccessEntity, Long> {

    long countBySourceFile(String sourceFile);
}

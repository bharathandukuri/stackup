package com.stackup.assessment_service.media.repository;

import com.stackup.assessment_service.media.model.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface StoredFileRepository extends JpaRepository<StoredFile, UUID>, StoredFileRepositoryCustom {

    Optional<StoredFile> findBySha256Hash(String sha256Hash);

    @Modifying
    @Query(value = "UPDATE stored_files SET last_used_at = NOW() WHERE id IN (:ids)", nativeQuery = true)
    int touchLastUsedAt(@Param("ids") Collection<UUID> ids);
}

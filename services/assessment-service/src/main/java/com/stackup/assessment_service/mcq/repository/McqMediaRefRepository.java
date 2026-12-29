package com.stackup.assessment_service.mcq.repository;

import com.stackup.assessment_service.mcq.model.McqMediaRef;
import com.stackup.assessment_service.mcq.model.McqMediaRefId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface McqMediaRefRepository extends JpaRepository<McqMediaRef, McqMediaRefId>, McqMediaRefRepositoryCustom {

    boolean existsByIdFileId(UUID fileId);

    List<McqMediaRef> findAllByIdMcqId(UUID mcqId);

    @Query("select distinct r.id.fileId from McqMediaRef r where r.id.mcqId = :mcqId")
    Set<UUID> findFileIdsByMcqId(@Param("mcqId") UUID mcqId);

    @Query("select distinct r.id.fileId from McqMediaRef r where r.id.mcqId in :mcqIds")
    Set<UUID> findFileIdsByMcqIds(@Param("mcqIds") Collection<UUID> mcqIds);
}

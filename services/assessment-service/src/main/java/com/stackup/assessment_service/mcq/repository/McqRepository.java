package com.stackup.assessment_service.mcq.repository;

import com.stackup.assessment_service.mcq.model.Mcq;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface McqRepository extends JpaRepository<Mcq, UUID>, McqRepositoryCustom {

    boolean existsByTopicId(UUID topicId);

    @Query("select distinct m from Mcq m left join fetch m.options where m.id in :ids")
    List<Mcq> findAllWithOptionsByIdIn(@Param("ids") Collection<UUID> ids);
}

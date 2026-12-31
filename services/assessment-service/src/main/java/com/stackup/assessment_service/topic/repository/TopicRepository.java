package com.stackup.assessment_service.topic.repository;

import com.stackup.assessment_service.topic.model.Topic;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TopicRepository extends JpaRepository<Topic, UUID> {

    Optional<Topic> findBySlugIgnoreCase(String slug);

    List<Topic> findAllByOrderByDepthAscDisplayOrderAscNameAsc();

    List<Topic> findByParentIdOrderByDisplayOrderAscNameAsc(UUID parentId);

    @Query("SELECT t.id FROM Topic t WHERE t.id = :topicId OR t.parentId = :topicId")
    List<UUID> findTopicAndChildIds(@Param("topicId") UUID topicId);

    boolean existsByParentId(UUID parentId);

    boolean existsByParentIdIsNullAndNameIgnoreCase(String name);

    boolean existsByParentIdIsNullAndSlugIgnoreCase(String slug);

    boolean existsByParentIdAndNameIgnoreCase(UUID parentId, String name);

    boolean existsByParentIdAndSlugIgnoreCase(UUID parentId, String slug);

    boolean existsByParentIdIsNullAndNameIgnoreCaseAndIdNot(String name, UUID id);

    boolean existsByParentIdIsNullAndSlugIgnoreCaseAndIdNot(String slug, UUID id);

    boolean existsByParentIdAndNameIgnoreCaseAndIdNot(UUID parentId, String name, UUID id);

    boolean existsByParentIdAndSlugIgnoreCaseAndIdNot(UUID parentId, String slug, UUID id);
}

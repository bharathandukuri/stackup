package com.stackup.assessment_service.mcq.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface McqRepositoryCustom {

    Page<McqSummaryRow> findSummaryPage(McqFilter filter, Pageable pageable);

    List<UUID> lockByIdsForUpdate(Collection<UUID> ids);
}

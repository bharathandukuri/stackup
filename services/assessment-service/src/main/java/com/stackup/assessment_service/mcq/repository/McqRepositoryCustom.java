package com.stackup.assessment_service.mcq.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface McqRepositoryCustom {

    Page<McqSummaryRow> findSummaryPage(McqFilter filter, Pageable pageable);
}

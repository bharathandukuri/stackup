package com.stackup.assessment_service.mcq.repository;

import java.util.Collection;
import java.util.UUID;

public interface McqMediaRefRepositoryCustom {

    void replaceMediaRefs(UUID mcqId, Collection<UUID> fileIds);
}

package com.stackup.assessment_service.media.controller;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.media.model.StoredFile;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.security.JwtAuthenticationFilter;
import com.stackup.assessment_service.security.SecurityErrorHandler;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = MediaController.class)
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    SecurityErrorHandler.class,
    JwtAuthenticationFilter.class
})
@ActiveProfiles("test")
class MediaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MediaStorageService mediaStorageService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void getMediaIsPublicSetsImmutableCacheAndHandlesETagAndNotFound() throws Exception {
        UUID fileId = UUID.randomUUID();
        String hash = "a".repeat(64);
        byte[] content = new byte[]{10, 20, 30, 40};

        StoredFile storedFile = new StoredFile();
        storedFile.setId(fileId);
        storedFile.setSha256Hash(hash);
        storedFile.setStorageKey("aa/aa/" + hash + "-" + fileId + ".webp");
        storedFile.setContentType("image/webp");
        storedFile.setByteSize(content.length);

        when(mediaStorageService.getStoredFileOrThrow(fileId)).thenReturn(storedFile);
        when(mediaStorageService.loadResourceOrThrow(storedFile)).thenReturn(new ByteArrayResource(content));

        mockMvc.perform(get("/media/{id}", fileId))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/webp"))
                .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, String.valueOf(content.length)))
                .andExpect(header().string(HttpHeaders.ETAG, "\"" + hash + "\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=31536000, public, immutable"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(content));

        mockMvc.perform(get("/media/{id}", fileId)
                        .header(HttpHeaders.IF_NONE_MATCH, "\"" + hash + "\""))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, "\"" + hash + "\""))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        UUID missingId = UUID.randomUUID();
        when(mediaStorageService.getStoredFileOrThrow(missingId))
                .thenThrow(new ResourceNotFoundException("Media file not found"));

        mockMvc.perform(get("/media/{id}", missingId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
}

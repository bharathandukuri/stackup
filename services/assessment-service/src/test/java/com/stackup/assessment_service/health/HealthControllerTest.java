package com.stackup.assessment_service.health;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.security.JwtAuthenticationFilter;
import com.stackup.assessment_service.security.SecurityErrorHandler;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroup;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.health.actuate.endpoint.SimpleStatusAggregator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.registry.DefaultHealthContributorRegistry;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = HealthController.class)
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    SecurityErrorHandler.class,
    JwtAuthenticationFilter.class
})
@ActiveProfiles("test")
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HealthEndpoint healthEndpoint;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void healthEndpointIsPublicAndReturnsUpSummaryWhenShowDetailsNever() throws Exception {
        HealthDescriptor descriptor = descriptorFor(() -> Health.up().withDetail("db", "ok").build());
        when(healthEndpoint.health()).thenReturn(descriptor);

        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void healthEndpointReturnsServiceUnavailableWhenDown() throws Exception {
        HealthDescriptor descriptor = descriptorFor(() -> Health.down().build());
        when(healthEndpoint.health()).thenReturn(descriptor);

        mockMvc.perform(get("/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"));
    }

    @Test
    void healthControllerReturnsFullDescriptorWhenShowDetailsAlways() {
        HealthEndpoint endpoint = mock(HealthEndpoint.class);
        HealthDescriptor descriptor = descriptorFor(() -> Health.up().withDetail("db", "ok").build());
        when(endpoint.health()).thenReturn(descriptor);

        HealthController controller = new HealthController(endpoint, "always");
        ResponseEntity<Object> response = controller.health();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(descriptor);
    }

    private HealthDescriptor descriptorFor(HealthIndicator indicator) {
        DefaultHealthContributorRegistry registry = new DefaultHealthContributorRegistry();
        registry.registerContributor("test", indicator);

        HealthEndpointGroup primary = mock(HealthEndpointGroup.class);
        when(primary.isMember("test")).thenReturn(true);
        when(primary.getStatusAggregator()).thenReturn(new SimpleStatusAggregator());
        when(primary.showComponents(any())).thenReturn(true);
        when(primary.showDetails(any())).thenReturn(true);

        HealthEndpoint endpoint = new HealthEndpoint(
                registry, null, HealthEndpointGroups.of(primary, Map.of()), null);
        return endpoint.health();
    }
}

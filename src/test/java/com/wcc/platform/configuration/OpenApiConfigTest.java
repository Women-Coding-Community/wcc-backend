package com.wcc.platform.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OpenApiConfigTest {

  private OpenApiConfig config;

  @BeforeEach
  void setUp() {
    config = new OpenApiConfig();
    // set the private appBaseUrl field used by customOpenApi()
    Field field = null;
    try {
      field = OpenApiConfig.class.getDeclaredField("appBaseUrl");
      field.setAccessible(true);
      field.set(config, "https://example.com/base");
    } catch (NoSuchFieldException | IllegalAccessException e) {
      // do nothing
    }
  }

  @Test
  @DisplayName("Given OpenAPI configuration, when creating it, then use the configured server URL")
  void customOpenApiSetsServerUrlFromAppBaseUrl() {
    OpenAPI openAPI = config.customOpenApi();
    assertThat(openAPI).isNotNull();

    assertThat(openAPI.getServers()).isNotNull();
    assertThat(openAPI.getServers().get(0).getUrl()).isEqualTo("https://example.com/base");
  }

  @Test
  @DisplayName(
      "Given bearer-secured operations, when customizing grouped docs, then require both bearer and API key")
  void shouldRequireBearerAndApiKeyInGroupedOpenApi() {
    final var securedOperation =
        new Operation()
            .security(
                java.util.List.of(
                    new SecurityRequirement().addList("apiKey"),
                    new SecurityRequirement().addList("bearerAuth")));
    final var publicOperation =
        new Operation().security(java.util.List.of(new SecurityRequirement().addList("apiKey")));
    final var openApi =
        new OpenAPI()
            .path("/secured", new PathItem().get(securedOperation))
            .path("/public", new PathItem().get(publicOperation));

    config
        .publicApi()
        .getOpenApiCustomizers()
        .forEach(customizer -> customizer.customise(openApi));

    assertThat(securedOperation.getSecurity()).hasSize(1);
    assertThat(securedOperation.getSecurity().get(0).keySet())
        .containsExactlyInAnyOrder("apiKey", "bearerAuth");
    assertThat(publicOperation.getSecurity()).hasSize(1);
    assertThat(publicOperation.getSecurity().get(0).keySet()).containsExactly("apiKey");
  }
}

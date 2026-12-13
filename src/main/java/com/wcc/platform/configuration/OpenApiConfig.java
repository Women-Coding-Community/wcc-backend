package com.wcc.platform.configuration;

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.security.SecuritySchemes;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Custom configuration for open api. */
@Configuration
@SecuritySchemes({
  @SecurityScheme(
      name = "apiKey",
      type = SecuritySchemeType.APIKEY,
      paramName = "X-API-KEY",
      in = io.swagger.v3.oas.annotations.enums.SecuritySchemeIn.HEADER),
  @SecurityScheme(
      name = "bearerAuth",
      type = SecuritySchemeType.HTTP,
      scheme = "bearer",
      bearerFormat = "JWT")
})
public class OpenApiConfig implements WebMvcConfigurer {

  private static final String ACTUATOR = "actuator";
  private static final String ACTUATOR_SPRING = "Spring Boot Actuator";

  @Value("${backend.app.url}")
  private String appBaseUrl;

  private static Consumer<Tag> renameActuator() {
    return tag -> {
      if (ACTUATOR.equalsIgnoreCase(tag.getName())) {
        tag.setName(ACTUATOR_SPRING);
      }
    };
  }

  private static Consumer<Operation> updateOperationTag() {
    return operation -> {
      if (operation.getTags() != null) {
        IntStream.range(0, operation.getTags().size())
            .filter(i -> ACTUATOR.equalsIgnoreCase(operation.getTags().get(i)))
            .forEach(i -> operation.getTags().set(i, ACTUATOR_SPRING));
      }
    };
  }

  /** Group OpenAPI for public APIs. */
  @Bean
  public GroupedOpenApi publicApi() {
    return GroupedOpenApi.builder()
        .group("public")
        .pathsToMatch("/api/**")
        .addOpenApiCustomizer(renameActuatorTagCustomizer())
        .addOpenApiCustomizer(securitySchemesCustomizer())
        .build();
  }

  /** Customize servers for open API. */
  @Bean
  public OpenAPI customOpenApi() {
    return new OpenAPI()
        .addServersItem(new Server().url(appBaseUrl).description("Configured server"))
        .addServersItem(new Server().url("/").description("Current host"));
  }

  /** Customize Actuator endpoint tag. */
  private OpenApiCustomizer renameActuatorTagCustomizer() {
    return openApi -> {
      if (openApi.getTags() != null) {
        openApi.getTags().forEach(renameActuator());
      }

      if (openApi.getPaths() != null) {
        openApi
            .getPaths()
            .values()
            .forEach(pathItem -> pathItem.readOperations().forEach(updateOperationTag()));
      }
    };
  }

  /**
   * Ensure generated OpenAPI maps the mentorship `cycleYear` to an integer.
   * This overrides the schema produced by the generator at runtime (used by `/api-docs`).
   */
  @Bean
  public OpenApiCustomizer cycleYearSchemaCustomizer() {
    return openApi -> {
      if (openApi.getComponents() == null) {
        return;
      }

      final var schemas = openApi.getComponents().getSchemas();
      if (schemas == null) {
        return;
      }

      final Schema<?> menteeRegistration = schemas.get("MenteeRegistration");
      final IntegerSchema integerSchema = new IntegerSchema().format("int32");
      if (menteeRegistration != null && menteeRegistration.getProperties() != null) {
        menteeRegistration.getProperties().put("cycleYear", integerSchema);
      }

      schemas.put("Year", integerSchema);
    };
  }

  /**
   * Ensure generated OpenAPI adds apiKey requirement to any operation that has bearerAuth
   * so Swagger UI attaches the X-API-KEY header alongside Bearer tokens.
   */
  @Bean
  public OpenApiCustomizer securitySchemesCustomizer() {
    return openApi -> {
      if (openApi.getPaths() == null) {
        return;
      }
      openApi.getPaths().values().stream()
          .flatMap(pathItem -> pathItem.readOperations().stream())
          .forEach(OpenApiConfig::ensureApiKeyPresent);
    };
  }

  private static void ensureApiKeyPresent(final Operation operation) {
    final var security = operation.getSecurity();
    if (security == null || security.isEmpty()) {
      return;
    }
    final boolean hasBearer = security.stream().anyMatch(s -> s.containsKey("bearerAuth"));
    if (hasBearer) {
      final var combinedRequirement = new SecurityRequirement();
      security.forEach(combinedRequirement::putAll);
      combinedRequirement.addList("apiKey");
      operation.setSecurity(List.of(combinedRequirement));
    }
  }
}

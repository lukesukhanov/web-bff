package ru.lukesv.webbff.app.properties;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class ForwardUrlPropertiesTest {
  // region Constants

  private static final String API_PROPERTY = "ru.lukesv.routes.forward-urls.api";

  // endregion
  // region Helpers

  private static ApplicationContextRunner contextRunner(@Nullable String api) {
    ApplicationContextRunner runner =
        new ApplicationContextRunner().withUserConfiguration(ForwardUrlPropertiesTestConfig.class);
    return api != null ? runner.withPropertyValues(API_PROPERTY + "=" + api) : runner;
  }

  // endregion
  // region Tests

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://127.0.0.1:9001",
        "https://api.example.com",
        "https://localhost:9001/",
        "https://[::1]:9001"
      })
  @DisplayName("Абсолютный https URL без пути привязывается к полю api")
  void bind_apiIsBaseUrl_bindsApi(String api) {
    contextRunner(api)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context.getBean(ForwardUrlProperties.class).getApi())
                  .isEqualTo(URI.create(api));
            });
  }

  @Test
  @DisplayName("Контекст не поднимается, если api не задан")
  void bind_apiIsMissing_failsWithValidationError() {
    contextRunner(null)
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(context.getStartupFailure())
                  .rootCause()
                  .isInstanceOf(BindValidationException.class)
                  .hasMessageContaining("on field 'api'");
            });
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "localhost:9001",
        "/relative",
        "http://127.0.0.1:9001",
        "ftp://127.0.0.1:9001",
        "https:///path",
        "https://127.0.0.1:9001/base",
        "https://127.0.0.1:9001?a=1",
        "https://127.0.0.1:9001#fragment",
        "https://user:password@127.0.0.1:9001"
      })
  @DisplayName("Контекст не поднимается, если api не является https URL вида host[:port]")
  void bind_apiIsNotBaseUrl_failsWithValidationError(String api) {
    contextRunner(api)
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(context.getStartupFailure())
                  .rootCause()
                  .isInstanceOf(BindValidationException.class)
                  .hasMessageContaining(
                      "API URL must be an absolute https URL with a host and no path or query");
            });
  }

  @ParameterizedTest
  @ValueSource(strings = {"not a url", "127.0.0.1:9001", "${API_URL}"})
  @DisplayName("Контекст не поднимается, если api не разбирается как URI")
  void bind_apiIsNotUri_failsWithBindError(String api) {
    contextRunner(api)
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(context.getStartupFailure())
                  .cause()
                  .isInstanceOf(BindException.class)
                  .hasMessageContaining(API_PROPERTY);
            });
  }

  // endregion
  // region Configs

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(ForwardUrlProperties.class)
  static class ForwardUrlPropertiesTestConfig {}

  // endregion
}

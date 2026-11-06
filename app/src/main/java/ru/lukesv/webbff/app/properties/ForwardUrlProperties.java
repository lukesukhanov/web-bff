package ru.lukesv.webbff.app.properties;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Настройки URL для направления запросов. */
@ConfigurationProperties("ru.lukesv.routes.forward-urls")
@Validated
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public class ForwardUrlProperties {
  // region Constants

  /** Множество допустимых схем для URL. */
  private static final Set<String> ALLOWED_SCHEMES = Set.of("https", "http");

  // endregion
  // region Fields

  /** URL для API запросов. */
  @NotNull private final URI api;

  // endregion
  // region Assertions

  /**
   * URL для API запросов имеет вид {@code https://host[:port]}?
   *
   * @return URL для API запросов имеет вид {@code https://host[:port]}?
   */
  @AssertTrue(message = "API URL must be an absolute https URL with a host and no path or query")
  boolean isApiBaseUrl() {
    if (api == null) {
      return true;
    }

    String path = api.getRawPath();
    return api.getScheme() != null
        && ALLOWED_SCHEMES.contains(api.getScheme())
        && api.getHost() != null
        && api.getRawUserInfo() == null
        && (path == null || path.isEmpty() || path.equals("/"))
        && api.getRawQuery() == null
        && api.getRawFragment() == null;
  }

  // endregion
}

package ru.lukesv.webbff.app.properties;

import jakarta.validation.constraints.NotBlank;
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
  // region Fields

  /** URL сервиса examiner. */
  @NotBlank private final String examiner;

  // endregion
}

package ru.lukesv.webbff.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** Основной класс сервиса. */
@SpringBootApplication
@ConfigurationPropertiesScan
class WebBffApp {
  // region Public static methods

  /** Основной метод сервиса. */
  static void main(String[] args) {
    SpringApplication.run(WebBffApp.class, args);
  }

  // endregion
}

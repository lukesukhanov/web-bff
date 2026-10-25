package ru.lukesv.webbff.app.configs;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions;
import org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions;
import org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;
import ru.lukesv.webbff.app.filters.AuthorizeFilter;
import ru.lukesv.webbff.app.properties.ForwardUrlProperties;

/** Конфигурация роутера. */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class RouterConfig {
  // region Dependencies

  private final ForwardUrlProperties forwardUrlProperties;

  // endregion
  // region Router functions

  /** Настраивает роутинг для API запросов. */
  @Bean
  RouterFunction<ServerResponse> apiRequests(AuthorizeFilter authorizeFilter) {
    return GatewayRouterFunctions.route("api")
        .HEAD("/api/**", HandlerFunctions.http())
        .POST("/api/**", HandlerFunctions.http())
        .GET("/api/**", HandlerFunctions.http())
        .OPTIONS("/api/**", HandlerFunctions.http())
        .PATCH("/api/**", HandlerFunctions.http())
        .PUT("/api/**", HandlerFunctions.http())
        .DELETE("/api/**", HandlerFunctions.http())
        .filter(authorizeFilter.filter())
        .before(BeforeFilterFunctions.uri(this.forwardUrlProperties.getXxx()))
        .build();
  }

  // endregion
}

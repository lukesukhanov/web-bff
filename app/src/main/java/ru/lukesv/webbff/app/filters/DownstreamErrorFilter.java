package ru.lukesv.webbff.app.filters;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.HandlerFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;
import ru.lukesv.shared.starters.service.codes.ServiceErrors;
import ru.lukesv.shared.starters.service.exceptions.ServiceException;

/** Фильтр, превращающий ошибки обращения к нижестоящему сервису в ответ шлюза. */
@Component
public class DownstreamErrorFilter {
  // region Filter function

  /** Обрабатывает ошибки обращения к нижестоящему сервису. */
  public HandlerFilterFunction<ServerResponse, ServerResponse> filter() {
    return (ServerRequest serverRequest, HandlerFunction<ServerResponse> next) -> {
      try {
        return next.handle(serverRequest);
      } catch (ResourceAccessException e) {
        HttpStatus status = isTimeout(e) ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.BAD_GATEWAY;
        ServiceException serviceException =
            new ServiceException(status, ServiceErrors.SERVICE_UNAVAILABLE);
        serviceException.initCause(e);
        throw serviceException;
      }
    };
  }

  // endregion
  // region Private static

  /**
   * Вызвана ли ошибка таймаутом?
   *
   * @param e Ошибка обращения к нижестоящему сервису.
   * @return Вызвана ли ошибка таймаутом?
   */
  private static boolean isTimeout(ResourceAccessException e) {
    for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
      if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
        return true;
      }
    }

    return false;
  }

  // endregion
}

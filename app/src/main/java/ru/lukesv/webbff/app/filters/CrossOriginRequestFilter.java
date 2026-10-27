package ru.lukesv.webbff.app.filters;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.HandlerFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;
import ru.lukesv.shared.starters.service.codes.ServiceErrors;
import ru.lukesv.shared.starters.service.exceptions.ServiceException;
import ru.lukesv.shared.utils.FetchMetadataUtils;

/**
 * Фильтр, отклоняющий изменяющие запросы, которые браузер отправил с другого origin.
 *
 * <p>Дополняет {@code SameSite=Strict} у куки сессии: та не защищает от запросов с поддоменов и
 * других портов того же сайта. Стоит перед авторизацией, поэтому такой запрос получает 403 до
 * чтения сессии.
 */
@Component
@Slf4j
public class CrossOriginRequestFilter {
  // region Filter function

  /** Отклоняет изменяющий запрос с другого origin. */
  public HandlerFilterFunction<ServerResponse, ServerResponse> filter() {
    return (ServerRequest serverRequest, HandlerFunction<ServerResponse> next) -> {
      String method = serverRequest.method().name();
      String secFetchSite =
          serverRequest.headers().firstHeader(FetchMetadataUtils.SEC_FETCH_SITE_HEADER);

      if (FetchMetadataUtils.isCrossOriginUnsafeRequest(method, secFetchSite)) {
        LOGGER.warn(
            "Rejected cross-origin {} request with Sec-Fetch-Site '{}'", method, secFetchSite);
        throw new ServiceException(HttpStatus.FORBIDDEN, ServiceErrors.REQUEST_REJECTED);
      }

      return next.handle(serverRequest);
    };
  }

  // endregion
}

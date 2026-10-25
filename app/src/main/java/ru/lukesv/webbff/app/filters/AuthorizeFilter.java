package ru.lukesv.webbff.app.filters;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.HandlerFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;
import ru.lukesv.auth.shared.constants.CookieNames;
import ru.lukesv.webbff.app.models.redis.UserSession;
import ru.lukesv.webbff.app.repositories.redis.UserSessionRepository;

/** Фильтр, авторизующий запрос. */
@Component
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AuthorizeFilter {
  // region Constants

  /** Шаблон для значения Bearer хедера Authorization. */
  private static final String AUTHORIZATION_HEADER_BEARER_VALUE_TEMPLATE = "Bearer %s";

  // endregion
  // region Dependencies

  private final UserSessionRepository userSessionRepository;

  // endregion
  // region Filter function

  /** Авторизует запрос. */
  public HandlerFilterFunction<ServerResponse, ServerResponse> filter() {
    return (ServerRequest serverRequest, HandlerFunction<ServerResponse> next) -> {
      Cookie sessionIdCookie = serverRequest.cookies().getFirst(CookieNames.USER_SESSION_ID);

      if (sessionIdCookie == null) {
        return ServerResponse.status(HttpStatus.UNAUTHORIZED).build();
      }

      String userSessionId = sessionIdCookie.getValue();
      Optional<UserSession> userSessionOpt;

      try {
        userSessionOpt = this.userSessionRepository.get(userSessionId);
      } catch (Exception e) {
        LOGGER.error("Failed to get user session by ID from Redis", e);
        return ServerResponse.status(HttpStatus.UNAUTHORIZED).build();
      }

      if (userSessionOpt.isEmpty()) {
        return ServerResponse.status(HttpStatus.UNAUTHORIZED).build();
      }

      UserSession userSession = userSessionOpt.get();
      boolean accessTokenIsExpired =
          userSession.getAccessTokenExpiresDate().isBefore(Instant.now());

      if (accessTokenIsExpired) {
        return ServerResponse.status(HttpStatus.UNAUTHORIZED).build();
      }

      ServerRequest updatedServerRequest =
          ServerRequest.from(serverRequest)
              .headers(
                  (HttpHeaders httpHeaders) -> {
                    httpHeaders.set(
                        HttpHeaders.AUTHORIZATION,
                        AUTHORIZATION_HEADER_BEARER_VALUE_TEMPLATE.formatted(
                            userSession.getAccessToken()));
                    String updatedCookies = this.updateCookies(serverRequest);

                    if (!updatedCookies.isEmpty()) {
                      httpHeaders.set(HttpHeaders.COOKIE, updatedCookies);
                    } else {
                      httpHeaders.remove(HttpHeaders.COOKIE);
                    }
                  })
              .build();

      return next.handle(updatedServerRequest);
    };
  }

  // endregion
  // region Private

  /**
   * Обновляет куки.
   *
   * @param serverRequest Запрос.
   * @return Обновлённые куки.
   */
  private String updateCookies(ServerRequest serverRequest) {
    return serverRequest.cookies().values().stream()
        .flatMap(List::stream)
        .filter((Cookie cookie) -> !CookieNames.USER_SESSION_ID.equals(cookie.getName()))
        .map((Cookie cookie) -> cookie.getName() + "=" + cookie.getValue())
        .collect(Collectors.joining("; "));
  }

  // endregion
}

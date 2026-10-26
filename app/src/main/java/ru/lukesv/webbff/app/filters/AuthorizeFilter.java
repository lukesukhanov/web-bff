package ru.lukesv.webbff.app.filters;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Optional;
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
import redis.clients.jedis.exceptions.JedisException;
import ru.lukesv.auth.shared.constants.CookieNames;
import ru.lukesv.shared.starters.service.codes.ServiceErrors;
import ru.lukesv.shared.starters.service.exceptions.ServiceException;
import ru.lukesv.webbff.app.models.redis.UserSession;
import ru.lukesv.webbff.app.repositories.redis.UserSessionRepository;

/** Фильтр, авторизующий запрос. */
@Component
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AuthorizeFilter {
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
      } catch (JedisException e) {
        LOGGER.error("Failed to get user session by ID from Redis", e);
        throw new ServiceException(
            HttpStatus.SERVICE_UNAVAILABLE, ServiceErrors.SERVICE_UNAVAILABLE);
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
                        "Bearer %s".formatted(userSession.getAccessToken()));
                    httpHeaders.remove(HttpHeaders.COOKIE);
                  })
              .build();

      return next.handle(updatedServerRequest);
    };
  }

  // endregion
}

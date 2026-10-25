package ru.lukesv.webbff.app.repositories.redis;

import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import redis.clients.jedis.RedisClient;
import ru.lukesv.auth.shared.constants.RedisKeys;
import ru.lukesv.webbff.app.models.redis.UserSession;
import tools.jackson.databind.ObjectMapper;

/** Репозиторий для работы с сессиями пользователей. */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class UserSessionRepository {
  // region Constants

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  // endregion
  // region Dependencies

  private final RedisClient redisClient;

  // endregion
  // region Public

  /**
   * Получает сессию пользователя.
   *
   * @param userSessionId ID сессии пользователя.
   * @return Сессия пользователя.
   */
  public Optional<UserSession> get(String userSessionId) {
    String userSessionAsString = this.redisClient.hget(RedisKeys.USER_SESSION_KEY, userSessionId);
    return userSessionAsString != null
        ? Optional.of(OBJECT_MAPPER.readValue(userSessionAsString, UserSession.class))
        : Optional.empty();
  }

  // endregion
}

package ru.lukesv.webbff.app.models.redis;

import java.time.Instant;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Сессия пользователя. */
@RequiredArgsConstructor
@Getter
public final class UserSession {
  // region Fields

  /** Access токен, выданный агенту пользователя. */
  private final String accessToken;

  /** Дата истечения срока действия access токена. */
  private final Instant accessTokenExpiresDate;

  // endregion
}

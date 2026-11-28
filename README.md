# web-bff

API-шлюз (backend-for-frontend): проверяет сессию в Redis и проксирует `/api/vN/**` в
downstream-сервис. Шлюз не содержит бизнес-логики и не знает о доменной модели.

## Стек

- Java 25, Spring Boot 4.1.1, Gradle 9.8.1
- Spring Cloud Gateway Server MVC (servlet, не WebFlux)
- Jedis + Redis
- Error Prone + NullAway, Spotless

## Маршрутизация

```text
браузер -> reverse proxy -> web-bff -> downstream service
```

`configs/RouterConfig` — единственный маршрут: `/api/**` проксируется на URL из
`ru.lukesv.routes.forward-urls.api`. Path и query сохраняются, меняются только scheme/host/port.

Порядок фильтров:

1. `CrossOriginRequestFilter` — отклоняет изменяющие cross-origin запросы по `Sec-Fetch-Site`.
2. `AuthorizeFilter` — читает cookie `userSessionId`, достаёт сессию из Redis и подставляет
   `Authorization: Bearer <accessToken>`, удаляя все cookie.
3. `DownstreamErrorFilter` — превращает ошибки обращения к downstream в `502`/`504`.

Контроллеров в BFF нет: новые API добавляются в downstream-сервис. Если downstream'ов
несколько, для каждого нужен свой маршрут и поле URL в конфигурации.

## Ошибки

| Ситуация | Ответ |
|---|---|
| Нет cookie, нет сессии, истёк access token или JSON не читается | `401` без тела |
| Изменяющий cross-origin запрос | `403`, `001.0013` |
| Redis недоступен | `503`, `001.0012` |
| Таймаут downstream | `504`, `001.0012` |
| Другая ошибка соединения с downstream | `502`, `001.0012` |

Таймауты HTTP-клиента: connect `2s`, read `5s`. Долгий downstream вернёт `504` раньше, чем
reverse proxy.

## Конфигурация

| Переменная | Назначение |
|---|---|
| `API_URL` | Абсолютный URL downstream-сервиса без path/query, например `http://127.0.0.1:8080`. |
| `TRUSTED_PROXIES` | Regex IP-адресов доверенных прокси для обработки `X-Forwarded-*`. |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_DB_INDEX`, `REDIS_LOGIN`, `REDIS_PASSWORD` | Подключение к Redis. |
| `SERVER_PORT` | Порт сервиса. |

Свойства валидируются при старте: без обязательных значений сервис не поднимется.

## Локальный запуск

Сначала опубликуйте общие артефакты:

```bash
(cd ../shared && ./gradlew publishToMavenLocal)
(cd ../auth && ./gradlew :shared:publishToMavenLocal)
```

Создайте локальный конфиг:

```bash
cp app/src/main/resources/application-dev.yaml.sample app/src/main/resources/application-dev.yaml
```

В sample у `api` может быть указан `https`; если локальный downstream слушает HTTP, поставьте
`api: http://127.0.0.1:<port>`.

```bash
SPRING_PROFILES_ACTIVE=dev ./gradlew :app:bootRun
```

Без `logback-properties.xml` root level = `WARN`; для `INFO` скопируйте sample.

Клиент и BFF должны быть на одном origin: CORS здесь не настроен, а cookie сессии —
`Secure`/`SameSite=Strict`. Обычно BFF ставится за reverse proxy, который отдаёт и фронтенд.

## Redis-контракт

Модель `UserSession` в BFF содержит только `accessToken` и `accessTokenExpiresDate`. Остальные
поля auth игнорируются. Переименование или удаление этих полей ломает шлюз — менять нужно
синхронно auth и BFF.

BFF не обновляет токены и не валидирует JWT: он только читает сессию из Redis и передаёт
access token downstream. Обновление — задача auth; клиент на `401` вызывает
`/api/v1/oidc/session` и повторяет запрос один раз.

## Как использовать в другом проекте

- Укажите `API_URL` на свой downstream и настройте `TRUSTED_PROXIES` под reverse proxy.
- Подключите тот же Redis и те же имена ключей/cookie, что использует auth.
- Downstream должен сам проверять JWT: BFF не валидирует подпись и audience.
- Если downstream'ов несколько, добавьте маршруты в `RouterConfig` и отдельные URL в
  `ForwardUrlProperties`.
- Не добавляйте сюда refresh-логику и бизнес-контроллеры: шлюз должен оставаться тонким.

## Сборка и проверка

```bash
./gradlew build
./gradlew spotlessApply
```

Тестовых исходников и CI в репозитории нет; проверка — сборка и ручной сценарий через reverse
proxy.

## Соседние репозитории

- [`shared`](../shared/README.md) — общие библиотеки и контракты.
- [`auth`](../auth/README.md) — OIDC-сервис, который создаёт сессию в Redis.

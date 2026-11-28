# B2B-маркетплейс ИТ-услуг с верификацией и эскроу

Командный учебный проект магистратуры УрФУ. Маркетплейс позволит компаниям публиковать задания и находить исполнителей с подтверждённой квалификацией. Оплата резервируется до приёмки результата.

Стек проекта — Java/Spring, React и PostgreSQL.

Адрес стенда — <https://it-pod.ru>.

## Дизайн интерфейса

[Правила и примеры для макетов](DESIGN.md) используются при разработке и проверке экранов.

## Локальная сборка и запуск

Для запуска всего приложения нужен Docker Desktop в режиме Linux-контейнеров с Docker Compose 2.24.4 или новее. Выполняйте команды из корня репозитория.

### Разовая настройка на новом компьютере

Выполните этот блок в PowerShell. Он добавит недостающие секреты в каталог `secrets/`, который исключён из Git. Пароль `postgres` нужен для администрирования, пароль `marketplace_app` — для подключения к базе `marketplace`. Ключ `marketplace_jwt_secret` используется для подписи токенов.

```powershell
New-Item -ItemType Directory -Force secrets | Out-Null
New-Item -ItemType Directory -Force data/portfolio | Out-Null
docker run --rm --network none -v "${PWD}/secrets:/secrets" -v "${PWD}/ci/init-secrets.sh:/init-secrets.sh:ro" --entrypoint sh postgres:17-alpine /init-secrets.sh
```

### Запуск всего приложения

Spring сохраняет файлы портфолио в каталоге `/var/lib/marketplace/portfolio`, заданном через `MARKETPLACE_PORTFOLIO_DIRECTORY`. На хосте ему соответствует `./data/portfolio` относительно `compose.yaml`. При запуске на Linux подготовьте каталог командой `sudo install -d -o 10001 -g 10001 -m 0750 ./data/portfolio`, чтобы пользователь Spring мог записывать файлы.

После разовой настройки поднимайте приложение одной командой:

```powershell
docker compose up -d --build --wait
```

Docker собирает React и Spring из текущего кода. Nginx отдаёт страницу и проксирует запросы к Spring, а PostgreSQL хранит данные в именованном томе. На <http://localhost:8081/> отображается статус сервера, а форма регистрации доступна на <http://localhost:8081/register>. Ответ API проверки состояния можно посмотреть по адресу <http://localhost:8081/api/v1/health>.

Для остановки выполните `docker compose stop`. При следующем запуске пароли и данные базы сохранятся.

Процесс автоматической выкладки описан в [документации стенда](docs/deployment.md).

# Инструкция для ИИ-агентов

Этот репозиторий развивают ИИ-агенты по заданиям владельца проекта. Перед работой прочитайте этот файл и `docs/ARCHITECTURE.md`.

## Контекст

Платформа для разработки и тестирования Android-приложения. Назначение приложения пока не определено, поэтому архитектуру не привязывают к предметной области. Процесс: агент меняет код, CI собирает подписанный APK, тестировщики обновляются из приложения, приложение само отправляет логи и ошибки, агент разбирает их и выпускает исправление.

## Правила работы

- Не принимать необратимых архитектурных решений без согласования с владельцем.
- Не добавлять функциональность, не относящуюся к текущему заданию, и преждевременные абстракции.
- Не выдавать заглушки и имитации за работающую функциональность. Если что-то не проверено, так и писать.
- Проверять каждый реализованный компонент. Для критических компонентов писать автоматические тесты.
- Документировать изменения и известные ограничения (в `docs/` и в сообщении коммита).
- Секреты, ключи подписи, `*.jks`, `sb_secret_*` и сервисные ключи Supabase никогда не коммитить.
- Publishable-ключ и URL проекта Supabase публичны по замыслу, их можно хранить в коде. Защита держится на RLS и коде приглашения.

## Сборка и релизы

- CI: `.github/workflows/build.yml`. Push в `main` даёт канал `beta`, тег `v*` даёт `stable`.
- Версия задаётся параметрами Gradle `-PappChannel`, `-PappVersionCode`, `-PappVersionName` (см. `app/build.gradle.kts`).
- Откат на меньший versionCode невозможен без удаления приложения. «Откат» делается выпуском старого кода с новым versionCode.
- Подпись обновлений должна совпадать с подписью установленной версии, иначе Android не обновит приложение с сохранением данных.

## Серверная часть (Supabase, проект «-свалка», ref `ebagmaioqvzmyybovkyz`)

Таблицы в схеме `public` (везде включён RLS):

- `profiles`: роль пользователя (`admin` или `tester`), создаётся автоматически при регистрации.
- `releases`: опубликованные сборки (канал, версия, путь в бакете `apk`, SHA-256, changelog).
- `events`: логи приложения (действия, системные события, ошибки, краши) с версией, сессией и устройством.
- `feedback`: обращения тестировщиков (тип `bug` или `idea`, текст, путь скриншота, `session_id`, версия, внутренний `status`: `new`, `in_progress`, `fixed`, `declined`). Тестировщик статус не видит, меняют его только админ и агенты.
- `feature_flags`: удалённое управление экспериментальными функциями.
- `invite_codes`: коды приглашения для регистрации (проверяются триггером на `auth.users`).
- Представление `error_summary`: ошибки и краши, сгруппированные по отпечатку.
- Представление `feedback_context`: обращение вместе с событиями его сессии и событиями этого пользователя за 10 минут до него.

Хранилище: бакет `apk` (читают вошедшие пользователи, пишет только CI) и `screenshots` (папка на пользователя, только JPEG и PNG, до 5 МБ; путь скриншота хранится в `feedback.screenshot_path`).

Где смотреть ошибки для анализа:

```sql
select * from public.error_summary order by last_seen desc limit 20;
select * from public.events where fingerprint = '<fingerprint>' order by occurred_at desc limit 50;
-- обращения тестировщиков
select id, kind, body, status, screenshot_path, app_version_code, created_at from public.feedback where status = 'new' order by created_at;
-- что происходило перед обращением (события сессии и 10 минут до него)
select occurred_at, level, type, message, data from public.feedback_context where feedback_id = '<id>' order by occurred_at;
-- взять обращение в работу и закрыть
update public.feedback set status = 'in_progress' where id = '<id>';
```

## Ограничения Android, которые нужно учитывать

- Тихой установки APK нет: установка идёт через PackageInstaller и требует подтверждения пользователя.
- Приложения должны быть зарегистрированы верифицированным разработчиком (Android Developer Console), требование вводится по регионам с 30.09.2026 и глобально с 2027 года.
- Google Play пока не используется, поэтому самообновление из приложения допустимо.


## Карта кода приложения (этап 2)

Один модуль `app`, пакет `app.platform.base`:

- `core/`: `AppContainer` (ручная сборка зависимостей), `SupabaseHttp` (единый сетевой слой), `AppLog` (единая точка логирования: Logcat и очередь событий), `Hashing`.
- `auth/`: вход и регистрация по коду приглашения (Supabase Auth по REST), `SessionStore` (сессия шифруется ключом AndroidKeyStore), `AuthViewModel`, `AuthScreen`.
- `updater/`: `UpdateManager` (проверка, загрузка, проверка SHA-256 и подписи, установка), `ReleasesRepository`, `ApkDownloader` (с докачкой), `ApkVerifier`, `ApkInstaller` (PackageInstaller), `UpdateCheckWorker` (WorkManager, раз в 6 часов), `UpdateNotifier`.
- `logging/`: `EventLogger`, `Redactor`, `Fingerprint`, `EventStore` (файловая очередь), `CrashHandler`, `EventUploader`, `SupabaseEventSender`, `EventUploadWorker` (WorkManager, раз в 15 минут), `LogConfig`, `DeviceInfo`.
- `feedback/`: `Feedback` (модели и чистые правила), `FeedbackRepository` (отправка и история), `SupabaseFeedbackApi` (Storage и PostgREST), `ScreenshotCapture` (PixelCopy и сжатие), `FeedbackViewModel`, `FeedbackScreen`, `FeedbackListViewModel`, `FeedbackListScreen`.
- `ui/`: `AppRoot` (навигация, маршруты в `Routes`, кнопка «Сообщить» поверх экранов), `HomeScreen`, `ChangelogScreen`, `AppTheme`.

Подробности и принятые решения: `docs/ARCHITECTURE.md`. Порядок проверки на устройстве: `docs/TESTING.md`. Логирование и краши: `docs/LOGGING.md`. Обратная связь: `docs/FEEDBACK.md`.

## Правила для кода

- Логику, не зависящую от Android (разбор ответов, версии, хэши, сопоставление ошибок), держать в чистых объектах и покрывать тестами в `app/src/test`. Запуск: `gradle :app:testReleaseUnitTest`. CI запускает тесты перед сборкой: упавший тест останавливает выпуск.
- Токены, пароли, коды приглашения и почту в логи не писать.
- Значимые действия логировать через `AppLog.action`, ошибки через `AppLog.e` (уходят на сервер сразу). Код отправки событий (`logging/EventUploader*`, `SupabaseEventSender`) не пишет в журнал о собственных сбоях: это вызовет цикл.
- Новые таблицы Supabase требуют не только RLS-политики, но и явного `GRANT` нужной роли (права по умолчанию не выдаются). Если право выдано только на часть колонок (как INSERT в `feedback`), клиент обязан слать только эти колонки: любая другая колонка даёт 42501 на весь запрос.
- Вставка в PostgREST: один объект или массив с ОДИНАКОВЫМ набором ключей, иначе ответ 400 «All object keys must match».

## Релизы и changelog

- Сообщение коммита в `main` становится описанием релиза. Первая строка показывается тестировщику в уведомлении и на экране обновления, поэтому пишите её понятным человеку языком без служебных слов.
- Версия `0.1.N` и `versionCode` равны номеру запуска workflow (см. `.github/workflows/build.yml`).

## Флаги функций (этап 5)
- Экспериментальное включается только за флагом: `container.featureFlags.isEnabled("ключ")`. Флаги читаются из `public.feature_flags` («-свалка»), канал `beta`, `stable` или `NULL` (все). Нет флага или нет связи значит выключено; между запусками действует кэш.
- Менять флаги может только админ, через SQL (см. docs/RELEASING.md). Клиенту запись в `feature_flags` не выдана.
- Как добавить модуль: docs/NEW_MODULE.md. Как выпустить версию и откатиться: docs/RELEASING.md. Что принято и с какими ограничениями: docs/ACCEPTANCE.md.

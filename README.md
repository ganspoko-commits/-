# Android Platform

Базовая нативная платформа Android-разработки: Kotlin, Jetpack Compose, Material 3. Цель: фундамент, на котором ИИ-агенты развивают приложение, а тестировщики получают обновления прямо в приложении и автоматически отправляют диагностику.

Подробные правила для агентов: [AGENTS.md](AGENTS.md). Архитектура и решения: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Как выходят сборки

| Событие | Канал | Версия |
|---|---|---|
| push в `main` | `beta` (applicationId `app.platform.base.beta`) | `0.1.<номер запуска>` |
| тег `v1.2.3` | `stable` (applicationId `app.platform.base`) | `1.2.3` |

`versionCode` равен номеру запуска workflow, поэтому он всегда растёт. Workflow `.github/workflows/build.yml` собирает подписанный APK, проверяет подпись, кладёт его в закрытый бакет Supabase `apk` и регистрирует запись в таблице `releases`.

## Разовая настройка секретов

В репозитории: Settings → Secrets and variables → Actions → New repository secret.

| Секрет | Что это |
|---|---|
| `SUPABASE_URL` | `https://ebagmaioqvzmyybovkyz.supabase.co` |
| `SUPABASE_SECRET_KEY` | secret-ключ проекта Supabase (Settings → API Keys). Никогда не коммитить |
| `KEYSTORE_BASE64` | ключ подписи APK, закодированный в base64 |
| `KEYSTORE_PASSWORD` | пароль хранилища ключей |
| `KEY_ALIAS` | алиас ключа |
| `KEY_PASSWORD` | пароль ключа |

### Создание ключа подписи (один раз)

```bash
keytool -genkeypair -v -keystore release.jks -alias platform \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 release.jks     # значение для KEYSTORE_BASE64
```

Файл `release.jks` и пароли сохраните в надёжном месте вне репозитория. Потеря ключа означает, что обновить установленное приложение будет нельзя: придётся удалить его и поставить заново (данные пропадут). Файлы `*.jks` игнорируются через `.gitignore`.

## Локальная сборка

```bash
gradle :app:assembleDebug
```

Gradle wrapper пока не добавлен: CI использует Gradle 8.9 напрямую. Добавить wrapper (`gradle wrapper --gradle-version 8.9`) можно отдельным коммитом.

## Структура

```
app/                      приложение (Compose, Material 3)
gradle/libs.versions.toml версии зависимостей
scripts/publish_release.sh  загрузка APK в Supabase
.github/workflows/        сборка и публикация
docs/                     архитектура и решения
```

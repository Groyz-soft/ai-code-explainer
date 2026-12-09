# AI Code Explainer — плагин для JetBrains IDE

Плагин объясняет код с помощью ИИ прямо в редакторе. Поддерживает любой
**OpenAI-совместимый API** (OpenAI, OpenRouter, DeepSeek, Google Gemini и другие).

## Возможности

- **Правый клик по коду → `AI Code Explainer` → `Объяснить код`** (или `Ctrl+Alt+E`).
  Если ничего не выделено — объясняет весь открытый файл.
- **`Спросить об этом коде…`** (`Ctrl+Alt+Shift+E`) — свой вопрос по выделенному коду.
- Ответ приходит **потоком** в панель справа: можно остановить, скопировать,
  очистить, **повторить** запрос.
- **Авто-повторы**: при 503/429 и сетевых сбоях плагин делает до 5 попыток
  с нарастающими паузами.
- **Запасные модели**: через запятую в настройках — плагин переключится на них,
  если основная недоступна.
- **Уточняющие вопросы** в поле внизу панели (Enter — отправить), модель помнит
  контекст диалога.
- В настройках: API-ключ, Base URL, модель, системный промпт, лимит кода,
  температура.

## Установка

### Вариант 1 — через IDE (рекомендуется)

1. `Settings` → `Plugins` → шестерёнка → **Install Plugin from Disk…**
2. Выберите `AICodeExplainer-1.1.0.zip`.
3. Перезапустите IDE.

### Вариант 2 — скриптом

1. Распакуйте release-архив.
2. Закройте IDE.
3. Запустите `install.bat` (двойным кликом).
   Скрипт найдёт установленные JetBrains IDE и скопирует плагин в их каталог плагинов.
   Если нужно указать конкретную IDE: `install.bat PyCharmCE2025.2`.
4. Запустите IDE.

## Настройка

`Settings` → `Tools` → **AI Code Explainer**.

| Поле | Значение |
| --- | --- |
| API-ключ | ключ вашего провайдера (`sk-...` или другой) |
| Base URL | адрес OpenAI-совместимого API, обычно заканчивается на `/v1` |
| Модель | имя модели, доступной вашему ключу |

Кнопка **«Проверить подключение»** делает `GET /models` и показывает, работает ли
ключ и есть ли выбранная модель в списке (ответ не дольше 15 секунд).

Примеры Base URL:

| Провайдер | Base URL |
| --- | --- |
| OpenAI | `https://api.openai.com/v1` |
| OpenRouter | `https://openrouter.ai/api/v1` |
| DeepSeek | `https://api.deepseek.com/v1` |
| Google Gemini (OpenAI-совместимый слой) | `https://generativelanguage.googleapis.com/v1beta/openai/` |

> Если ключ привязан к IP (whitelist), текущий IP должен быть добавлен в белый
> список в личном кабинете провайдера, иначе API отвечает `401`.

## Сборка

Нужны установленная JetBrains IDE и JDK 21 (подойдёт JBR из IDE).
Gradle **9.x** (плагин IntelliJ Platform 2.20 не работает с Gradle 8).

Путь к IDE задаётся в `gradle.properties` (`idePath=...`), JDK — там же
(`org.gradle.java.home=...`).

```powershell
.\make-release.ps1
```

или только плагин:

```powershell
.\build.ps1
```

Готовые файлы:

- `build\distributions\AICodeExplainer-1.1.0.zip` — для «Install Plugin from Disk»
- `build\distributions\AICodeExplainer-1.1.0-release.zip` — архив для публикации
  (плагин + `install.bat` + `README.md`)

## Запуск из исходников (для отладки)

```powershell
& "$env:LOCALAPPDATA\gradle-dist\gradle-9.1.0\bin\gradle.bat" runIde
```

## Структура

- `ChatClient` — HTTP/SSE клиент, без внешних зависимостей
- `ExplainPanel` — панель с чатом и стримингом
- `HtmlRenderer` — простой Markdown → HTML для ответов модели
- `ExplainerSettings` / `ExplainerSettingsConfigurable` — настройки
- `ExplainCodeAction` / `AskCodeAction` / `ShowPanelAction` — действия в меню

## Безопасность

В архиве нет API-ключей. Ключ хранится только в конфигурации IDE
(`options\ai-code-explainer.xml`) и отправляется исключительно на указанный
в настройках Base URL.

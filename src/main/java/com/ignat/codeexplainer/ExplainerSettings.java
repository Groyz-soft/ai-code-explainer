package com.ignat.codeexplainer;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Настройки плагина: сохраняются в конфигурации IDE.
 */
@State(
        name = "AICodeExplainerSettings",
        storages = @Storage("ai-code-explainer.xml")
)
public final class ExplainerSettings implements PersistentStateComponent<ExplainerSettings.State> {

    public static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";
    public static final String DEFAULT_MODEL = "gpt-4o-mini";

    /** Прежний промт (до 1.1.1): если он сохранён в настройках без правок, заменяем на новый. */
    private static final String LEGACY_SYSTEM_PROMPT =
            "Ты — опытный программист и наставник. Объясняй код точно, по делу и понятным языком. "
                    + "Отвечай по-русски. Используй заголовки, списки и примеры, где это уместно. "
                    + "Если код содержит ошибку или потенциальную проблему — укажи на неё и предложи исправление. "
                    + "Не выдумывай функции и поведение, которых нет в коде.";

    public static final String DEFAULT_SYSTEM_PROMPT =
            "Ты объясняешь код и ошибки новичкам, которые только учатся программировать. "
                    + "Пиши по-русски, простыми короткими предложениями. Сложный термин, без которого не обойтись, "
                    + "сразу поясняй одной фразой. "
                    + "Объясняй только то, что реально есть в присланном коде или тексте ошибки, ничего не выдумывай. "
                    + "Если в коде есть ошибка (или прислан текст ошибки) — скажи, в какой строке проблема, "
                    + "почему она возникла и как её исправить; покажи исправленную строку или фрагмент. "
                    + "Если ошибок нет — про ошибки вообще не пиши. "
                    + "Не пиши ничего лишнего: без приветствий, вступлений, выводов, похвалы и пересказа вопроса. "
                    + "Не давай советов по стилю, оптимизации и улучшению кода, пока об этом не просили. "
                    + "Отвечай коротко: обычно хватает нескольких предложений или короткого списка. "
                    + "Длинный код объясняй по смысловым блокам, а не строка за строкой. "
                    + "Не используй таблицы; можно короткие списки, **жирный** и `код`.";

    public static final class State {
        public String apiKey = "";
        public String baseUrl = DEFAULT_BASE_URL;
        public String model = DEFAULT_MODEL;
        /** Запасные модели через запятую: используются, если основная недоступна (503/429). */
        public String fallbackModels = "";
        public String systemPrompt = DEFAULT_SYSTEM_PROMPT;
        public int maxCodeChars = 30000;
        public int temperature10 = 2; // 0..10 -> /10
    }

    private State state = new State();

    public static ExplainerSettings getInstance() {
        return ApplicationManager.getApplication().getService(ExplainerSettings.class);
    }

    @Override
    public @Nullable State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        this.state = state;
        if (this.state.baseUrl == null || this.state.baseUrl.isBlank()) {
            this.state.baseUrl = DEFAULT_BASE_URL;
        }
        if (this.state.model == null || this.state.model.isBlank()) {
            this.state.model = DEFAULT_MODEL;
        }
        if (this.state.maxCodeChars <= 0) {
            this.state.maxCodeChars = 30000;
        }
        if (this.state.systemPrompt == null || this.state.systemPrompt.isBlank()
                || LEGACY_SYSTEM_PROMPT.equals(this.state.systemPrompt.trim())) {
            this.state.systemPrompt = DEFAULT_SYSTEM_PROMPT;
        }
    }

    public boolean isConfigured() {
        return state.apiKey != null && !state.apiKey.isBlank();
    }
}

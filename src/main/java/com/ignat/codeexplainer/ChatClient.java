package com.ignat.codeexplainer;

import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Минимальный клиент OpenAI-совместимого Chat Completions API
 * со стримингом ответа через SSE. Без внешних зависимостей.
 */
public final class ChatClient {

    public interface Listener {
        /** Кусок обычного ответа. */
        void onDelta(@NotNull String text);

        /** Кусок рассуждений модели (reasoning_content), если модель их отдаёт. */
        default void onReasoning(@NotNull String text) {
        }

        /** Служебный статус (например, «повторяю запрос»). */
        default void onStatus(@NotNull String text) {
        }

        void onDone();

        void onError(@NotNull String message);
    }

    public static final class Message {
        public final String role;
        public final String content;

        public Message(@NotNull String role, @NotNull String content) {
            this.role = role;
            this.content = content;
        }
    }

    public interface Handle {
        void cancel();
    }

    private static final int MAX_ATTEMPTS = 5;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** Отдельный клиент для проверки подключения: короткие таймауты, чтобы UI не «зависал». */
    private static final HttpClient CHECK_HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private ChatClient() {
    }

    public static @NotNull Handle stream(@NotNull ExplainerSettings.State settings,
                                         @NotNull List<Message> messages,
                                         @NotNull Listener listener) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        @SuppressWarnings("unchecked") Stream<String>[] active = new Stream[1];

        Thread thread = new Thread(() -> run(settings, messages, listener, cancelled, active), "AICodeExplainer-Request");
        thread.setDaemon(true);
        thread.start();

        return () -> {
            cancelled.set(true);
            Stream<String> s = active[0];
            if (s != null) {
                try {
                    s.close();
                } catch (Exception ignored) {
                }
            }
        };
    }

    private static void run(ExplainerSettings.State settings,
                            List<Message> messages,
                            Listener listener,
                            AtomicBoolean cancelled,
                            Stream<String>[] active) {
        if (settings.apiKey == null || settings.apiKey.isBlank()) {
            listener.onError("API-ключ не задан. Откройте Settings → Tools → AI Code Explainer.");
            return;
        }
        List<String> models = buildModelChain(settings);
        try {
            String url = chatCompletionsUrl(settings.baseUrl);

            HttpResponse<Stream<String>> response = null;
            String lastDetail = "";
            int lastCode = 0;

            outer:
            for (int mi = 0; mi < models.size(); mi++) {
                String model = models.get(mi);

                for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                    if (cancelled.get()) {
                        return;
                    }
                    HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofMinutes(10))
                            .header("Authorization", "Bearer " + settings.apiKey.trim())
                            .header("Content-Type", "application/json; charset=utf-8")
                            .header("Accept", "text/event-stream")
                            .header("User-Agent", "AICodeExplainer/1.1.1 (JetBrains plugin)")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    buildRequestBody(model, messages, settings.temperature10),
                                    StandardCharsets.UTF_8))
                            .build();

                    try {
                        response = HTTP.send(request, HttpResponse.BodyHandlers.ofLines());
                    } catch (java.io.IOException networkError) {
                        if (cancelled.get()) {
                            return;
                        }
                        if (attempt < MAX_ATTEMPTS) {
                            listener.onStatus("Сеть недоступна (" + shortReason(networkError)
                                    + "), повтор " + attempt + " из " + (MAX_ATTEMPTS - 1) + "…");
                            if (!pause(attempt, cancelled)) {
                                return;
                            }
                            continue;
                        }
                        if (mi < models.size() - 1) {
                            listener.onStatus("Сеть недоступна, пробую «" + shortModel(models.get(mi + 1)) + "»…");
                            break;
                        }
                        listener.onError("Нет связи с API: " + shortReason(networkError));
                        return;
                    }

                    if (response.statusCode() == 200) {
                        break outer;
                    }

                    lastCode = response.statusCode();
                    lastDetail = readAll(response.body());

                    if (!isRetryable(lastCode)) {
                        listener.onError(describeHttpError(lastCode, lastDetail));
                        return;
                    }
                    if (attempt < MAX_ATTEMPTS) {
                        listener.onStatus("Модель занята (HTTP " + lastCode + "). Повтор "
                                + attempt + " из " + (MAX_ATTEMPTS - 1) + "…");
                        if (!pause(attempt, cancelled)) {
                            return;
                        }
                        continue;
                    }
                    if (mi < models.size() - 1) {
                        listener.onStatus("«" + shortModel(model) + "» недоступна, пробую «"
                                + shortModel(models.get(mi + 1)) + "»…");
                        break;
                    }
                    listener.onError(describeHttpError(lastCode, lastDetail));
                    return;
                }
            }

            if (response == null) {
                listener.onError(describeHttpError(lastCode, lastDetail));
                return;
            }

            boolean gotContent = false;
            try (Stream<String> lines = response.body()) {
                active[0] = lines;
                Iterator<String> it = lines.iterator();
                while (it.hasNext()) {
                    if (cancelled.get()) {
                        return;
                    }
                    String line = it.next();
                    if (line == null) {
                        continue;
                    }
                    if (!line.startsWith("data:")) {
                        continue; // комментарии/пустые строки SSE
                    }
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty()) {
                        continue;
                    }
                    if ("[DONE]".equals(payload)) {
                        break;
                    }

                    String delta = sliceObject(payload, "delta");
                    if (delta != null) {
                        String reasoning = extractString(delta, "reasoning_content");
                        if (reasoning != null && !reasoning.isEmpty()) {
                            listener.onReasoning(reasoning);
                        }
                        String content = extractString(delta, "content");
                        if (content != null && !content.isEmpty()) {
                            gotContent = true;
                            listener.onDelta(content);
                        }
                        continue;
                    }

                    // на случай нестримингового ответа
                    String message = sliceObject(payload, "message");
                    if (message != null) {
                        String content = extractString(message, "content");
                        if (content != null && !content.isEmpty()) {
                            gotContent = true;
                            listener.onDelta(content);
                        }
                    }

                    String error = sliceObject(payload, "error");
                    if (error != null) {
                        String msg = extractString(error, "message");
                        listener.onError(msg != null ? msg : "Неизвестная ошибка API");
                        return;
                    }
                }
            }

            if (cancelled.get()) {
                return;
            }
            if (!gotContent) {
                listener.onError("Модель ничего не вернула (пустой ответ).");
                return;
            }
            listener.onDone();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            if (!cancelled.get()) {
                listener.onError(shortReason(e));
            }
        }
    }

    /** Сколько секунд ждём ответ модели при проверке (бесплатные модели бывают медленными). */
    public static final int CHECK_TIMEOUT_SECONDS = 30;

    /**
     * Проверка работоспособности: отправляем модели крошечный настоящий запрос
     * (тот же {@code /chat/completions}, что и в работе) и смотрим, ответила ли она.
     * Так проверяются сразу ключ, Base URL и имя модели. Возвращает текст для пользователя;
     * успешный результат начинается с «OK».
     */
    public static @NotNull String checkConnection(@NotNull ExplainerSettings.State settings) {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "AICodeExplainer-Check");
            t.setDaemon(true);
            return t;
        });
        try {
            java.util.concurrent.Future<String> future = pool.submit(() -> checkConnectionOnce(settings));
            try {
                return future.get(CHECK_TIMEOUT_SECONDS + 5L, java.util.concurrent.TimeUnit.SECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                future.cancel(true);
                return "Сервер не ответил за " + CHECK_TIMEOUT_SECONDS
                        + " секунд. Проверьте Base URL, интернет и не перегружена ли модель.";
            } catch (java.util.concurrent.ExecutionException e) {
                return "Не удалось подключиться: " + shortReason(e.getCause() == null ? e : e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "Проверка отменена.";
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static String checkConnectionOnce(ExplainerSettings.State settings) {
        if (settings.apiKey == null || settings.apiKey.isBlank()) {
            return "Сначала введите API-ключ.";
        }
        String model = buildModelChain(settings).get(0);
        try {
            long started = System.currentTimeMillis();
            HttpResponse<String> response = sendCheck(settings, model, "max_tokens");
            // Некоторые модели (например, o-серии) не принимают max_tokens — пробуем новое имя параметра.
            if (response.statusCode() == 400 && response.body() != null
                    && response.body().contains("max_tokens")) {
                response = sendCheck(settings, model, "max_completion_tokens");
            }
            long ms = System.currentTimeMillis() - started;
            int code = response.statusCode();
            String body = response.body() == null ? "" : response.body();

            if (code == 200) {
                String error = sliceObject(body, "error");
                if (error != null && !body.contains("\"choices\"")) {
                    String msg = extractString(error, "message");
                    return "Сервер ответил ошибкой: " + (msg == null ? "неизвестная ошибка API" : msg);
                }
                if (!body.contains("\"choices\"")) {
                    return "Сервер ответил, но это не похоже на OpenAI-совместимый API. "
                            + "Проверьте Base URL (обычно он заканчивается на /v1).";
                }
                String message = sliceObject(body, "message");
                String content = message == null ? null : extractString(message, "content");
                StringBuilder sb = new StringBuilder("OK — модель «").append(model).append("» отвечает (")
                        .append(String.format(java.util.Locale.ROOT, "%.1f", ms / 1000.0)).append(" с)");
                if (content != null && !content.isBlank()) {
                    String c = content.strip().replaceAll("\\s+", " ");
                    sb.append(". Ответ: ").append(c.length() > 40 ? c.substring(0, 40) + "…" : c);
                }
                return sb.toString();
            }
            return describeHttpError(code, body);
        } catch (java.net.http.HttpTimeoutException e) {
            return "Сервер не ответил за " + CHECK_TIMEOUT_SECONDS
                    + " секунд. Проверьте Base URL, интернет и не перегружена ли модель.";
        } catch (IllegalArgumentException e) {
            return "Некорректный Base URL. Пример: https://api.openai.com/v1";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "Проверка отменена.";
        } catch (Exception e) {
            return "Не удалось подключиться: " + shortReason(e);
        }
    }

    private static HttpResponse<String> sendCheck(ExplainerSettings.State settings, String model, String limitParam)
            throws java.io.IOException, InterruptedException {
        String body = "{\"model\":" + quote(model)
                + ",\"stream\":false"
                + ",\"" + limitParam + "\":16"
                + ",\"messages\":[{\"role\":\"user\",\"content\":\"Ответь одним словом: ok\"}]}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(chatCompletionsUrl(settings.baseUrl)))
                .timeout(Duration.ofSeconds(CHECK_TIMEOUT_SECONDS))
                .header("Authorization", "Bearer " + settings.apiKey.trim())
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .header("User-Agent", "AICodeExplainer/1.1.1 (JetBrains plugin)")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return CHECK_HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- HTTP helpers

    private static String base(String baseUrl) {
        String b = baseUrl == null || baseUrl.isBlank() ? ExplainerSettings.DEFAULT_BASE_URL : baseUrl.trim();
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        return b;
    }

    private static String chatCompletionsUrl(String baseUrl) {
        String b = base(baseUrl);
        if (b.endsWith("/chat/completions")) {
            return b;
        }
        return b + "/chat/completions";
    }

    private static String buildRequestBody(String model, List<Message> messages, int temperature10) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("{\"model\":").append(quote(model == null || model.isBlank()
                ? ExplainerSettings.DEFAULT_MODEL : model));
        sb.append(",\"stream\":true");
        double temperature = Math.max(0, Math.min(10, temperature10)) / 10.0;
        sb.append(",\"temperature\":").append(temperature);
        sb.append(",\"messages\":[");
        for (int i = 0; i < messages.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            Message m = messages.get(i);
            sb.append("{\"role\":").append(quote(m.role))
                    .append(",\"content\":").append(quote(m.content)).append('}');
        }
        sb.append("]}");
        return sb.toString();
    }

    private static boolean isRetryable(int code) {
        return code == 429 || code == 500 || code == 502 || code == 503 || code == 504;
    }

    /** Основная модель + список запасных из настроек. */
    private static List<String> buildModelChain(ExplainerSettings.State settings) {
        List<String> models = new ArrayList<>();
        String primary = settings.model == null || settings.model.isBlank()
                ? ExplainerSettings.DEFAULT_MODEL : settings.model.trim();
        models.add(primary);
        if (settings.fallbackModels != null) {
            for (String part : settings.fallbackModels.split("[,;\\n]")) {
                String model = part.trim();
                if (!model.isEmpty() && !models.contains(model)) {
                    models.add(model);
                }
            }
        }
        return models;
    }

    private static String shortModel(String model) {
        if (model == null) {
            return "";
        }
        int slash = model.lastIndexOf('/');
        return slash >= 0 ? model.substring(slash + 1) : model;
    }

    /** Пауза между попытками; false — запрос отменили. */
    private static boolean pause(int attempt, AtomicBoolean cancelled) {
        long delay = switch (attempt) {
            case 1 -> 2000L;
            case 2 -> 4000L;
            case 3 -> 7000L;
            default -> 11000L;
        };
        delay += (long) (Math.random() * 800);
        long end = System.currentTimeMillis() + delay;
        while (System.currentTimeMillis() < end) {
            if (cancelled.get()) {
                return false;
            }
            try {
                Thread.sleep(Math.max(1, Math.min(250, end - System.currentTimeMillis())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    private static String describeHttpError(int code, String body) {
        String apiMessage = null;
        String err = sliceObject(body, "error");
        if (err != null) {
            apiMessage = extractString(err, "message");
        }
        if (apiMessage == null) {
            apiMessage = extractString(body, "message");
        }

        String hint;
        switch (code) {
            case 401 -> hint = "Ключ не принят (401). Проверьте API-ключ в настройках "
                    + "и ограничения ключа (например, IP-whitelist) в личном кабинете провайдера.";
            case 403 -> hint = "Доступ запрещён (403). Возможно, закончилась квота или ключ ограничен.";
            case 404 -> hint = "Не найдено (404). Проверьте Base URL (обычно он заканчивается на /v1) "
                    + "и имя модели — возможно, такой модели нет у вашего ключа.";
            case 400 -> hint = "Запрос отклонён (400). Чаще всего это неверное имя модели.";
            case 429 -> hint = "Слишком много запросов (429). Подождите немного и повторите.";
            case 500, 502, 503, 504 -> hint = "Сервер модели временно недоступен (HTTP " + code + "). "
                    + "Бесплатная модель иногда перегружена — повторите через минуту "
                    + "или выберите другую модель в настройках.";
            default -> hint = "Ошибка API (HTTP " + code + ").";
        }
        if (apiMessage != null && !apiMessage.isBlank()) {
            hint += " Ответ сервера: " + apiMessage;
        }
        return hint;
    }

    private static String readAll(Stream<String> lines) {
        StringBuilder sb = new StringBuilder();
        try (Stream<String> s = lines) {
            s.limit(50).forEach(l -> sb.append(l).append('\n'));
        } catch (Exception ignored) {
        }
        return sb.toString();
    }

    private static String shortReason(Throwable e) {
        String msg = e.getMessage();
        String type = e.getClass().getSimpleName();
        if (msg == null || msg.isBlank()) {
            return type;
        }
        return type + ": " + msg;
    }

    // ---------------------------------------------------------------- tiny JSON utils

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    /** Возвращает подстроку значения-объекта для ключа: `"key":{ ... }`. */
    static String sliceObject(String json, String key) {
        if (json == null) {
            return null;
        }
        int keyIdx = json.indexOf("\"" + key + "\"");
        if (keyIdx < 0) {
            return null;
        }
        int start = json.indexOf('{', keyIdx + key.length() + 2);
        if (start < 0) {
            return null;
        }
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return json.substring(start, i + 1);
                }
            }
        }
        return null;
    }

    /** Достаёт строковое значение ключа из JSON и раскодирует escape-последовательности. */
    static String extractString(String json, String key) {
        if (json == null) {
            return null;
        }
        int keyIdx = json.indexOf("\"" + key + "\"");
        if (keyIdx < 0) {
            return null;
        }
        int colon = json.indexOf(':', keyIdx + key.length() + 2);
        if (colon < 0) {
            return null;
        }
        int q = colon + 1;
        while (q < json.length() && Character.isWhitespace(json.charAt(q))) {
            q++;
        }
        if (q >= json.length() || json.charAt(q) != '"') {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int p = q + 1; p < json.length(); p++) {
            char c = json.charAt(p);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\' && p + 1 < json.length()) {
                p++;
                char e = json.charAt(p);
                switch (e) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'u' -> {
                        if (p + 4 < json.length()) {
                            try {
                                sb.append((char) Integer.parseInt(json.substring(p + 1, p + 5), 16));
                                p += 4;
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                    default -> sb.append(e);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

}

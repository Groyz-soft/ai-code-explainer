package com.ignat.codeexplainer;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Фрагмент кода, который отправляем модели.
 */
public final class CodeContext {
    public final String fileName;
    public final String language;
    public final String code;
    public final String range;

    public CodeContext(@NotNull String fileName, @NotNull String language, @NotNull String code, @NotNull String range) {
        this.fileName = fileName;
        this.language = language;
        this.code = code;
        this.range = range;
    }

    public String fenceLanguage() {
        String l = language == null ? "" : language.toLowerCase(Locale.ROOT);
        if (l.contains("python")) {
            return "python";
        }
        if (l.contains("javascript") || l.contains("ecmascript")) {
            return "javascript";
        }
        if (l.contains("typescript")) {
            return "typescript";
        }
        if (l.contains("java")) {
            return "java";
        }
        if (l.contains("kotlin")) {
            return "kotlin";
        }
        if (l.contains("html")) {
            return "html";
        }
        if (l.contains("css")) {
            return "css";
        }
        if (l.contains("sql")) {
            return "sql";
        }
        if (l.contains("json")) {
            return "json";
        }
        if (l.contains("bash") || l.contains("shell")) {
            return "bash";
        }
        if (l.contains("c++") || l.contains("cpp")) {
            return "cpp";
        }
        if (l.contains("c#") || l.contains("csharp")) {
            return "csharp";
        }
        if (l.contains("c")) {
            return "c";
        }
        if (l.contains("go")) {
            return "go";
        }
        if (l.contains("rust")) {
            return "rust";
        }
        if (l.contains("php")) {
            return "php";
        }
        if (l.contains("ruby")) {
            return "ruby";
        }
        return "";
    }

    public String header() {
        StringBuilder sb = new StringBuilder();
        sb.append("Файл: ").append(fileName == null || fileName.isBlank() ? "(без имени)" : fileName);
        if (range != null && !range.isBlank()) {
            sb.append(", ").append(range);
        }
        if (language != null && !language.isBlank()) {
            sb.append(", язык: ").append(language);
        }
        return sb.toString();
    }
}

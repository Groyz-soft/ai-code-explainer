package com.ignat.codeexplainer;

import org.jetbrains.annotations.NotNull;

import javax.swing.UIManager;
import java.awt.Color;

/**
 * Очень простой конвертер Markdown в HTML, который понимает JEditorPane.
 * Поддерживает: заголовки, списки, блоки кода, **жирный**, `код`, цитаты, hr.
 */
public final class HtmlRenderer {

    public static final class Palette {
        public final String text;
        public final String muted;
        public final String codeBg;
        public final String codeText;
        public final String accent;
        public final String surface;
        public final String danger;

        Palette(String text, String muted, String codeBg, String codeText, String accent, String surface, String danger) {
            this.text = text;
            this.muted = muted;
            this.codeBg = codeBg;
            this.codeText = codeText;
            this.accent = accent;
            this.surface = surface;
            this.danger = danger;
        }
    }

    private static Palette palette;

    private HtmlRenderer() {
    }

    public static @NotNull Palette palette() {
        if (palette != null) {
            return palette;
        }
        Color bg = firstColor(Color.WHITE, "TextPane.background", "Panel.background", "Editor.background");
        boolean dark = luminance(bg) < 0.5;
        palette = dark
                ? new Palette("#D7DBE0", "#8B949E", "#24292F", "#E6EDF3", "#6CB6FF", "#1E1F22", "#FF7B72")
                : new Palette("#1F2328", "#6A737D", "#F3F4F6", "#24292F", "#0969DA", "#FFFFFF", "#C62828");
        return palette;
    }

    public static void reset() {
        palette = null;
    }

    public static @NotNull String wrap(@NotNull String body) {
        Palette p = palette();
        return "<html><head><style type=\"text/css\">"
                + "body { font-family: 'Segoe UI', 'Inter', sans-serif; color: " + p.text + "; }"
                + "</style></head><body style=\"background-color:" + p.surface + ";\">"
                + body
                + "</body></html>";
    }

    public static @NotNull String emptyState() {
        Palette p = palette();
        return wrap("<div style=\"color:" + p.muted + ";\">"
                + "<div style=\"font-size:15px;margin-bottom:8px;\"><b>AI Code Explainer</b></div>"
                + "<div>1. Выделите код в редакторе.</div>"
                + "<div>2. Правый клик → <b>AI Code Explainer</b> → <b>Объяснить код</b> (или Ctrl+Alt+E).</div>"
                + "<div>3. Или напишите вопрос в поле внизу.</div>"
                + "</div>");
    }

    public static @NotNull String render(@NotNull String markdown) {
        return wrap(renderBody(markdown));
    }

    public static @NotNull String renderBody(@NotNull String markdown) {
        Palette p = palette();
        StringBuilder out = new StringBuilder(markdown.length() + 256);
        String[] lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);

        boolean inCode = false;
        boolean inList = false;
        StringBuilder code = new StringBuilder();

        for (String raw : lines) {
            String line = raw.stripTrailing();

            if (line.stripLeading().startsWith("```")) {
                if (inCode) {
                    out.append(codeBlock(code.toString(), p));
                    code.setLength(0);
                    inCode = false;
                } else {
                    if (inList) {
                        out.append("</ul>");
                        inList = false;
                    }
                    inCode = true;
                }
                continue;
            }
            if (inCode) {
                code.append(line).append('\n');
                continue;
            }

            String trimmed = line.strip();

            if (trimmed.isEmpty()) {
                if (inList) {
                    out.append("</ul>");
                    inList = false;
                }
                continue;
            }

            if (trimmed.matches("^([-*+])\\s+.*")) {
                if (!inList) {
                    out.append("<ul style=\"margin-top:2px;\">");
                    inList = true;
                }
                out.append("<li>").append(inline(trimmed.substring(1).strip(), p)).append("</li>");
                continue;
            }
            if (trimmed.matches("^\\d+[.)]\\s+.*")) {
                if (!inList) {
                    out.append("<ul style=\"margin-top:2px;\">");
                    inList = true;
                }
                String text = trimmed.replaceFirst("^\\d+[.)]\\s+", "");
                out.append("<li>").append(inline(text, p)).append("</li>");
                continue;
            }
            if (inList) {
                out.append("</ul>");
                inList = false;
            }

            if (trimmed.matches("^#{1,6}\\s+.*")) {
                int hashes = 0;
                while (hashes < trimmed.length() && trimmed.charAt(hashes) == '#') {
                    hashes++;
                }
                String text = trimmed.substring(hashes).strip();
                int size = hashes <= 2 ? 15 : 13;
                out.append("<div style=\"font-size:").append(size)
                        .append("px;font-weight:bold;margin-top:10px;margin-bottom:3px;\">")
                        .append(inline(text, p)).append("</div>");
                continue;
            }

            if (trimmed.matches("^(-{3,}|\\*{3,}|_{3,})$")) {
                out.append("<hr>");
                continue;
            }

            if (trimmed.startsWith(">")) {
                out.append("<div style=\"color:").append(p.muted)
                        .append(";margin:4px 0 4px 8px;\">")
                        .append(inline(trimmed.replaceFirst("^>\\s?", ""), p)).append("</div>");
                continue;
            }

            out.append("<div style=\"margin:3px 0;\">").append(inline(trimmed, p)).append("</div>");
        }

        if (inCode) {
            out.append(codeBlock(code.toString(), p));
        }
        if (inList) {
            out.append("</ul>");
        }
        return out.toString();
    }

    private static String codeBlock(String text, Palette p) {
        return "<pre style=\"background-color:" + p.codeBg + ";color:" + p.codeText
                + ";margin:6px 0;padding:6px;\"><font face=\"Consolas, Courier New, monospace\" size=\"3\">"
                + escape(text.stripTrailing())
                + "</font></pre>";
    }

    /** Инлайн-разметка: код в бэктиках, **жирный**, *курсив* и [ссылка](url). */
    private static String inline(String text, Palette p) {
        StringBuilder out = new StringBuilder(text.length() + 32);
        String[] parts = text.split("`", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i % 2 == 1) {
                out.append("<font face=\"Consolas, Courier New, monospace\" color=\"").append(p.codeText)
                        .append("\" style=\"background-color:").append(p.codeBg).append(";\">")
                        .append(escape(parts[i])).append("</font>");
            } else {
                out.append(inlinePlain(escape(parts[i]), p));
            }
        }
        return out.toString();
    }

    private static String inlinePlain(String escaped, Palette p) {
        String s = escaped;
        // [текст](url) -> текст (url)
        s = s.replaceAll("\\[([^\\]]+)]\\(([^)]+)\\)", "$1 <font color=\"" + p.muted + "\">($2)</font>");
        // **жирный**
        s = s.replaceAll("\\*\\*([^*]+)\\*\\*", "<b>$1</b>");
        // *курсив* — только если вокруг пробелы/границы, чтобы не портить код
        s = s.replaceAll("(?<![\\w*])\\*([^*\\s][^*]*)\\*(?![\\w*])", "<i>$1</i>");
        // __жирный__
        s = s.replaceAll("__([^_]+)__", "<b>$1</b>");
        return s;
    }

    public static @NotNull String escape(@NotNull String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '&' -> sb.append("&amp;");
                case '"' -> sb.append("&quot;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static Color firstColor(Color fallback, String... keys) {
        for (String key : keys) {
            Color c = UIManager.getColor(key);
            if (c != null) {
                return c;
            }
        }
        return fallback;
    }

    private static double luminance(Color c) {
        return (0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue()) / 255.0;
    }
}

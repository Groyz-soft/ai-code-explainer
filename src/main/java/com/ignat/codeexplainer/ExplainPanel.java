package com.ignat.codeexplainer;

import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Панель AI Code Explainer: объяснения, чат, стриминг.
 */
public final class ExplainPanel extends JPanel {

    private enum Kind {USER, ASSISTANT, REASONING, ERROR}

    private static final class Entry {
        final Kind kind;
        String text;
        boolean streaming;

        Entry(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }
    }

    private static final String DEFAULT_EXPLAIN_PROMPT =
            "Объясни это новичку.\n"
                    + "Сначала в 1–2 предложениях скажи, что делает код.\n"
                    + "Потом коротко разбери, как он работает (по шагам или по блокам).\n"
                    + "Если в коде есть ошибка — покажи, где она, почему возникает и как исправить. "
                    + "Если ошибок нет — ничего про них не пиши.\n"
                    + "Если это не код, а текст ошибки — объясни, что она значит, почему появилась и что делать.\n"
                    + "Больше ничего не добавляй.";

    /** Напоминание для уточняющих вопросов: модели в диалоге быстро «разгоняются» и начинают писать лишнее. */
    private static final String FOLLOW_UP_HINT =
            "\n\n(Ответь коротко, простыми словами, только по вопросу, без лишних советов.)";

    private final Project project;
    private final JEditorPane output;
    private final JTextField input;
    private final JLabel status;
    private final JButton explainButton;
    private final JButton sendButton;
    private final JButton stopButton;
    private final JButton retryButton;

    private final List<Entry> entries = new ArrayList<>();
    private final List<ChatClient.Message> conversation = new ArrayList<>();
    private final Queue<String> incoming = new ConcurrentLinkedQueue<>();
    private final Queue<String> incomingReasoning = new ConcurrentLinkedQueue<>();
    private final Timer pump = new Timer(90, e -> pumpNow());

    private Entry assistantEntry;
    private Entry reasoningEntry;
    private List<ChatClient.Message> lastRequest;
    private volatile ChatClient.Handle activeRequest;
    private CodeContext lastContext;
    private boolean finishing;
    private boolean busy;

    public ExplainPanel(@NotNull Project project) {
        super(new BorderLayout(0, 4));
        this.project = project;
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        output = new JEditorPane();
        output.setContentType("text/html");
        output.setEditable(false);
        output.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        output.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        output.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        output.setText(HtmlRenderer.emptyState());

        JScrollPane scroll = new JScrollPane(output);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.setBorder(BorderFactory.createEmptyBorder());

        explainButton = new JButton("Объяснить код");
        explainButton.setToolTipText("Объяснить выделенный код (или весь файл), если ничего не выделено");
        explainButton.addActionListener(e -> explainSelection());

        stopButton = new JButton("Стоп");
        stopButton.setEnabled(false);
        stopButton.addActionListener(e -> stop());

        retryButton = new JButton("Повторить");
        retryButton.setEnabled(false);
        retryButton.setToolTipText("Отправить последний запрос ещё раз");
        retryButton.addActionListener(e -> retry());

        JButton clearButton = new JButton("Очистить");
        clearButton.addActionListener(e -> clearAll());

        JButton copyButton = new JButton("Копировать");
        copyButton.addActionListener(e -> copyLast());

        JButton settingsButton = new JButton("Настройки");
        settingsButton.addActionListener(e -> openSettings());

        JPanel firstRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        firstRow.setOpaque(false);
        firstRow.add(explainButton);
        firstRow.add(stopButton);
        firstRow.add(retryButton);

        JPanel secondRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        secondRow.setOpaque(false);
        secondRow.add(copyButton);
        secondRow.add(clearButton);
        secondRow.add(settingsButton);

        JPanel toolbar = new JPanel();
        toolbar.setLayout(new javax.swing.BoxLayout(toolbar, javax.swing.BoxLayout.Y_AXIS));
        toolbar.setOpaque(false);
        toolbar.add(firstRow);
        toolbar.add(secondRow);

        status = new JLabel(" ");
        status.setFont(status.getFont().deriveFont(Font.PLAIN, 11f));
        status.setBorder(BorderFactory.createEmptyBorder(6, 6, 0, 0));

        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(toolbar, BorderLayout.NORTH);
        north.add(status, BorderLayout.SOUTH);

        input = new JTextField();
        input.setToolTipText("Вопрос по коду. Enter — отправить");
        input.addActionListener(e -> sendQuestion());

        sendButton = new JButton("Отправить");
        sendButton.addActionListener(e -> sendQuestion());

        JPanel inputRow = new JPanel(new BorderLayout(6, 0));
        inputRow.setOpaque(false);
        inputRow.add(input, BorderLayout.CENTER);
        inputRow.add(sendButton, BorderLayout.EAST);

        JLabel hint = new JLabel("Уточняющий вопрос по коду — Enter, чтобы отправить");
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 11f));
        hint.setBorder(BorderFactory.createEmptyBorder(0, 2, 2, 0));

        JPanel south = new JPanel(new BorderLayout(0, 2));
        south.setOpaque(false);
        south.add(hint, BorderLayout.NORTH);
        south.add(inputRow, BorderLayout.CENTER);

        add(north, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);

        setPreferredSize(new Dimension(520, 400));
    }

    // ------------------------------------------------------------------ public API

    public void explain(@Nullable CodeContext context, @Nullable String extraInstruction) {
        ExplainerSettings settings = ExplainerSettings.getInstance();
        if (!settings.isConfigured()) {
            showError("API-ключ не задан. Откройте Настройки и вставьте API-ключ.");
            openSettings();
            return;
        }
        if (context != null) {
            lastContext = context;
        }
        if (lastContext == null) {
            showError("Не удалось получить код. Откройте файл в редакторе и выделите фрагмент.");
            return;
        }
        if (busy) {
            stop();
        }

        conversation.clear();
        entries.clear();
        assistantEntry = null;
        reasoningEntry = null;

        conversation.add(new ChatClient.Message("system", settings.getState().systemPrompt));
        conversation.add(new ChatClient.Message("user", explainPrompt(lastContext, extraInstruction)));

        String header = lastContext.header();
        if (extraInstruction != null && !extraInstruction.isBlank()) {
            header += "\n" + extraInstruction.strip();
        }
        entries.add(new Entry(Kind.USER, header));
        addAssistantPlaceholder();

        render();
        send();
    }

    public void ask(@NotNull String question) {
        if (question.isBlank()) {
            return;
        }
        ExplainerSettings settings = ExplainerSettings.getInstance();
        if (!settings.isConfigured()) {
            showError("API-ключ не задан. Откройте Настройки и вставьте API-ключ.");
            openSettings();
            return;
        }
        if (busy) {
            return;
        }

        if (conversation.isEmpty()) {
            if (lastContext == null) {
                showError("Сначала выделите код в редакторе и нажмите «Объяснить выделенное».");
                return;
            }
            conversation.add(new ChatClient.Message("system", settings.getState().systemPrompt));
            conversation.add(new ChatClient.Message("user", explainPrompt(lastContext, null)));
            entries.add(new Entry(Kind.USER, lastContext.header()));
        }

        conversation.add(new ChatClient.Message("user", question.strip() + FOLLOW_UP_HINT));
        entries.add(new Entry(Kind.USER, question.strip()));
        assistantEntry = null;
        reasoningEntry = null;
        addAssistantPlaceholder();

        render();
        send();
    }

    public void focusInput() {
        input.requestFocusInWindow();
    }

    public void clearAll() {
        if (busy) {
            stop();
        }
        conversation.clear();
        entries.clear();
        assistantEntry = null;
        reasoningEntry = null;
        lastContext = null;
        lastRequest = null;
        status.setText(" ");
        render();
    }

    // ------------------------------------------------------------------ sending

    private void explainSelection() {
        CodeContext context = EditorContext.capture(project);
        if (context == null) {
            showError("Откройте файл в редакторе (и при желании выделите фрагмент кода).");
            return;
        }
        explain(context, null);
    }

    private void sendQuestion() {
        String text = input.getText();
        if (text == null || text.isBlank()) {
            return;
        }
        input.setText("");
        ask(text);
    }

    private void send() {
        sendMessages(new ArrayList<>(conversation));
    }

    private void sendMessages(List<ChatClient.Message> messages) {
        ExplainerSettings settings = ExplainerSettings.getInstance();
        ExplainerSettings.State state = settings.getState();

        lastRequest = new ArrayList<>(messages);
        finishing = false;
        incoming.clear();
        incomingReasoning.clear();
        setBusy(true);
        status.setText("Запрос к " + state.model + "…");

        activeRequest = ChatClient.stream(state, messages, new ChatClient.Listener() {
            @Override
            public void onDelta(@NotNull String text) {
                incoming.add(text);
            }

            @Override
            public void onReasoning(@NotNull String text) {
                incomingReasoning.add(text);
            }

            @Override
            public void onStatus(@NotNull String text) {
                SwingUtilities.invokeLater(() -> status.setText(text));
            }

            @Override
            public void onDone() {
                SwingUtilities.invokeLater(() -> finish(false, null));
            }

            @Override
            public void onError(@NotNull String message) {
                SwingUtilities.invokeLater(() -> finish(false, message));
            }
        });
        pump.start();
    }

    private void pumpNow() {
        boolean changed = false;

        String chunk;
        while ((chunk = incoming.poll()) != null) {
            if (assistantEntry == null) {
                addAssistantPlaceholder();
            }
            assistantEntry.text = assistantEntry.text + chunk;
            changed = true;
        }
        while ((chunk = incomingReasoning.poll()) != null) {
            if (reasoningEntry == null) {
                reasoningEntry = new Entry(Kind.REASONING, "");
                int index = assistantEntry == null ? entries.size() : entries.indexOf(assistantEntry);
                entries.add(Math.max(0, index), reasoningEntry);
            }
            reasoningEntry.text = reasoningEntry.text + chunk;
            if (reasoningEntry.text.length() > 20000) {
                reasoningEntry.text = reasoningEntry.text.substring(reasoningEntry.text.length() - 20000);
            }
            changed = true;
        }
        if (changed) {
            render();
        }
    }

    private void finish(boolean cancelled, @Nullable String error) {
        if (finishing) {
            return;
        }
        finishing = true;
        pump.stop();
        pumpNow();

        if (assistantEntry != null) {
            assistantEntry.streaming = false;
        }
        if (reasoningEntry != null) {
            reasoningEntry.streaming = false;
        }

        String text = assistantEntry == null ? "" : assistantEntry.text;
        ExplainerSettings.State state = ExplainerSettings.getInstance().getState();

        if (cancelled) {
            if (text.isBlank() && assistantEntry != null) {
                assistantEntry.text = "(остановлено)";
            }
            if (!text.isBlank()) {
                conversation.add(new ChatClient.Message("assistant", text));
            }
            status.setText("Остановлено");
        } else if (error != null) {
            entries.add(new Entry(Kind.ERROR, error));
            if (!text.isBlank()) {
                conversation.add(new ChatClient.Message("assistant", text));
            }
            status.setText("Ошибка запроса");
        } else {
            conversation.add(new ChatClient.Message("assistant", text));
            status.setText("Готово · " + state.model + " · " + text.length() + " симв.");
        }

        activeRequest = null;
        setBusy(false);
        render();
    }

    private void stop() {
        ChatClient.Handle handle = activeRequest;
        if (handle != null) {
            handle.cancel();
        }
        activeRequest = null;
        finish(true, null);
    }

    private void setBusy(boolean value) {
        busy = value;
        explainButton.setEnabled(!value);
        sendButton.setEnabled(!value);
        input.setEnabled(!value);
        stopButton.setEnabled(value);
        retryButton.setEnabled(!value && lastRequest != null);
    }

    private void retry() {
        if (busy || lastRequest == null) {
            return;
        }
        entries.removeIf(entry -> entry.kind == Kind.ERROR);
        if (assistantEntry != null && assistantEntry.text.isBlank()) {
            entries.remove(assistantEntry);
        }
        assistantEntry = null;
        reasoningEntry = null;
        addAssistantPlaceholder();
        render();
        sendMessages(lastRequest);
    }

    // ------------------------------------------------------------------ rendering

    private void addAssistantPlaceholder() {
        assistantEntry = new Entry(Kind.ASSISTANT, "");
        assistantEntry.streaming = true;
        entries.add(assistantEntry);
    }

    private void render() {
        if (entries.isEmpty()) {
            output.setText(HtmlRenderer.emptyState());
            return;
        }
        HtmlRenderer.Palette p = HtmlRenderer.palette();
        StringBuilder body = new StringBuilder();

        for (Entry entry : entries) {
            switch (entry.kind) {
                case USER -> body.append("<div style=\"margin-top:12px;\"><font color=\"").append(p.accent)
                        .append("\"><b>Вы</b></font></div>")
                        .append("<div style=\"color:").append(p.muted).append(";\">")
                        .append(HtmlRenderer.escape(entry.text).replace("\n", "<br>"))
                        .append("</div>");
                case ASSISTANT -> {
                    body.append("<div style=\"margin-top:12px;\"><b>ИИ</b></div>");
                    body.append(HtmlRenderer.renderBody(entry.text));
                    if (entry.streaming) {
                        body.append("<div style=\"color:").append(p.accent).append(";\">▍</div>");
                    }
                }
                case REASONING -> {
                    String text = entry.text;
                    if (text.length() > 1600) {
                        text = "…" + text.substring(text.length() - 1600);
                    }
                    body.append("<div style=\"margin-top:10px;color:").append(p.muted)
                            .append(";font-size:11px;\"><i>Рассуждения модели:</i><br>")
                            .append(HtmlRenderer.escape(text).replace("\n", "<br>"))
                            .append("</div>");
                }
                case ERROR -> body.append("<div style=\"margin-top:12px;color:").append(p.danger)
                        .append(";\"><b>Ошибка</b><br>")
                        .append(HtmlRenderer.escape(entry.text).replace("\n", "<br>"))
                        .append("</div>");
            }
        }

        output.setText(HtmlRenderer.wrap(body.toString()));
        scrollToBottom();
    }

    private void scrollToBottom() {
        SwingUtilities.invokeLater(() -> {
            try {
                output.setCaretPosition(output.getDocument().getLength());
            } catch (Exception ignored) {
            }
        });
    }

    private void showError(String message) {
        entries.add(new Entry(Kind.ERROR, message));
        status.setText("Ошибка");
        render();
    }

    private void copyLast() {
        String text = null;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry entry = entries.get(i);
            if (entry.kind == Kind.ASSISTANT && !entry.text.isBlank()) {
                text = entry.text;
                break;
            }
        }
        if (text == null) {
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        status.setText("Ответ скопирован в буфер обмена");
    }

    private void openSettings() {
        ShowSettingsUtil.getInstance().showSettingsDialog(project, ExplainerSettingsConfigurable.class);
    }

    // ------------------------------------------------------------------ prompts

    private String explainPrompt(CodeContext context, @Nullable String extraInstruction) {
        ExplainerSettings.State state = ExplainerSettings.getInstance().getState();
        int maxChars = Math.max(1000, state.maxCodeChars);

        String code = context.code;
        boolean truncated = false;
        if (code.length() > maxChars) {
            code = code.substring(0, maxChars);
            truncated = true;
        }

        StringBuilder sb = new StringBuilder(code.length() + 512);
        sb.append(context.header()).append("\n\n");
        sb.append("```").append(context.fenceLanguage()).append('\n')
                .append(code)
                .append("\n```\n");
        if (truncated) {
            sb.append("\n(Код обрезан до ").append(maxChars).append(" символов.)\n");
        }
        sb.append('\n');
        if (extraInstruction != null && !extraInstruction.isBlank()) {
            sb.append(extraInstruction.strip());
        } else {
            sb.append(DEFAULT_EXPLAIN_PROMPT);
        }
        return sb.toString();
    }
}

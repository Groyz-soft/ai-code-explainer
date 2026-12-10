package com.ignat.codeexplainer;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.ui.JBColor;
import com.intellij.util.ui.FormBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;

/**
 * Settings → Tools → AI Code Explainer.
 */
public final class ExplainerSettingsConfigurable implements Configurable {

    private JPanel panel;
    private JPasswordField apiKeyField;
    private JCheckBox showKeyCheckBox;
    private JTextField baseUrlField;
    private JComboBox<String> modelCombo;
    private JTextField fallbackModelsField;
    private JTextArea systemPromptArea;
    private JSpinner maxCharsSpinner;
    private JSpinner temperatureSpinner;
    private JButton testButton;
    private JLabel testResult;
    private Color testResultDefaultColor;
    private char defaultEchoChar = '*';

    @Override
    public @NotNull String getDisplayName() {
        return "AI Code Explainer";
    }

    @Override
    public @Nullable JComponent createComponent() {
        if (panel != null) {
            return panel;
        }

        apiKeyField = new JPasswordField();
        defaultEchoChar = apiKeyField.getEchoChar();
        showKeyCheckBox = new JCheckBox("Показать");
        showKeyCheckBox.addActionListener(e ->
                apiKeyField.setEchoChar(showKeyCheckBox.isSelected() ? (char) 0 : defaultEchoChar));

        JPanel keyPanel = new JPanel(new BorderLayout(6, 0));
        keyPanel.add(apiKeyField, BorderLayout.CENTER);
        keyPanel.add(showKeyCheckBox, BorderLayout.EAST);

        baseUrlField = new JTextField();
        baseUrlField.setToolTipText("Например: https://api.openai.com/v1");

        modelCombo = new JComboBox<>(new String[]{
                ExplainerSettings.DEFAULT_MODEL,
                "gpt-4o",
                "gpt-4.1",
                "o4-mini",
                "deepseek-chat",
                "deepseek-reasoner",
                "qwen/qwen3-coder",
                "anthropic/claude-sonnet-4",
                "google/gemini-2.5-flash",
                "z-ai/glm-4.6"
        });
        modelCombo.setEditable(true);
        modelCombo.setToolTipText("Можно ввести любое имя модели, доступное вашему ключу");

        fallbackModelsField = new JTextField();
        fallbackModelsField.setToolTipText(
                "Необязательно. Например: gpt-4o-mini, deepseek-chat. "
                        + "Плагин переключится на них, если основная модель отвечает 503/429.");

        maxCharsSpinner = new JSpinner(new SpinnerNumberModel(30000, 1000, 500000, 1000));
        maxCharsSpinner.setToolTipText("Сколько символов кода максимум отправлять модели");

        temperatureSpinner = new JSpinner(new SpinnerNumberModel(2, 0, 10, 1));
        temperatureSpinner.setToolTipText("0 — строго и предсказуемо, 10 — креативно (по умолчанию 2)");

        systemPromptArea = new JTextArea(6, 60);
        systemPromptArea.setLineWrap(true);
        systemPromptArea.setWrapStyleWord(true);
        systemPromptArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane promptScroll = new JScrollPane(systemPromptArea);
        promptScroll.setBorder(BorderFactory.createLineBorder(
                javax.swing.UIManager.getColor("Component.borderColor") != null
                        ? javax.swing.UIManager.getColor("Component.borderColor")
                        : java.awt.Color.GRAY));

        testButton = new JButton("Проверить подключение");
        testButton.addActionListener(e -> testConnection());

        testResult = new JLabel(" ");
        testResult.setFont(testResult.getFont().deriveFont(Font.PLAIN, 12f));
        testResultDefaultColor = testResult.getForeground();

        JButton resetPromptButton = new JButton("Сбросить промпт");
        resetPromptButton.setToolTipText("Вернуть рекомендуемый промпт (короткие объяснения для новичков)");
        resetPromptButton.addActionListener(e -> systemPromptArea.setText(ExplainerSettings.DEFAULT_SYSTEM_PROMPT));

        JPanel testPanel = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
        testPanel.add(testButton);
        testPanel.add(javax.swing.Box.createHorizontalStrut(8));
        testPanel.add(resetPromptButton);

        JLabel hint = new JLabel("<html><small>Ключ хранится в конфигурации IDE. "
                + "Подойдёт любой OpenAI-совместимый API: укажите его Base URL и модель.</small></html>");

        panel = FormBuilder.createFormBuilder()
                .addLabeledComponent(new JLabel("API-ключ:"), keyPanel)
                .addLabeledComponent(new JLabel("Base URL:"), baseUrlField)
                .addLabeledComponent(new JLabel("Модель:"), modelCombo)
                .addLabeledComponent(new JLabel("Запасные модели:"), fallbackModelsField)
                .addLabeledComponent(new JLabel("Макс. символов кода:"), maxCharsSpinner)
                .addLabeledComponent(new JLabel("Температура (0–10):"), temperatureSpinner)
                .addLabeledComponent(new JLabel("Системный промпт:"), promptScroll)
                .addComponent(testPanel)
                .addComponent(testResult)
                .addComponent(hint)
                .addComponentFillVertically(new JPanel(), 0)
                .getPanel();
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        reset();
        return panel;
    }

    @Override
    public boolean isModified() {
        ExplainerSettings.State state = ExplainerSettings.getInstance().getState();
        return !value(apiKeyField).equals(state.apiKey)
                || !value(baseUrlField).equals(state.baseUrl)
                || !model().equals(state.model)
                || !value(fallbackModelsField).equals(state.fallbackModels == null ? "" : state.fallbackModels)
                || !systemPromptArea.getText().equals(state.systemPrompt)
                || ((Number) maxCharsSpinner.getValue()).intValue() != state.maxCodeChars
                || ((Number) temperatureSpinner.getValue()).intValue() != state.temperature10;
    }

    @Override
    public void apply() throws ConfigurationException {
        if (value(baseUrlField).isBlank()) {
            throw new ConfigurationException("Base URL не может быть пустым.");
        }
        if (!value(baseUrlField).startsWith("http")) {
            throw new ConfigurationException("Base URL должен начинаться с http:// или https://");
        }
        if (model().isBlank()) {
            throw new ConfigurationException("Укажите модель.");
        }

        ExplainerSettings.State state = ExplainerSettings.getInstance().getState();
        state.apiKey = value(apiKeyField).trim();
        state.baseUrl = value(baseUrlField).trim();
        state.model = model();
        state.fallbackModels = value(fallbackModelsField).trim();
        state.systemPrompt = systemPromptArea.getText();
        state.maxCodeChars = ((Number) maxCharsSpinner.getValue()).intValue();
        state.temperature10 = ((Number) temperatureSpinner.getValue()).intValue();
    }

    @Override
    public void reset() {
        ExplainerSettings.State state = ExplainerSettings.getInstance().getState();
        if (apiKeyField == null) {
            return;
        }
        apiKeyField.setText(state.apiKey);
        baseUrlField.setText(state.baseUrl);
        modelCombo.getEditor().setItem(state.model);
        fallbackModelsField.setText(state.fallbackModels == null ? "" : state.fallbackModels);
        systemPromptArea.setText(state.systemPrompt);
        maxCharsSpinner.setValue(state.maxCodeChars);
        temperatureSpinner.setValue(state.temperature10);
        testResult.setText(" ");
    }

    private void testConnection() {
        if (testResult == null || testButton == null || panel == null) {
            return;
        }
        ExplainerSettings.State temp = new ExplainerSettings.State();
        temp.apiKey = value(apiKeyField).trim();
        temp.baseUrl = value(baseUrlField).trim();
        temp.model = model();
        temp.fallbackModels = ""; // проверяем именно основную модель

        testResult.setForeground(testResultDefaultColor);
        if (temp.apiKey.isEmpty()) {
            showTestResult("Сначала введите API-ключ.", false);
            return;
        }
        if (temp.baseUrl.isEmpty() || !temp.baseUrl.startsWith("http")) {
            showTestResult("Base URL должен начинаться с http:// или https://", false);
            return;
        }

        testButton.setEnabled(false);
        testButton.setText("Проверяю…");
        showTestResult("Отправляю модели тестовый запрос, максимум "
                + ChatClient.CHECK_TIMEOUT_SECONDS + " секунд…", null);

        // Окно настроек модальное: без явного ModalityState invokeLater не выполнится,
        // пока окно открыто, и кнопка навсегда застрянет на «Проверяю…».
        ModalityState modality = ModalityState.stateForComponent(panel);

        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            String result;
            try {
                result = ChatClient.checkConnection(temp);
            } catch (Throwable t) {
                result = "Ошибка проверки: " + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : ": " + t.getMessage());
            }
            String finalResult = result;
            ApplicationManager.getApplication().invokeLater(() -> {
                if (testButton == null || testResult == null) {
                    return;
                }
                testButton.setEnabled(true);
                testButton.setText("Проверить подключение");
                showTestResult(finalResult, finalResult.startsWith("OK"));
            }, modality);
        });
    }

    /** ok: true — зелёный, false — красный, null — нейтральный. Текст переносится по словам. */
    private void showTestResult(String text, Boolean ok) {
        if (testResult == null) {
            return;
        }
        if (ok == null) {
            testResult.setForeground(testResultDefaultColor);
        } else {
            testResult.setForeground(ok
                    ? new JBColor(new Color(0x1B7F3B), new Color(0x6FCF8B))
                    : new JBColor(new Color(0xC62828), new Color(0xFF8078)));
        }
        String shown = text.length() > 400 ? text.substring(0, 400) + "…" : text;
        testResult.setText("<html><div style='width:460px'>" + escapeHtml(shown) + "</div></html>");
        testResult.setToolTipText(text);
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private String model() {
        Object item = modelCombo.getEditor().getItem();
        if (item == null) {
            item = modelCombo.getSelectedItem();
        }
        return item == null ? "" : String.valueOf(item).trim();
    }

    private static String value(JTextField field) {
        return field == null || field.getText() == null ? "" : field.getText();
    }

    @Override
    public void disposeUIResources() {
        panel = null;
        apiKeyField = null;
        baseUrlField = null;
        modelCombo = null;
        fallbackModelsField = null;
        systemPromptArea = null;
        maxCharsSpinner = null;
        temperatureSpinner = null;
        testButton = null;
        testResult = null;
        testResultDefaultColor = null;
    }
}

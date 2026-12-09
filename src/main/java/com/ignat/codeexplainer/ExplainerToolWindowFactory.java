package com.ignat.codeexplainer;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.ui.content.ContentManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Создаёт панель AI Code Explainer в правой части IDE.
 */
public final class ExplainerToolWindowFactory implements ToolWindowFactory {

    public static final String TOOL_WINDOW_ID = "AICodeExplainer";

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        ensurePanel(project, toolWindow);
    }

    @Override
    public boolean shouldBeAvailable(@NotNull Project project) {
        return true;
    }

    public static @NotNull ExplainPanel ensurePanel(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        ContentManager manager = toolWindow.getContentManager();
        Content content = manager.getContent(0);
        if (content == null) {
            ExplainPanel panel = new ExplainPanel(project);
            content = ContentFactory.getInstance().createContent(panel, "", false);
            manager.addContent(content);
        }
        return (ExplainPanel) content.getComponent();
    }

    public static void open(@NotNull Project project,
                            @Nullable CodeContext context,
                            @Nullable String instruction) {
        ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID);
        if (toolWindow == null) {
            return;
        }
        ExplainPanel panel = ensurePanel(project, toolWindow);
        toolWindow.show();
        try {
            toolWindow.activate(null, true);
        } catch (Exception ignored) {
            // окно может быть ещё не готово — show() уже вызван
        }
        if (context != null) {
            panel.explain(context, instruction);
        } else if (instruction != null && !instruction.isBlank()) {
            panel.ask(instruction);
        }
    }

    public static void openEmpty(@NotNull Project project) {
        open(project, null, null);
    }

    public static @Nullable ExplainPanel getPanel(@NotNull Project project) {
        ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID);
        if (toolWindow == null) {
            return null;
        }
        Content content = toolWindow.getContentManager().getContent(0);
        if (content == null || !(content.getComponent() instanceof ExplainPanel panel)) {
            return null;
        }
        return panel;
    }
}

package com.ignat.codeexplainer;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

/**
 * Правый клик → AI Code Explainer → Спросить об этом коде (Ctrl+Alt+Shift+E).
 */
public class AskCodeAction extends DumbAwareAction {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        e.getPresentation().setEnabledAndVisible(e.getProject() != null);
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) {
            return;
        }
        String question = Messages.showInputDialog(
                project,
                "Что сделать или спросить по этому коду?",
                "AI Code Explainer",
                Messages.getQuestionIcon());
        if (question == null || question.isBlank()) {
            return;
        }
        Editor editor = e.getData(CommonDataKeys.EDITOR);
        if (editor == null) {
            editor = e.getData(CommonDataKeys.EDITOR_EVEN_IF_INACTIVE);
        }
        CodeContext context = EditorContext.capture(project, editor);
        ExplainerToolWindowFactory.open(project, context, question);
    }
}

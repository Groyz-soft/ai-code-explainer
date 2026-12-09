package com.ignat.codeexplainer;

import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Берёт выделение (или весь файл) из текущего редактора.
 */
public final class EditorContext {

    private EditorContext() {
    }

    public static @Nullable CodeContext capture(@NotNull Project project) {
        return capture(project, FileEditorManager.getInstance(project).getSelectedTextEditor());
    }

    public static @Nullable CodeContext capture(@NotNull Project project, @Nullable Editor editor) {
        if (editor == null) {
            return null;
        }
        Document document = editor.getDocument();
        VirtualFile file = editor.getVirtualFile();

        String fileName = file != null ? file.getName() : "фрагмент кода";
        String language = "text";
        PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(document);
        if (psiFile != null && psiFile.getLanguage() != null) {
            language = psiFile.getLanguage().getDisplayName();
        }

        String selected = editor.getSelectionModel().getSelectedText();
        boolean hasSelection = selected != null && !selected.isBlank();

        String code;
        String range;
        if (hasSelection) {
            code = selected;
            int startOffset = Math.min(editor.getSelectionModel().getSelectionStart(), document.getTextLength());
            int endOffset = Math.min(Math.max(0, editor.getSelectionModel().getSelectionEnd() - 1), document.getTextLength());
            int startLine = document.getLineNumber(startOffset) + 1;
            int endLine = document.getLineNumber(endOffset) + 1;
            range = startLine == endLine ? "строка " + startLine : "строки " + startLine + "–" + endLine;
        } else {
            code = document.getText();
            range = "весь файл";
        }

        if (code == null || code.isBlank()) {
            return null;
        }
        return new CodeContext(fileName, language, code, range);
    }
}

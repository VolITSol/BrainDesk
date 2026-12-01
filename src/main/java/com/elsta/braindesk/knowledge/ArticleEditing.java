package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.entity.KbCategory;
import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.service.WorkflowException;

import java.time.LocalDateTime;

/** Validation + field mapping shared by "edit article" and "publish suggestion". */
public final class ArticleEditing {

    private ArticleEditing() {
    }

    public static void apply(KnowledgeArticle a, String title, KbCategory category, String summary, String content, String tags) {
        if (title == null || title.isBlank()) {
            throw new WorkflowException(I18n.t("error.kb.titleMissing"));
        }
        if (content == null || content.isBlank()) {
            throw new WorkflowException(I18n.t("error.kb.contentMissing"));
        }
        if (category == null) {
            throw new WorkflowException(I18n.t("error.kb.categoryMissing"));
        }
        a.title = cut(title.trim(), 200);
        a.category = category;
        a.summary = summary == null || summary.isBlank() ? null : cut(summary.trim(), 400);
        a.contentMarkdown = content.trim();
        a.tags = tags == null || tags.isBlank() ? null : cut(tags.trim(), 400);
        a.updatedAt = LocalDateTime.now();
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}

package com.elsta.braindesk.resource;

import com.elsta.braindesk.entity.KbCategory;
import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.service.KnowledgeService;
import com.elsta.braindesk.service.MarkdownRenderer;
import com.elsta.braindesk.web.Templates;
import com.elsta.braindesk.web.Views;
import io.quarkus.qute.TemplateInstance;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import java.util.List;

/** Knowledge base ("Erst nachschlagen, dann fragen"). */
@Path("/kb")
@Produces(MediaType.TEXT_HTML)
public class KnowledgeResource {

    @Inject
    KnowledgeService knowledge;

    @Inject
    MarkdownRenderer markdown;

    @GET
    public TemplateInstance index(@RestQuery String q, @RestQuery String category) {
        KbCategory cat = parseCategory(category);
        List<Views.CategoryCount> categories = knowledge.categoryCounts().entrySet().stream()
                .map(e -> new Views.CategoryCount(e.getKey(), e.getValue())).toList();
        return Templates.kbIndex(knowledge.search(q, cat), q == null ? "" : q, cat, categories);
    }

    /** HTMX live search (debounced in the browser). */
    @GET
    @Path("search")
    public TemplateInstance search(@RestQuery String q, @RestQuery String category) {
        return Templates.kbResults(knowledge.search(q, parseCategory(category)), q == null ? "" : q);
    }

    @GET
    @Path("{id}")
    public TemplateInstance article(@RestPath Long id) {
        KnowledgeArticle a = knowledge.view(id);
        return Templates.kbArticle(a, markdown.render(a.contentMarkdown), knowledge.related(a));
    }

    @POST
    @Path("{id}/helpful")
    public TemplateInstance helpful(@RestPath Long id) {
        return Templates.kbHelpful(knowledge.markHelpful(id));
    }

    private static KbCategory parseCategory(String category) {
        if (category == null || category.isBlank()) {
            return null;
        }
        try {
            return KbCategory.valueOf(category);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

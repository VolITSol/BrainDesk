package com.elsta.braindesk.resource;

import com.elsta.braindesk.entity.KbCategory;
import com.elsta.braindesk.entity.KbSuggestion;
import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.knowledge.AnswerService;
import com.elsta.braindesk.knowledge.ArticleHealthService;
import com.elsta.braindesk.knowledge.KbSuggestionService;
import com.elsta.braindesk.knowledge.SemanticSearch;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.service.KnowledgeService;
import com.elsta.braindesk.service.MarkdownRenderer;
import com.elsta.braindesk.service.WorkflowException;
import com.elsta.braindesk.web.Templates;
import com.elsta.braindesk.web.Views;
import io.quarkus.qute.TemplateInstance;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import java.net.URI;
import java.util.List;

/** Knowledge base ("Erst nachschlagen, dann fragen") and its maintenance by IT ("Wissen, das sich selbst pflegt"). */
@Path("/kb")
@Produces(MediaType.TEXT_HTML)
public class KnowledgeResource {

    @Inject
    KnowledgeService knowledge;

    @Inject
    MarkdownRenderer markdown;

    @Inject
    CurrentUser currentUser;

    @Inject
    AnswerService answers;

    @Inject
    ArticleHealthService health;

    @Inject
    KbSuggestionService suggestions;

    @Inject
    SemanticSearch semantic;

    // ------------------------------------------------------------------ reading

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

    /** HTMX: summarized answer with sources, loaded lazily above the hit list. */
    @GET
    @Path("answer")
    public TemplateInstance answer(@RestQuery String q) {
        return Templates.kbAnswer(answers.answer(q));
    }

    @GET
    @Path("{id}")
    public TemplateInstance article(@RestPath Long id) {
        KnowledgeArticle a = knowledge.view(id, currentUser.get());
        return Templates.kbArticle(a, markdown.render(a.contentMarkdown), knowledge.related(a));
    }

    @POST
    @Path("{id}/helpful")
    public TemplateInstance helpful(@RestPath Long id) {
        return Templates.kbHelpful(knowledge.markHelpful(id));
    }

    @POST
    @Path("{id}/not-helpful")
    public TemplateInstance notHelpful(@RestPath Long id) {
        health.markNotHelpful(id, currentUser.get());
        return Templates.kbNotHelpful();
    }

    // ------------------------------------------------------------------ IT: maintenance

    @GET
    @Path("maintenance")
    public TemplateInstance maintenance() {
        requireIt();
        List<Views.ArticleReview> reviews = health.needingReview().stream()
                .map(a -> new Views.ArticleReview(a, health.signalCounts(a), health.ticketsAfterRead(a)))
                .toList();
        return Templates.kbMaintenance(new Views.KbMaintenanceView(suggestions.listOpen(), reviews,
                semantic.isAvailable()));
    }

    @GET
    @Path("new")
    public TemplateInstance newArticle() {
        requireIt();
        return Templates.kbEdit(new Views.KbEditView(null, null, "", null, "", "", "", null, KbCategory.values()));
    }

    @GET
    @Path("{id}/edit")
    public TemplateInstance edit(@RestPath Long id) {
        requireIt();
        KnowledgeArticle a = knowledge.get(id);
        return Templates.kbEdit(new Views.KbEditView(a.id, null, a.title, a.category, nz(a.summary),
                a.contentMarkdown, nz(a.tags), null, KbCategory.values()));
    }

    @POST
    @Path("save")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object save(@RestForm Long id, @RestForm String title, @RestForm String category,
                       @RestForm String summary, @RestForm String content, @RestForm String tags) {
        requireIt();
        try {
            KnowledgeArticle a = knowledge.save(id, title, parseCategory(category), summary, content, tags);
            return Response.seeOther(URI.create("/kb/" + a.id)).build();
        } catch (WorkflowException e) {
            return Templates.kbEdit(new Views.KbEditView(id, null, nz(title), parseCategory(category), nz(summary),
                    nz(content), nz(tags), e.getMessage(), KbCategory.values()));
        }
    }

    /** IT: "Artikel ist aktuell" – clears the review flag. */
    @POST
    @Path("{id}/confirm")
    public Response confirm(@RestPath Long id, @RestForm String back) {
        requireIt();
        health.confirmCurrent(id);
        return Response.seeOther(URI.create("maintenance".equals(back) ? "/kb/maintenance" : "/kb/" + id)).build();
    }

    @GET
    @Path("suggestions/{id}")
    public TemplateInstance suggestion(@RestPath Long id) {
        requireIt();
        KbSuggestion s = suggestions.get(id);
        return Templates.kbEdit(new Views.KbEditView(null, s, s.title, s.category, nz(s.summary),
                s.contentMarkdown, nz(s.tags), null, KbCategory.values()));
    }

    @POST
    @Path("suggestions/{id}/publish")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object publish(@RestPath Long id, @RestForm String title, @RestForm String category,
                          @RestForm String summary, @RestForm String content, @RestForm String tags) {
        requireIt();
        try {
            KnowledgeArticle a = suggestions.publish(id, currentUser.get(), title, parseCategory(category), summary,
                    content, tags);
            return Response.seeOther(URI.create("/kb/" + a.id)).build();
        } catch (WorkflowException e) {
            return Templates.kbEdit(new Views.KbEditView(null, suggestions.get(id), nz(title),
                    parseCategory(category), nz(summary), nz(content), nz(tags), e.getMessage(),
                    KbCategory.values()));
        }
    }

    @POST
    @Path("suggestions/{id}/dismiss")
    public Response dismiss(@RestPath Long id) {
        requireIt();
        suggestions.dismiss(id, currentUser.get());
        return Response.seeOther(URI.create("/kb/maintenance")).build();
    }

    // ------------------------------------------------------------------ helpers

    private void requireIt() {
        if (!currentUser.isItAgent()) {
            throw new ForbiddenException();
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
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

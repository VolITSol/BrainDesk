package com.elsta.braindesk.resource;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.knowledge.*;
import com.elsta.braindesk.repository.AppUserRepository;
import com.elsta.braindesk.repository.KnowledgeArticleRepository.Scope;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.security.SpaceAccess;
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
import java.util.*;

/**
 * Knowledge spaces ("Erst nachschlagen, dann fragen") and their maintenance by the editorial teams
 * ("Wissen, das sich selbst pflegt"). Every read goes through the person's visibility filter.
 */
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
    SpaceAccess access;

    @Inject
    SpaceService spaces;

    @Inject
    AnswerService answers;

    @Inject
    ArticleHealthService health;

    @Inject
    KbSuggestionService suggestions;

    @Inject
    SemanticSearch semantic;

    @Inject
    ArticleEditing editing;

    @Inject
    AppUserRepository users;

    // ------------------------------------------------------------------ reading

    @GET
    public TemplateInstance index(@RestQuery String q, @RestQuery String space, @RestQuery String category) {
        KnowledgeSpace s = spaces.bySlug(space);
        KbCategory c = category(category, s);
        Map<Long, Long> counts = knowledge.spaceCounts(access.filter());
        List<Views.SpaceCount> spaceList = spaces.listActive().stream()
                .filter(x -> counts.getOrDefault(x.id, 0L) > 0 || access.editorOf(x) || x.equals(s))
                .map(x -> new Views.SpaceCount(x, counts.getOrDefault(x.id, 0L))).toList();
        List<Views.CategoryCount> categories = List.of();
        if (s != null) {
            Map<Long, Long> cc = knowledge.categoryCounts(s.id, access.filter());
            categories = spaces.categories(s.id, true).stream()
                    .filter(x -> cc.getOrDefault(x.id, 0L) > 0 || access.editorOf(s))
                    .map(x -> new Views.CategoryCount(x, cc.getOrDefault(x.id, 0L))).toList();
        }
        return Templates.kbIndex(new Views.KbIndexView(spaceList, s, categories, c,
                knowledge.search(q, scope(s, c), access.filter()), q == null ? "" : q));
    }

    /** HTMX live search (debounced in the browser). */
    @GET
    @Path("search")
    public TemplateInstance search(@RestQuery String q, @RestQuery String space, @RestQuery String category) {
        KnowledgeSpace s = spaces.bySlug(space);
        return Templates.kbResults(knowledge.search(q, scope(s, category(category, s)), access.filter()),
                q == null ? "" : q);
    }

    /** HTMX: summarized answer with sources, loaded lazily above the hit list. */
    @GET
    @Path("answer")
    public TemplateInstance answer(@RestQuery String q) {
        return Templates.kbAnswer(answers.answer(q, access.filter()));
    }

    @GET
    @Path("{id}")
    public TemplateInstance article(@RestPath Long id) {
        KnowledgeArticle a = knowledge.get(id);
        access.requireRead(a);
        knowledge.view(a, currentUser.get());
        List<ArticleAccess> acl = access.editorOfArticle(a) ? editing.access(a) : List.of();
        return Templates.kbArticle(a, markdown.render(a.contentMarkdown), knowledge.related(a, access.filter()), acl);
    }

    @POST
    @Path("{id}/helpful")
    public TemplateInstance helpful(@RestPath Long id) {
        access.requireRead(knowledge.get(id));
        return Templates.kbHelpful(knowledge.markHelpful(id));
    }

    @POST
    @Path("{id}/not-helpful")
    public TemplateInstance notHelpful(@RestPath Long id) {
        access.requireRead(knowledge.get(id));
        health.markNotHelpful(id, currentUser.get());
        return Templates.kbNotHelpful();
    }

    // ------------------------------------------------------------------ editorial teams: maintenance

    @GET
    @Path("maintenance")
    public TemplateInstance maintenance() {
        if (!access.isEditor()) {
            throw new ForbiddenException();
        }
        Set<Long> mine = access.viewer().spacesWith(SpaceRole.EDITOR);
        List<Views.ArticleReview> reviews = health.needingReview(mine).stream()
                .map(a -> new Views.ArticleReview(a, health.signalCounts(a), health.ticketsAfterRead(a)))
                .toList();
        boolean itEditor = access.editorOf(spaces.itSpace());
        return Templates.kbMaintenance(new Views.KbMaintenanceView(
                itEditor ? suggestions.listOpen() : List.of(), reviews, semantic.isAvailable(), itEditor,
                access.editableSpaces()));
    }

    @GET
    @Path("new")
    public TemplateInstance newArticle(@RestQuery String space) {
        List<KnowledgeSpace> writable = access.editableSpaces();
        if (writable.isEmpty()) {
            throw new ForbiddenException();
        }
        KnowledgeSpace s = spaces.bySlug(space);
        if (s == null || !access.editorOf(s)) {
            s = writable.get(0);
        }
        ArticleForm form = ArticleForm.blank(s, currentUser.get());
        List<KbCategory> cats = spaces.categories(s.id, true);
        if (!cats.isEmpty()) {
            form = form.withCategory(cats.get(0).id);
        }
        return editView(form, null, null);
    }

    @GET
    @Path("{id}/edit")
    public TemplateInstance edit(@RestPath Long id) {
        KnowledgeArticle a = knowledge.get(id);
        access.requireEdit(a.space);
        return editView(ArticleForm.of(a, editing.access(a)), null, null);
    }

    @POST
    @Path("save")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object save(@RestForm Long id, @RestForm String title, @RestForm Long category, @RestForm String summary,
                       @RestForm String content, @RestForm String tags, @RestForm String visibility,
                       @RestForm List<String> locations, @RestForm Long owner, @RestForm String reviewDue,
                       @RestForm List<String> readers) {
        if (id != null) {
            access.requireEdit(knowledge.get(id).space);
        }
        ArticleForm form = new ArticleForm(id, title, category, summary, content, tags, Visibility.parse(visibility),
                locations, owner, reviewDue, readers);
        try {
            KnowledgeArticle a = knowledge.save(form, access.viewer());
            return Response.seeOther(URI.create("/kb/" + a.id)).build();
        } catch (WorkflowException e) {
            return editView(form, null, e.getMessage());
        }
    }

    /** Editors: "Artikel ist aktuell" – clears the review flag and moves the review date on by a year. */
    @POST
    @Path("{id}/confirm")
    public Response confirm(@RestPath Long id, @RestForm String back) {
        access.requireEdit(knowledge.get(id).space);
        health.confirmCurrent(id);
        return Response.seeOther(URI.create("maintenance".equals(back) ? "/kb/maintenance" : "/kb/" + id)).build();
    }

    // ------------------------------------------------------------------ IT: drafts from resolved tickets

    @GET
    @Path("suggestions/{id}")
    public TemplateInstance suggestion(@RestPath Long id) {
        access.requireEdit(spaces.itSpace());
        KbSuggestion s = suggestions.get(id);
        KnowledgeSpace it = spaces.itSpace();
        ArticleForm form = ArticleForm.blank(it, currentUser.get());
        form = new ArticleForm(null, s.title, s.category.id, nz(s.summary), s.contentMarkdown, nz(s.tags),
                form.visibility(), form.locations(), form.ownerId(), form.reviewDue(), form.access());
        return editView(form, s, null);
    }

    @POST
    @Path("suggestions/{id}/publish")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object publish(@RestPath Long id, @RestForm String title, @RestForm Long category,
                          @RestForm String summary, @RestForm String content, @RestForm String tags,
                          @RestForm String visibility, @RestForm List<String> locations, @RestForm Long owner,
                          @RestForm String reviewDue, @RestForm List<String> readers) {
        access.requireEdit(spaces.itSpace());
        ArticleForm form = new ArticleForm(null, title, category, summary, content, tags, Visibility.parse(visibility),
                locations, owner, reviewDue, readers);
        try {
            KnowledgeArticle a = suggestions.publish(id, currentUser.get(), form, access.viewer());
            return Response.seeOther(URI.create("/kb/" + a.id)).build();
        } catch (WorkflowException e) {
            return editView(form, suggestions.get(id), e.getMessage());
        }
    }

    @POST
    @Path("suggestions/{id}/dismiss")
    public Response dismiss(@RestPath Long id) {
        access.requireEdit(spaces.itSpace());
        suggestions.dismiss(id, currentUser.get());
        return Response.seeOther(URI.create("/kb/maintenance")).build();
    }

    // ------------------------------------------------------------------ helpers

    private TemplateInstance editView(ArticleForm form, KbSuggestion suggestion, String error) {
        List<KbCategory> categories = new ArrayList<>();
        for (KnowledgeSpace s : access.editableSpaces()) {
            categories.addAll(spaces.categories(s.id, true));
        }
        // keep a deactivated current category selectable
        KbCategory current = spaces.category(form.categoryId());
        if (current != null && !categories.contains(current)) {
            categories.add(0, current);
        }
        return Templates.kbEdit(new Views.KbEditView(form, suggestion, error, categories, users.listActiveByName(),
                spaces.groups(), Visibility.values(), Location.values()));
    }

    private KbCategory category(String id, KnowledgeSpace s) {
        if (id == null || id.isBlank() || s == null) {
            return null;
        }
        try {
            KbCategory c = spaces.category(Long.parseLong(id));
            return c != null && c.space.id.equals(s.id) ? c : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Scope scope(KnowledgeSpace s, KbCategory c) {
        if (s == null) {
            return Scope.ALL;
        }
        return new Scope(s.id, c == null ? null : spaces.withDescendants(c));
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}

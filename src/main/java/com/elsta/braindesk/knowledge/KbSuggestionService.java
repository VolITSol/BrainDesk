package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.ai.LlmText;
import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.i18n.Lang;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.jboss.logging.Logger;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * "Artikel entstehen aus gelösten Tickets": when IT resolves an incident and the same problem has now been
 * solved {@code braindesk.kb.suggest-after} times without a matching article, a draft article is proposed.
 * The draft is assembled from the ticket texts and IT comments immediately; if an LLM is configured it is
 * rewritten into a proper how-to in the background.
 */
@ApplicationScoped
public class KbSuggestionService {

    private static final Logger LOG = Logger.getLogger(KbSuggestionService.class);

    @Inject
    EntityManager em;

    @Inject
    SemanticSearch search;

    @Inject
    SpaceService spaces;

    @Inject
    ArticleEditing editing;

    @Inject
    KnowledgeIndexer indexer;

    @Inject
    LlmText llm;

    @Inject
    ManagedExecutor executor;

    @Inject
    ObjectMapper mapper;

    @Inject
    Event<DraftRequested> draftRequested;

    @ConfigProperty(name = "braindesk.kb.suggest-after", defaultValue = "3")
    int suggestAfter;

    /** A ticket→article similarity from which the problem counts as already documented. */
    @ConfigProperty(name = "braindesk.kb.covered-similarity", defaultValue = "0.90")
    double coveredSimilarity;

    /** Fired inside the resolving transaction; the LLM draft starts after commit. */
    public record DraftRequested(long suggestionId, Lang lang) {
    }

    // ------------------------------------------------------------------ detection

    /** Called (inside the transaction) when IT marks a ticket as resolved. */
    public void onResolved(Ticket t) {
        if (t.type != TicketType.INCIDENT || !search.isAvailable()) {
            return;
        }
        indexer.indexTicket(t);
        em.flush();
        List<Long> similar = search.similarTickets(t.id, List.of(TicketStatus.RESOLVED.name()), 20).stream()
                .map(SemanticSearch.TicketHit::ticketId).toList();

        // already part of a suggestion? -> attach to the open one, otherwise leave it to IT's earlier decision
        for (Long id : similar) {
            KbSuggestion existing = suggestionFor(id);
            if (existing != null) {
                if (existing.isOpen() && existing.tickets.stream().noneMatch(x -> x.id.equals(t.id))) {
                    existing.tickets.add(t);
                }
                return;
            }
        }
        if (similar.size() + 1 < suggestAfter) {
            return;
        }
        KnowledgeSpace it = spaces.itSpace();
        if (it == null) {
            return;
        }
        List<SemanticSearch.ChunkHit> nearest = search.articlesForTicket(t.id, it.id, 1);
        if (!nearest.isEmpty() && nearest.get(0).similarity() >= coveredSimilarity) {
            return; // documented already – tickets still arriving are handled by ArticleHealthService
        }

        List<Ticket> cluster = new ArrayList<>();
        similar.forEach(id -> cluster.add(em.find(Ticket.class, id)));
        cluster.add(t);
        cluster.sort(Comparator.comparing(x -> x.createdAt));

        KbSuggestion s = new KbSuggestion();
        s.category = nearest.isEmpty() ? defaultItCategory(it)
                : em.find(KnowledgeArticle.class, nearest.get(0).articleId()).category;
        if (s.category == null) {
            return; // IT space without categories – nothing to file the draft under
        }
        s.tickets.addAll(cluster);
        applyRuleDraft(s, cluster);
        em.persist(s);
        LOG.infof("KB suggestion %d created from %d resolved tickets (%s)", s.id, cluster.size(),
                cluster.stream().map(x -> x.ticketNumber).collect(Collectors.joining(", ")));
        if (llm.isLive()) {
            draftRequested.fire(new DraftRequested(s.id, I18n.lang()));
        }
    }

    private KbSuggestion suggestionFor(Long ticketId) {
        return em.createQuery("select s from KbSuggestion s join s.tickets t where t.id = :id order by s.id desc",
                        KbSuggestion.class)
                .setParameter("id", ticketId)
                .setMaxResults(1)
                .getResultStream().findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ drafts

    /** Draft without LLM: problem descriptions + the solutions IT wrote into the tickets. */
    void applyRuleDraft(KbSuggestion s, List<Ticket> cluster) {
        Ticket latest = cluster.get(cluster.size() - 1);
        s.title = latest.title.length() > 200 ? latest.title.substring(0, 199) + "…" : latest.title;
        s.summary = I18n.t("kbs.draft.summary", cluster.size());
        StringBuilder md = new StringBuilder();
        md.append("## ").append(I18n.t("kbs.draft.problem")).append("\n\n");
        for (Ticket t : cluster) {
            md.append("> ").append(oneLine(t.description, 240)).append("\n>\n");
        }
        md.setLength(md.length() - 2);
        md.append("\n\n## ").append(I18n.t("kbs.draft.solution")).append("\n\n");
        boolean any = false;
        for (Ticket t : cluster) {
            for (String solution : itComments(t)) {
                md.append("- ").append(oneLine(solution, 600)).append(" _(").append(t.ticketNumber).append(")_\n");
                any = true;
            }
        }
        if (!any) {
            md.append("- ").append(I18n.t("kbs.draft.noSolution")).append('\n');
        }
        md.append("\n## ").append(I18n.t("kbs.draft.sources")).append("\n\n");
        md.append(cluster.stream().map(t -> t.ticketNumber).collect(Collectors.joining(", "))).append('\n');
        s.contentMarkdown = md.toString();
        s.tags = "";
        s.aiGenerated = false;
    }

    void onDraftRequested(@Observes(during = TransactionPhase.AFTER_SUCCESS) DraftRequested ev) {
        executor.runAsync(() -> I18n.with(ev.lang(), () -> llmDraft(ev.suggestionId(), ev.lang())));
    }

    private void llmDraft(long id, Lang lang) {
        try {
            String prompt = QuarkusTransaction.requiringNew().call(() -> buildPrompt(em.find(KbSuggestion.class, id), lang));
            if (prompt == null) {
                return;
            }
            String raw = llm.chat(DRAFT_SYSTEM, prompt);
            String json = raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1);
            JsonNode n = mapper.readTree(json);
            QuarkusTransaction.requiringNew().run(() -> {
                KbSuggestion s = em.find(KbSuggestion.class, id);
                if (s == null || !s.isOpen()) {
                    return;
                }
                s.title = limit(text(n, "title", s.title), 200);
                s.summary = limit(text(n, "summary", s.summary), 400);
                s.contentMarkdown = text(n, "contentMarkdown", s.contentMarkdown);
                s.tags = limit(text(n, "tags", s.tags), 400);
                s.aiGenerated = true;
            });
        } catch (Exception e) {
            LOG.warnf(e, "LLM draft for KB suggestion %d failed – keeping the rule based draft", id);
        }
    }

    private static final String DRAFT_SYSTEM = """
            Du schreibst Artikel für die Wissensdatenbank des IT-Portals BrainDesk (Firma ELSTA).
            Aus mehreren gelösten Tickets zum selben Problem erstellst du eine kurze Selbsthilfe-Anleitung
            für Mitarbeiter:innen ohne IT-Kenntnisse: Duzen, kurze Sätze, nummerierte Schritte.
            Aufbau des Markdown-Inhalts: "## Woran erkennst du das Problem?", "## So löst du es selbst"
            (nummerierte Schritte), "## Hat nichts geholfen?" (Hinweis: Störung im Portal melden).
            Verwende NUR Lösungen, die in den Tickets stehen. Keine Ticketnummern und keine Namen im Text.
            Schreibe in der angegebenen Sprache.
            Antworte ausschließlich mit JSON (ohne Codeblock):
            {"title": "max. 80 Zeichen", "summary": "ein Satz", "contentMarkdown": "…", "tags": "komma, getrennt"}
            """;

    private String buildPrompt(KbSuggestion s, Lang lang) {
        if (s == null || !s.isOpen()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("Sprache: ").append(LlmText.languageName(lang)).append("\n\n");
        for (Ticket t : s.tickets) {
            sb.append("Ticket: ").append(t.title).append('\n')
                    .append("Beschreibung: ").append(oneLine(t.description, 800)).append('\n');
            for (String c : itComments(t)) {
                sb.append("Lösung der IT: ").append(oneLine(c, 800)).append('\n');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private List<String> itComments(Ticket t) {
        return em.createQuery("""
                        select c.body from TicketComment c
                        where c.ticket = :t and c.kind = :kind and c.authorType = :it
                        order by c.createdAt
                        """, String.class)
                .setParameter("t", t)
                .setParameter("kind", CommentKind.COMMENT)
                .setParameter("it", AuthorType.IT_AGENT)
                .getResultList().stream()
                .filter(b -> b != null && !b.startsWith(I18n.STORED_PREFIX) && b.length() > 15)
                .toList();
    }

    // ------------------------------------------------------------------ IT decisions

    public List<KbSuggestion> listOpen() {
        return em.createQuery("select s from KbSuggestion s where s.status = :st order by s.createdAt desc",
                KbSuggestion.class).setParameter("st", KbSuggestion.Status.OPEN).getResultList();
    }

    public long countOpen() {
        return em.createQuery("select count(s) from KbSuggestion s where s.status = :st", Long.class)
                .setParameter("st", KbSuggestion.Status.OPEN).getSingleResult();
    }

    public KbSuggestion get(Long id) {
        KbSuggestion s = em.find(KbSuggestion.class, id);
        if (s == null) {
            throw new NotFoundException();
        }
        return s;
    }

    /** Publishes the (edited) draft as a new knowledge article. */
    @Transactional
    public KnowledgeArticle publish(Long id, AppUser by, ArticleForm form, com.elsta.braindesk.security.Viewer viewer) {
        KbSuggestion s = get(id);
        if (!s.isOpen()) {
            throw new com.elsta.braindesk.service.WorkflowException(I18n.t("error.kbs.notOpen"));
        }
        KnowledgeArticle a = editing.apply(new KnowledgeArticle(), form, viewer);
        s.status = KbSuggestion.Status.PUBLISHED;
        s.article = a;
        s.decidedBy = by;
        s.decidedAt = LocalDateTime.now();
        return a;
    }

    @Transactional
    public void dismiss(Long id, AppUser by) {
        KbSuggestion s = get(id);
        if (s.isOpen()) {
            s.status = KbSuggestion.Status.DISMISSED;
            s.decidedBy = by;
            s.decidedAt = LocalDateTime.now();
        }
    }

    // ------------------------------------------------------------------ helpers

    /** "Hardware & Drucker" as before, else the first IT category. */
    private KbCategory defaultItCategory(KnowledgeSpace it) {
        List<KbCategory> cats = spaces.categories(it.id, true);
        return cats.stream().filter(c -> "HARDWARE".equals(c.code)).findFirst()
                .orElse(cats.isEmpty() ? null : cats.get(0));
    }

    private static String oneLine(String s, int max) {
        if (s == null) {
            return "";
        }
        String v = s.replaceAll("\\s+", " ").trim();
        return v.length() <= max ? v : v.substring(0, max - 1) + "…";
    }

    private static String text(JsonNode n, String field, String fallback) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() || v.asText().isBlank() ? fallback : v.asText().trim();
    }

    private static String limit(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}

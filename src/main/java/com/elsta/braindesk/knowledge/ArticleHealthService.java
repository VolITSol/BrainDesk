package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.entity.*;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.qute.TemplateData;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.LocalDateTime;
import java.util.*;

/**
 * "Veraltetes Wissen erkennen": an article is flagged for review when
 * <ul>
 *   <li>people read it and still open an incident about the same topic shortly afterwards
 *       ({@code TICKET_AFTER_READ}),</li>
 *   <li>readers click "Hat nicht geholfen" ({@code NOT_HELPFUL}),</li>
 *   <li>it contains screenshots and has not been touched for a year ({@code SCREENSHOTS_OUTDATED}).</li>
 * </ul>
 * Signals older than the last review ("Ist aktuell") are ignored.
 */
@ApplicationScoped
public class ArticleHealthService {

    public static final String TICKET_AFTER_READ = "TICKET_AFTER_READ";
    public static final String NOT_HELPFUL = "NOT_HELPFUL";
    public static final String SCREENSHOTS_OUTDATED = "SCREENSHOTS_OUTDATED";

    @Inject
    EntityManager em;

    @Inject
    SemanticSearch search;

    @Inject
    SpaceService spaces;

    @ConfigProperty(name = "braindesk.kb.review-after", defaultValue = "3")
    int reviewAfter;

    @ConfigProperty(name = "braindesk.kb.read-window-hours", defaultValue = "24")
    int readWindowHours;

    @ConfigProperty(name = "braindesk.kb.screenshot-max-age-days", defaultValue = "365")
    int screenshotMaxAgeDays;

    @TemplateData
    public record SignalCount(String kind, long count) {
    }

    @TemplateData
    public record TicketRef(long id, String ticketNumber, String title, LocalDateTime createdAt) {
    }

    void onStart(@Observes StartupEvent ev) {
        // the screenshot age check depends on the date only -> evaluate once per start
        QuarkusTransaction.requiringNew().run(() ->
                em.createQuery("select a from KnowledgeArticle a", KnowledgeArticle.class).getResultList()
                        .forEach(this::evaluate));
    }

    /** Remembers who read which article (input for {@link #onTicketCreated}). Runs inside a transaction. */
    public void recordView(Long articleId, AppUser user) {
        if (user == null) {
            return;
        }
        em.createNativeQuery("insert into kb_article_view (article_id, user_id) values (:a, :u)")
                .setParameter("a", articleId).setParameter("u", user.id).executeUpdate();
    }

    /**
     * A new incident: did the creator read an article about this topic shortly before? Then the article did not
     * help. Runs inside the creating transaction, after the ticket embedding was written.
     */
    public void onTicketCreated(Ticket t) {
        if (t.type != TicketType.INCIDENT) {
            return;
        }
        LocalDateTime since = LocalDateTime.now().minusHours(readWindowHours);
        @SuppressWarnings("unchecked")
        List<Object[]> views = em.createNativeQuery("""
                        select article_id, max(viewed_at) from kb_article_view
                        where user_id = :u and viewed_at >= :since group by article_id
                        """)
                .setParameter("u", t.creator.id).setParameter("since", since).getResultList();
        if (views.isEmpty()) {
            return;
        }
        Set<Long> related = new HashSet<>();
        KnowledgeSpace it = spaces.itSpace();
        if (search.isAvailable() && it != null) {
            // tickets go to IT (phase 1): only IT articles can be "read and still opened a ticket"
            search.articlesForTicket(t.id, it.id, 3).forEach(h -> related.add(h.articleId()));
        }
        for (Object[] v : views) {
            long articleId = ((Number) v[0]).longValue();
            LocalDateTime viewedAt = v[1] instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) v[1];
            // with semantic search: article must be among the 3 closest to the ticket;
            // without: only count views within the last two hours
            boolean relevant = search.isAvailable() ? related.contains(articleId)
                    : viewedAt.isAfter(LocalDateTime.now().minusHours(2));
            if (relevant) {
                addSignal(articleId, TICKET_AFTER_READ, t.creator, t);
            }
        }
    }

    @Transactional
    public int markNotHelpful(Long articleId, AppUser user) {
        KnowledgeArticle a = em.find(KnowledgeArticle.class, articleId);
        if (a == null) {
            throw new jakarta.ws.rs.NotFoundException();
        }
        a.notHelpfulCount++;
        addSignal(articleId, NOT_HELPFUL, user, null);
        return a.notHelpfulCount;
    }

    /** IT confirms the article is current: clears the flag, older signals no longer count. */
    @Transactional
    public void confirmCurrent(Long articleId) {
        KnowledgeArticle a = em.find(KnowledgeArticle.class, articleId);
        if (a != null) {
            a.reviewedAt = LocalDateTime.now();
            a.needsReview = false;
            a.reviewReason = null;
            a.reviewDue = java.time.LocalDate.now().plusMonths(12);
        }
    }

    /** Flagged articles and articles past their review date, in the given spaces (the editor's spaces). */
    public List<KnowledgeArticle> needingReview(Collection<Long> spaceIds) {
        if (spaceIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("select a from KnowledgeArticle a where a.space.id in :spaces and " + DUE
                        + " order by a.space.sortOrder, a.title", KnowledgeArticle.class)
                .setParameter("spaces", spaceIds).setParameter("today", java.time.LocalDate.now()).getResultList();
    }

    public long countNeedingReview(Collection<Long> spaceIds) {
        if (spaceIds.isEmpty()) {
            return 0;
        }
        return em.createQuery("select count(a) from KnowledgeArticle a where a.space.id in :spaces and " + DUE, Long.class)
                .setParameter("spaces", spaceIds).setParameter("today", java.time.LocalDate.now()).getSingleResult();
    }

    private static final String DUE = "(a.needsReview = true or (a.reviewDue is not null and a.reviewDue <= :today))";

    /** Signal counts since the last review, per kind. */
    public List<SignalCount> signalCounts(KnowledgeArticle a) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                        select kind, count(*) from kb_article_signal
                        where article_id = :a and created_at > :since group by kind order by kind
                        """)
                .setParameter("a", a.id).setParameter("since", signalsSince(a)).getResultList();
        return rows.stream().map(r -> new SignalCount((String) r[0], ((Number) r[1]).longValue())).toList();
    }

    /** Tickets that were opened after reading the article (since the last review). */
    public List<TicketRef> ticketsAfterRead(KnowledgeArticle a) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                        select t.id, t.ticket_number, t.title, t.created_at from kb_article_signal s
                        join ticket t on t.id = s.ticket_id
                        where s.article_id = :a and s.kind = 'TICKET_AFTER_READ' and s.created_at > :since
                        order by t.created_at desc limit 10
                        """)
                .setParameter("a", a.id).setParameter("since", signalsSince(a)).getResultList();
        return rows.stream().map(r -> new TicketRef(((Number) r[0]).longValue(), (String) r[1], (String) r[2],
                r[3] instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) r[3])).toList();
    }

    /** Recomputes the review flag of an article. */
    public void evaluate(KnowledgeArticle a) {
        List<String> reasons = new ArrayList<>();
        Map<String, Long> counts = new HashMap<>();
        signalCounts(a).forEach(c -> counts.put(c.kind(), c.count()));
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        if (total >= reviewAfter) {
            if (counts.getOrDefault(TICKET_AFTER_READ, 0L) > 0) {
                reasons.add(TICKET_AFTER_READ);
            }
            if (counts.getOrDefault(NOT_HELPFUL, 0L) > 0) {
                reasons.add(NOT_HELPFUL);
            }
        }
        LocalDateTime lastTouched = a.reviewedAt != null && a.reviewedAt.isAfter(a.updatedAt) ? a.reviewedAt : a.updatedAt;
        if (a.contentMarkdown != null && a.contentMarkdown.contains("![")
                && lastTouched.isBefore(LocalDateTime.now().minusDays(screenshotMaxAgeDays))) {
            reasons.add(SCREENSHOTS_OUTDATED);
        }
        a.needsReview = !reasons.isEmpty();
        a.reviewReason = reasons.isEmpty() ? null : String.join(",", reasons);
    }

    private void addSignal(long articleId, String kind, AppUser user, Ticket ticket) {
        em.createNativeQuery("insert into kb_article_signal (article_id, kind, user_id, ticket_id) values (:a, :k, cast(:u as bigint), cast(:t as bigint))")
                .setParameter("a", articleId)
                .setParameter("k", kind)
                .setParameter("u", user == null ? null : user.id)
                .setParameter("t", ticket == null ? null : ticket.id)
                .executeUpdate();
        evaluate(em.find(KnowledgeArticle.class, articleId));
    }

    private LocalDateTime signalsSince(KnowledgeArticle a) {
        LocalDateTime window = LocalDateTime.now().minusDays(90);
        return a.reviewedAt != null && a.reviewedAt.isAfter(window) ? a.reviewedAt : window;
    }
}

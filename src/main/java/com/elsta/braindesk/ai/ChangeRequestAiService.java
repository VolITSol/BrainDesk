package com.elsta.braindesk.ai;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.TicketAttachmentRepository;
import com.elsta.braindesk.repository.TicketCommentRepository;
import com.elsta.braindesk.repository.TicketRepository;
import com.elsta.braindesk.service.TicketWorkflow;
import com.elsta.braindesk.service.TimelineService;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * AI agent pipeline for change requests ("idiotensicherer Modus"):
 * <ol>
 *   <li>collects the free text, the conversation so far and attached images (sketch / screenshot)</li>
 *   <li>lets a vision LLM (or the mock analyzer) assess whether IT can work with it</li>
 *   <li>either posts 1–3 friendly follow-up questions ({@code DRAFT_AI_REVIEW}) or stores a
 *       structured specification and moves the ticket to {@code PENDING_APPROVAL}</li>
 * </ol>
 * The LLM call runs outside of any DB transaction.
 */
@ApplicationScoped
public class ChangeRequestAiService {

    private static final Logger LOG = Logger.getLogger(ChangeRequestAiService.class);
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    public enum Outcome { QUESTIONS_ASKED, SUBMITTED, SKIPPED }

    @Inject
    TicketRepository tickets;

    @Inject
    TicketCommentRepository comments;

    @Inject
    TicketAttachmentRepository attachments;

    @Inject
    TimelineService timeline;

    @Inject
    TicketWorkflow workflow;

    @Inject
    AiSettings settings;

    @Inject
    LlmChangeRequestAnalyzer llm;

    @Inject
    MockChangeRequestAnalyzer mock;

    public Outcome evaluate(Long ticketId) {
        ChangeRequestContext ctx = QuarkusTransaction.requiringNew().call(() -> buildContext(ticketId));
        if (ctx == null) {
            return Outcome.SKIPPED;
        }

        ChangeRequestAssessment result;
        String fallbackReason = null;
        if (settings.isLive()) {
            try {
                result = llm.assess(ctx);
            } catch (Exception e) {
                LOG.warnf(e, "AI analysis for %s failed – falling back to rule based analyzer", ctx.ticketNumber());
                fallbackReason = e.getClass().getSimpleName() + ": " + e.getMessage();
                result = mock.assess(ctx);
            }
        } else {
            result = mock.assess(ctx);
        }

        ChangeRequestAssessment finalResult = result;
        String finalFallback = fallbackReason;
        return QuarkusTransaction.requiringNew().call(() -> apply(ticketId, ctx, finalResult, finalFallback));
    }

    ChangeRequestContext buildContext(Long ticketId) {
        Ticket t = tickets.findById(ticketId);
        if (t == null || t.type != TicketType.CHANGE_REQUEST || t.status != TicketStatus.DRAFT_AI_REVIEW) {
            return null;
        }
        List<ChangeRequestContext.Message> conversation = new ArrayList<>();
        for (TicketComment c : comments.timeline(ticketId, false)) {
            if (c.kind == CommentKind.AI_QUESTION || c.kind == CommentKind.AI_SPEC) {
                conversation.add(new ChangeRequestContext.Message(ChangeRequestContext.Speaker.AI_AGENT, c.body));
            } else if (c.kind == CommentKind.COMMENT) {
                boolean requester = c.author != null && c.author.id.equals(t.creator.id);
                conversation.add(new ChangeRequestContext.Message(
                        requester ? ChangeRequestContext.Speaker.REQUESTER : ChangeRequestContext.Speaker.OTHER, c.body));
            }
        }
        List<ChangeRequestContext.Image> images = attachments.visionImages(ticketId, 3).stream()
                .filter(a -> a.data != null && a.data.length <= MAX_IMAGE_BYTES)
                .map(a -> new ChangeRequestContext.Image(a.contentType, Base64.getEncoder().encodeToString(a.data),
                        a.filename, a.source == AttachmentSource.SKETCH))
                .toList();
        return new ChangeRequestContext(t.ticketNumber, t.creator.getFirstName(), t.location.label,
                t.creator.department, t.description, conversation, images, t.aiClarificationRound,
                settings.getMaxClarificationRounds());
    }

    Outcome apply(Long ticketId, ChangeRequestContext ctx, ChangeRequestAssessment r, String fallbackReason) {
        Ticket t = tickets.findById(ticketId);
        if (t == null || t.status != TicketStatus.DRAFT_AI_REVIEW) {
            return Outcome.SKIPPED; // already handled concurrently
        }
        t.aiClarificationRound++;
        if (fallbackReason != null) {
            TicketComment note = timeline.system(t, "KI-Dienst nicht erreichbar – regelbasierte Analyse verwendet ("
                    + abbreviate(fallbackReason, 180) + ")");
            note.internal = true;
        }

        List<String> questions = r.questions() == null ? List.of()
                : r.questions().stream().filter(q -> q != null && !q.isBlank()).limit(3).toList();
        boolean mustFinish = ctx.lastRound();

        if (!r.clear() && !questions.isEmpty() && !mustFinish) {
            String body = (r.message() == null || r.message().isBlank()
                    ? "Danke für deine Nachricht! Damit die IT genau versteht, was du brauchst, habe ich noch kurze Fragen:"
                    : r.message().trim())
                    + "\n\n"
                    + IntStream.range(0, questions.size())
                    .mapToObj(i -> (i + 1) + ". " + questions.get(i).trim())
                    .collect(Collectors.joining("\n"));
            timeline.ai(t, CommentKind.AI_QUESTION, body);
            return Outcome.QUESTIONS_ASKED;
        }

        ChangeRequestAssessment.Spec spec = r.spec() != null ? r.spec()
                : new ChangeRequestAssessment.Spec(null, t.description, null, null, null);
        String markdown = spec.toMarkdown();
        if (r.imageInsights() != null && !r.imageInsights().isBlank()) {
            markdown += "\n\n### Erkenntnisse aus Skizze / Screenshot\n" + r.imageInsights().trim();
        }
        t.aiStructuredSpec = markdown;
        if (r.title() != null && !r.title().isBlank()) {
            t.title = abbreviate(r.title().trim(), 200);
        }
        if (t.businessJustification == null && spec.expectedBenefit() != null) {
            t.businessJustification = spec.expectedBenefit();
        }
        String approverName = t.creator.manager != null ? t.creator.manager.name : "die IT";
        String message = r.message() == null || r.message().isBlank()
                ? "Super, jetzt ist alles klar! Ich habe ein strukturiertes Lastenheft erstellt."
                : r.message().trim();
        timeline.ai(t, CommentKind.AI_SPEC, message + "\n\nDas Lastenheft siehst du rechts. Weitergeleitet an: " + approverName + ".");
        workflow.submitForApproval(t);
        return Outcome.SUBMITTED;
    }

    private static String abbreviate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}

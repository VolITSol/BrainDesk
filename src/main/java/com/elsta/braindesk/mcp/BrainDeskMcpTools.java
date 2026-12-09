package com.elsta.braindesk.mcp;

import com.elsta.braindesk.ai.ChangeRequestAiService;
import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.i18n.Lang;
import com.elsta.braindesk.knowledge.SemanticSearch;
import com.elsta.braindesk.repository.KnowledgeArticleRepository.Scope;
import com.elsta.braindesk.repository.TicketCommentRepository;
import com.elsta.braindesk.repository.TicketRepository;
import com.elsta.braindesk.request.RequestCategory;
import com.elsta.braindesk.security.AccessPolicy;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.security.SpaceAccess;
import com.elsta.braindesk.security.VisibilityFilter;
import com.elsta.braindesk.service.KnowledgeService;
import com.elsta.braindesk.service.TicketService;
import com.elsta.braindesk.service.TimelineService;
import com.elsta.braindesk.service.WorkflowException;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import io.quarkiverse.mcp.server.ToolCallException;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.inject.Inject;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Supplier;

/**
 * MCP interface ("Model Context Protocol") under {@code /mcp}: other AI assistants in the company (Copilot,
 * Claude …) search the knowledge and work with tickets – always on behalf of the person whose personal access
 * token they use, and with exactly that person's permissions.
 * <ul>
 *   <li>Confidential articles are never returned (their content must not go to an AI service).</li>
 *   <li>Internal IT notes are never returned.</li>
 *   <li>Writing (tickets, comments, ideas) needs a token with write permission; every entry is labelled in the
 *       timeline as created via the assistant (EU AI Act: transparency).</li>
 * </ul>
 * Answers are Markdown in the language chosen when the token was created.
 */
public class BrainDeskMcpTools {

    private static final Logger LOG = Logger.getLogger(BrainDeskMcpTools.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Inject
    CurrentUser currentUser;

    @Inject
    SpaceAccess spaceAccess;

    @Inject
    KnowledgeService knowledge;

    @Inject
    SemanticSearch semantic;

    @Inject
    TicketRepository tickets;

    @Inject
    TicketCommentRepository comments;

    @Inject
    TicketService ticketService;

    @Inject
    TimelineService timeline;

    @Inject
    AccessPolicy policy;

    @Inject
    ChangeRequestAiService changeRequestAi;

    /** e.g. https://braindesk.elsta.com (env BRAINDESK_PUBLIC_URL); empty = relative links / request host */
    @ConfigProperty(name = "braindesk.public-url")
    java.util.Optional<String> publicUrl;

    // ------------------------------------------------------------------ knowledge

    @Tool(name = "search_knowledge",
            description = """
                    Searches the BrainDesk knowledge base of the ELSTA group (IT how-tos, quality, HR and other \
                    knowledge spaces) and returns the best matching passages plus a list of matching articles. \
                    Use this FIRST for any question about IT problems, internal processes or "how do I …" at ELSTA, \
                    and before creating a ticket. Works across languages (German, English, Slovenian, Bosnian). \
                    Cite the article links in your answer.""",
            annotations = @Tool.Annotations(title = "Wissen durchsuchen", readOnlyHint = true, openWorldHint = false))
    public String searchKnowledge(
            @ToolArg(description = "The question or keywords, in any language, e.g. 'VPN verbindet nicht' or 'printer offline'") String query) {
        return run(false, () -> {
            String q = query == null ? "" : query.trim();
            if (q.length() < 2) {
                throw new ToolCallException(I18n.t("mcp.error.queryTooShort"));
            }
            VisibilityFilter f = assistantFilter();
            List<SemanticSearch.ChunkHit> passages = semantic.isAvailable()
                    ? semantic.chunksForQuery(q, 8, f).stream().limit(5).toList() : List.of();
            List<KnowledgeArticle> articles = knowledge.search(q, Scope.ALL, f).stream().limit(8).toList();

            StringBuilder sb = new StringBuilder();
            if (passages.isEmpty() && articles.isEmpty()) {
                return sb.append(I18n.t("mcp.kb.nothingFound", q)).toString();
            }
            if (!passages.isEmpty()) {
                sb.append("## ").append(I18n.t("mcp.kb.passages")).append("\n\n");
                int n = 1;
                for (SemanticSearch.ChunkHit h : passages) {
                    sb.append("### [").append(n++).append("] ").append(h.articleTitle());
                    if (h.heading() != null) {
                        sb.append(" – ").append(h.heading());
                    }
                    sb.append("\n").append(I18n.t("mcp.kb.source")).append(": article_id ").append(h.articleId())
                            .append(", ").append(url("/kb/" + h.articleId())).append("\n\n")
                            .append(h.content().trim()).append("\n\n");
                }
            }
            if (!articles.isEmpty()) {
                sb.append("## ").append(I18n.t("mcp.kb.articles")).append("\n\n");
                for (KnowledgeArticle a : articles) {
                    sb.append("- **").append(a.title).append("** (article_id ").append(a.id).append(", ")
                            .append(a.space.getName()).append(" / ").append(a.category.getLabel()).append(") – ")
                            .append(a.summary == null ? "" : a.summary.trim()).append(" ")
                            .append(url("/kb/" + a.id)).append("\n");
                }
                sb.append("\n").append(I18n.t("mcp.kb.readHint")).append("\n");
            }
            return sb.toString();
        });
    }

    @Tool(name = "get_article",
            description = "Returns the full text (Markdown) of one knowledge article by its article_id from search_knowledge.",
            annotations = @Tool.Annotations(title = "Artikel lesen", readOnlyHint = true, openWorldHint = false))
    public String getArticle(@ToolArg(description = "article_id from search_knowledge") long articleId) {
        return run(false, () -> {
            KnowledgeArticle a;
            try {
                a = knowledge.get(articleId);
            } catch (NotFoundException e) {
                throw new ToolCallException(I18n.t("mcp.error.articleNotFound", articleId));
            }
            // same answer for "does not exist", "not allowed" and "confidential": existence is not revealed
            if (a.visibility == Visibility.CONFIDENTIAL || !spaceAccess.canRead(a)) {
                throw new ToolCallException(I18n.t("mcp.error.articleNotFound", articleId));
            }
            StringBuilder sb = new StringBuilder();
            sb.append("# ").append(a.title).append("\n\n")
                    .append(a.space.getName()).append(" / ").append(a.category.getLabel())
                    .append(" · ").append(I18n.t("mcp.kb.updated")).append(" ").append(a.updatedAt.format(TS))
                    .append(" · ").append(url("/kb/" + a.id)).append("\n\n");
            if (a.needsReview) {
                sb.append("> ").append(I18n.t("mcp.kb.needsReview")).append("\n\n");
            }
            sb.append(a.contentMarkdown == null ? "" : a.contentMarkdown.trim()).append("\n");
            return sb.toString();
        });
    }

    // ------------------------------------------------------------------ tickets: read

    @Tool(name = "list_my_tickets",
            description = "Lists the tickets the signed-in person created or watches (newest activity first), with number, status and title.",
            annotations = @Tool.Annotations(title = "Meine Tickets", readOnlyHint = true, openWorldHint = false))
    public String listMyTickets(
            @ToolArg(description = "true = only open tickets (default), false = also resolved and rejected ones",
                    required = false, defaultValue = "true") boolean openOnly) {
        return run(false, () -> {
            List<Ticket> list = tickets.listByCreator(currentUser.get(), openOnly, 25);
            if (list.isEmpty()) {
                return I18n.t(openOnly ? "mcp.tickets.noneOpen" : "mcp.tickets.none");
            }
            StringBuilder sb = new StringBuilder("| ").append(I18n.t("mcp.col.number")).append(" | ")
                    .append(I18n.t("mcp.col.type")).append(" | ").append(I18n.t("mcp.col.status")).append(" | ")
                    .append(I18n.t("mcp.col.title")).append(" | ").append(I18n.t("mcp.col.updated")).append(" |\n|---|---|---|---|---|\n");
            for (Ticket t : list) {
                sb.append("| ").append(t.ticketNumber).append(" | ").append(t.type.getLabel()).append(" | ")
                        .append(t.status.getLabel()).append(" | ").append(cell(t.title)).append(" | ")
                        .append(t.updatedAt.format(TS)).append(" |\n");
            }
            return sb.toString();
        });
    }

    @Tool(name = "get_ticket",
            description = "Returns one ticket with status, description and its public conversation (comments and status changes).",
            annotations = @Tool.Annotations(title = "Ticket abrufen", readOnlyHint = true, openWorldHint = false))
    public String getTicket(@ToolArg(description = "Ticket number, e.g. ELSTA-2026-0042") String ticketNumber) {
        return run(false, () -> describe(viewable(ticketNumber), true));
    }

    // ------------------------------------------------------------------ tickets: write

    @Tool(name = "create_ticket",
            description = """
                    Creates a ticket for the signed-in person at the IT service desk of ELSTA. \
                    Use INCIDENT when something is broken or does not work, SERVICE_REQUEST when the person needs \
                    something (access, software, hardware) – a service request needs a business justification and \
                    is approved by the person's manager first. Search the knowledge base first and only create a \
                    ticket if it does not solve the problem; confirm title and description with the person before \
                    creating. Ideas for improvements go to submit_idea instead.""",
            annotations = @Tool.Annotations(title = "Ticket anlegen", readOnlyHint = false, destructiveHint = false,
                    idempotentHint = false, openWorldHint = false))
    public String createTicket(
            @ToolArg(description = "INCIDENT (something is broken) or SERVICE_REQUEST (something is needed)") String type,
            @ToolArg(description = "Short title, max. 200 characters, e.g. 'Drucker im Büro 2.14 druckt nicht'") String title,
            @ToolArg(description = "What happened / what is needed, with error messages, device, since when") String description,
            @ToolArg(description = "SERVICE_REQUEST only: why it is needed (benefit for the work)", required = false) String businessJustification,
            @ToolArg(description = "NORMAL (default) or HIGH (work is blocked)", required = false, defaultValue = "NORMAL") String priority) {
        return run(true, () -> {
            TicketType tt = parse(TicketType.class, type, "type");
            if (tt == TicketType.CHANGE_REQUEST) {
                throw new ToolCallException(I18n.t("mcp.error.useSubmitIdea"));
            }
            Priority p = priority == null || priority.isBlank() ? Priority.NORMAL : parse(Priority.class, priority, "priority");
            AppUser me = currentUser.get();
            Long id = QuarkusTransaction.joiningExisting().call(() -> {
                Ticket t = ticketService.create(new TicketService.NewTicket(tt, title, description, businessJustification,
                        p, tt == TicketType.SERVICE_REQUEST ? RequestCategory.OTHER : null, null, List.of()), me, List.of());
                label(t, "tl.viaAssistant.created", me);
                return t.id;
            });
            Ticket t = ticketService.get(id);
            LOG.infof("MCP: %s über \"%s\" von Benutzer #%d angelegt", t.ticketNumber, currentUser.tokenName(), me.id);
            return I18n.t("mcp.ticket.created", t.ticketNumber) + "\n\n" + describe(t, false);
        });
    }

    @Tool(name = "add_comment",
            description = "Adds a comment to a ticket the signed-in person can see, e.g. an answer to a question from IT or additional details.",
            annotations = @Tool.Annotations(title = "Ticket kommentieren", readOnlyHint = false, destructiveHint = false,
                    idempotentHint = false, openWorldHint = false))
    public String addComment(
            @ToolArg(description = "Ticket number, e.g. ELSTA-2026-0042") String ticketNumber,
            @ToolArg(description = "The comment text (Markdown allowed)") String text) {
        return run(true, () -> {
            Ticket t = viewable(ticketNumber);
            AppUser me = currentUser.get();
            if (text == null || text.isBlank()) {
                throw new ToolCallException(I18n.t("error.comment.empty"));
            }
            boolean reevaluate = QuarkusTransaction.joiningExisting().call(() -> {
                boolean r = ticketService.addComment(t.id, me, text, false, List.of());
                label(ticketService.get(t.id), "tl.viaAssistant.comment", me);
                return r;
            });
            if (reevaluate) {
                // the person answered the AI agent's questions about an idea -> evaluate again
                changeRequestAi.evaluate(t.id);
            }
            tickets.getEntityManager().clear(); // the ticket was read before the change -> read it fresh
            return I18n.t("mcp.comment.added", t.ticketNumber) + "\n\n" + describe(ticketService.get(t.id), true);
        });
    }

    @Tool(name = "submit_idea",
            description = """
                    Submits an idea or change request (improvement of a process, an application or a workflow) on \
                    behalf of the signed-in person. BrainDesk's own AI agent then structures it into a requirement \
                    specification and may ask questions, which the person answers with add_comment. \
                    Describe the current situation, the problem and the wished result in the person's words.""",
            annotations = @Tool.Annotations(title = "Idee einreichen", readOnlyHint = false, destructiveHint = false,
                    idempotentHint = false, openWorldHint = false))
    public String submitIdea(@ToolArg(description = "The idea in free text: what is today, what bothers, what should be better") String text) {
        return run(true, () -> {
            AppUser me = currentUser.get();
            Long id = QuarkusTransaction.joiningExisting().call(() -> {
                Ticket t = ticketService.createChangeRequest(text, me, List.of(), null, List.of());
                label(t, "tl.viaAssistant.created", me);
                return t.id;
            });
            changeRequestAi.evaluate(id);
            Ticket t = ticketService.get(id);
            return I18n.t("mcp.idea.created", t.ticketNumber) + "\n\n" + describe(t, true);
        });
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Runs a tool in the token's language, checks the token's permission and turns business errors into
     * tool errors the assistant can show to the person.
     */
    private String run(boolean write, Supplier<String> body) {
        if (!currentUser.viaToken()) {
            // the endpoint is token-only; a browser session must not drive it
            throw new ToolCallException("BrainDesk MCP: personal access token required");
        }
        Lang lang = Objects.requireNonNullElse(currentUser.tokenLang(), Lang.DE);
        String[] out = new String[1];
        I18n.with(lang, () -> {
            if (write && !currentUser.tokenCanWrite()) {
                throw new ToolCallException(I18n.t("mcp.error.readOnly"));
            }
            try {
                out[0] = body.get();
            } catch (ToolCallException e) {
                throw e;
            } catch (WorkflowException | IllegalArgumentException | ForbiddenException e) {
                throw new ToolCallException(e.getMessage());
            } catch (NotFoundException e) {
                throw new ToolCallException(I18n.t("mcp.error.notFound"));
            }
        });
        return out[0];
    }

    private VisibilityFilter assistantFilter() {
        return VisibilityFilter.forAssistant(spaceAccess.viewer());
    }

    private Ticket viewable(String ticketNumber) {
        String nr = ticketNumber == null ? "" : ticketNumber.trim().toUpperCase(Locale.ROOT);
        Ticket t = tickets.findByNumber(nr).orElse(null);
        if (t == null || !policy.canView(t, currentUser.get())) {
            throw new ToolCallException(I18n.t("mcp.error.ticketNotFound", nr));
        }
        return t;
    }

    /** Ticket as Markdown; with the public timeline (never internal notes). */
    private String describe(Ticket t, boolean withTimeline) {
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(t.ticketNumber).append(": ").append(t.title).append("\n\n")
                .append("- ").append(I18n.t("mcp.col.type")).append(": ").append(t.type.getLabel())
                .append(t.requestCategory != null ? " (" + t.requestCategory.getLabel() + ")" : "").append("\n")
                .append("- ").append(I18n.t("mcp.col.status")).append(": ").append(t.status.getLabel()).append("\n")
                .append("- ").append(I18n.t("mcp.ticket.priority")).append(": ").append(t.priority.getLabel()).append("\n")
                .append("- ").append(I18n.t("mcp.ticket.creator")).append(": ").append(t.creator.name)
                .append(", ").append(t.location.label).append("\n");
        if (t.approver != null && t.status == TicketStatus.PENDING_APPROVAL) {
            sb.append("- ").append(I18n.t("mcp.ticket.approver")).append(": ").append(t.approver.name).append("\n");
        }
        if (t.assignee != null) {
            sb.append("- ").append(I18n.t("mcp.ticket.assignee")).append(": ").append(t.assignee.name).append("\n");
        }
        sb.append("- ").append(I18n.t("mcp.ticket.createdAt")).append(": ").append(t.createdAt.format(TS)).append("\n")
                .append("- Link: ").append(url("/tickets/" + t.id)).append("\n\n")
                .append(t.description.trim()).append("\n");
        if (t.businessJustification != null) {
            sb.append("\n**").append(I18n.t("mcp.ticket.justification")).append(":** ").append(t.businessJustification).append("\n");
        }
        if (t.rejectionReason != null) {
            sb.append("\n**").append(I18n.t("mcp.ticket.rejection")).append(":** ").append(t.rejectionReason).append("\n");
        }
        if (t.aiStructuredSpec != null && !t.aiStructuredSpec.isBlank()) {
            sb.append("\n## ").append(I18n.t("mcp.ticket.spec")).append("\n\n").append(t.aiStructuredSpec.trim()).append("\n");
        }
        if (withTimeline) {
            List<TicketComment> entries = comments.timeline(t.id, false);
            if (!entries.isEmpty()) {
                sb.append("\n## ").append(I18n.t("mcp.ticket.timeline")).append("\n\n");
                for (TicketComment c : entries) {
                    sb.append("- ").append(c.createdAt.format(TS)).append(" · ").append(c.getAuthorName());
                    if (c.isAiQuestion()) {
                        sb.append(" (").append(I18n.t("mcp.ticket.aiQuestion")).append(")");
                    }
                    sb.append(": ").append(c.getText().trim().replace("\n", "\n  ")).append("\n");
                }
            }
        }
        return sb.toString();
    }

    /** Timeline entry: this was done by an AI assistant on behalf of the person (EU AI Act transparency). */
    private void label(Ticket t, String key, AppUser me) {
        String name = Objects.requireNonNullElse(currentUser.tokenName(), "?").replaceFirst("^[@~]+", "");
        timeline.system(t, I18n.stored(key, name, me.name));
    }

    private <E extends Enum<E>> E parse(Class<E> type, String value, String arg) {
        try {
            return Enum.valueOf(type, value == null ? "" : value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ToolCallException(I18n.t("mcp.error.badValue", arg, value,
                    String.join(", ", Arrays.stream(type.getEnumConstants()).map(Enum::name).toList())));
        }
    }

    private String url(String path) {
        String base = publicUrl.orElse("").trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + path;
    }

    private static String cell(String s) {
        return s.replace("|", "\\|").replace("\n", " ");
    }
}

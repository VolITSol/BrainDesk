package com.elsta.braindesk.resource;

import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.entity.Ticket;
import com.elsta.braindesk.repository.TicketRepository;
import com.elsta.braindesk.security.AccessPolicy;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.service.KnowledgeService;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Read-only JSON API for integrations (Teams bots, dashboards, Power Automate …). Authentication: browser session
 * or a personal access token ({@code Authorization: Bearer bd_…}, see {@code /account/tokens}).
 * Documented via OpenAPI at {@code /q/swagger-ui}.
 */
@Path("/api/v1")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "BrainDesk API")
public class ApiResource {

    @Inject
    TicketRepository tickets;

    @Inject
    KnowledgeService knowledge;

    @Inject
    CurrentUser currentUser;

    @Inject
    AccessPolicy policy;

    @Inject
    com.elsta.braindesk.security.SpaceAccess spaceAccess;

    public record TicketDto(String ticketNumber, String type, String status, String priority, String title,
                            String location, String creator, String approver, String assignee,
                            String aiStructuredSpec, LocalDateTime createdAt, LocalDateTime updatedAt) {
        static TicketDto of(Ticket t) {
            return new TicketDto(t.ticketNumber, t.type.name(), t.status.name(), t.priority.name(), t.title,
                    t.location.name(), t.creator.name, t.approver == null ? null : t.approver.name,
                    t.assignee == null ? null : t.assignee.name, t.aiStructuredSpec, t.createdAt, t.updatedAt);
        }
    }

    public record ArticleDto(Long id, String title, String space, String category, String summary, String url) {
        static ArticleDto of(KnowledgeArticle a) {
            return new ArticleDto(a.id, a.title, a.space.slug, a.category.getLabel(), a.summary, "/kb/" + a.id);
        }
    }

    @GET
    @Path("tickets/{ticketNumber}")
    @Operation(summary = "Ticket anhand der Ticketnummer (z. B. ELSTA-2026-0001)")
    public TicketDto ticket(@RestPath String ticketNumber) {
        Ticket t = tickets.findByNumber(ticketNumber).orElseThrow(NotFoundException::new);
        policy.requireView(t, currentUser.get());
        return TicketDto.of(t);
    }

    @GET
    @Path("kb/search")
    @Operation(summary = "Suche in allen Wissensbereichen (nur Artikel, die die angemeldete Person lesen darf)")
    public List<ArticleDto> searchKb(@RestQuery String q) {
        // with a personal access token the caller is an AI assistant or integration: never confidential articles
        var filter = currentUser.viaToken()
                ? com.elsta.braindesk.security.VisibilityFilter.forAssistant(spaceAccess.viewer())
                : spaceAccess.filter();
        return knowledge.search(q, com.elsta.braindesk.repository.KnowledgeArticleRepository.Scope.ALL, filter)
                .stream().map(ArticleDto::of).toList();
    }
}

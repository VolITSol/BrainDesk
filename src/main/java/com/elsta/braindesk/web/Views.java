package com.elsta.braindesk.web;

import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.AttachmentInfo;
import com.elsta.braindesk.service.WorkflowAction;
import io.quarkus.qute.TemplateData;

import java.util.ArrayList;
import java.util.List;

/** View models handed to the Qute templates. */
public final class Views {

    private Views() {
    }

    @TemplateData
    public record CategoryCount(KbCategory category, long count) {
    }

    @TemplateData
    public record SpaceCount(KnowledgeSpace space, long count) {
    }

    /** Knowledge base start / space page: spaces, the selected space's categories and the hits. */
    @TemplateData
    public record KbIndexView(List<SpaceCount> spaces, KnowledgeSpace space, List<CategoryCount> categories,
                              KbCategory category, List<KnowledgeArticle> articles, String q) {
    }

    /**
     * Article editor. {@code suggestion != null}: publishing a draft proposed from resolved tickets;
     * otherwise {@code form.id == null} creates a new article, else edits one.
     *
     * @param categories categories of all spaces the editor may write in, tree order per space
     */
    @TemplateData
    public record KbEditView(com.elsta.braindesk.knowledge.ArticleForm form,
                             com.elsta.braindesk.entity.KbSuggestion suggestion, String error,
                             List<KbCategory> categories, List<AppUser> people, List<EntraGroup> groups,
                             Visibility[] visibilities, Location[] locations) {
    }

    @TemplateData
    public record ArticleReview(KnowledgeArticle article,
                                List<com.elsta.braindesk.knowledge.ArticleHealthService.SignalCount> signals,
                                List<com.elsta.braindesk.knowledge.ArticleHealthService.TicketRef> tickets) {
    }

    /** @param itEditor drafts from resolved tickets are only shown to the IT editorial team */
    @TemplateData
    public record KbMaintenanceView(List<com.elsta.braindesk.entity.KbSuggestion> suggestions,
                                    List<ArticleReview> reviews, boolean semanticAvailable, boolean itEditor,
                                    List<KnowledgeSpace> spaces) {
    }

    /** Administration overview: spaces the person may manage and (platform admins) the Entra groups. */
    @TemplateData
    public record AdminView(List<KnowledgeSpace> spaces, List<EntraGroup> groups, boolean admin, String error) {
    }

    /** One space's settings, roles and categories. */
    @TemplateData
    public record AdminSpaceView(KnowledgeSpace space, boolean isNew, List<SpaceRoleAssignment> roles,
                                 List<KbCategory> categories, List<AppUser> people, List<EntraGroup> groups,
                                 SpaceRole[] spaceRoles, Visibility[] visibilities, boolean admin, String error,
                                 Long editCategory) {
    }

    @TemplateData
    public record ItStats(long open, long approved, long inProgress, long pendingApproval, long aiReview) {
        public long getQueue() {
            return open + approved;
        }
    }

    @TemplateData
    public record HomeView(AppUser user, List<Ticket> myOpen, List<KnowledgeArticle> popular,
                           List<SpaceCount> spaces, List<Ticket> pendingApprovals, ItStats itStats,
                           List<Ticket> itQueue) {
    }

    @TemplateData
    public record TicketListView(String heading, boolean itMode, List<Ticket> tickets, String status, String type,
                                 String location, String q, boolean mine) {
        public TicketStatus[] getStatuses() {
            return TicketStatus.values();
        }

        public TicketType[] getTypes() {
            return TicketType.values();
        }

        public Location[] getLocations() {
            return Location.values();
        }
    }

    @TemplateData
    public record TimelineEntry(TicketComment comment, List<AttachmentInfo> attachments) {
    }

    @TemplateData
    public record Step(String label, String state) {
        public boolean isDone() {
            return "done".equals(state);
        }

        public boolean isCurrent() {
            return "current".equals(state);
        }

        public boolean isFailed() {
            return "failed".equals(state);
        }
    }

    @TemplateData
    public record TicketDetailView(Ticket ticket, List<TimelineEntry> timeline, List<AttachmentInfo> originalAttachments,
                                   List<Step> steps, List<WorkflowAction> actions, String specHtml,
                                   boolean canApprove, boolean canComment, boolean canInternal, boolean isCreator,
                                   boolean isIt, boolean awaitingRequester, String aiEngine,
                                   List<com.elsta.braindesk.request.RequestFormService.Section> requestSections,
                                   List<TicketApproval> approvals, List<AppUser> watchers,
                                   List<AppUser> watcherCandidates, boolean canManageWatchers, boolean isWatcher) {
        /** Stage currently waiting for a decision (null if none). */
        public TicketApproval getCurrentApproval() {
            return approvals.stream().filter(a -> a.decision == ApprovalDecision.PENDING).findFirst().orElse(null);
        }

        public boolean isMultiStage() {
            return approvals.size() > 1;
        }
    }

    @TemplateData
    /** @param stageInfo ticket id -> e.g. "Stufe 2 von 2 · Geschäftsführung" (multi-stage approvals only) */
    public record ApprovalsView(List<Ticket> pending, List<Ticket> decided, java.util.Map<Long, String> stageInfo) {
    }

    /** Status stepper for the ticket detail page. */
    public static List<Step> steps(Ticket t) {
        List<TicketStatus> flow = switch (t.type) {
            case INCIDENT -> List.of(TicketStatus.OPEN, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED);
            case SERVICE_REQUEST -> List.of(TicketStatus.PENDING_APPROVAL, TicketStatus.APPROVED,
                    TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED);
            case CHANGE_REQUEST -> List.of(TicketStatus.DRAFT_AI_REVIEW, TicketStatus.PENDING_APPROVAL,
                    TicketStatus.APPROVED, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED);
        };
        List<Step> steps = new ArrayList<>();
        if (t.status == TicketStatus.REJECTED) {
            for (TicketStatus s : flow) {
                if (s == TicketStatus.APPROVED) {
                    steps.add(new Step(TicketStatus.REJECTED.getLabel(), "failed"));
                    break;
                }
                steps.add(new Step(label(t.type, s), "done"));
            }
            return steps;
        }
        TicketStatus effective = (t.status == TicketStatus.OPEN && t.type != TicketType.INCIDENT)
                ? TicketStatus.APPROVED : t.status;
        int current = flow.indexOf(effective);
        for (int i = 0; i < flow.size(); i++) {
            String state;
            if (i < current || (i == current && t.status == TicketStatus.RESOLVED)) {
                state = "done";
            } else if (i == current) {
                state = "current";
            } else {
                state = "todo";
            }
            steps.add(new Step(label(t.type, flow.get(i)), state));
        }
        return steps;
    }

    private static String label(TicketType type, TicketStatus s) {
        return switch (s) {
            case OPEN -> type == TicketType.INCIDENT ? I18n.t("step.reported") : I18n.t("step.inQueue");
            case APPROVED -> I18n.t("status.APPROVED");
            case PENDING_APPROVAL -> I18n.t("step.approval");
            default -> s.getLabel();
        };
    }

    /**
     * "Zugang für KI-Assistenten": the person's access tokens; {@code newToken} is the clear-text token right after
     * creating it (shown exactly once).
     */
    @TemplateData
    public record AccessTokensView(List<ApiToken> tokens, ApiToken created, String newToken, String error,
                                   String name, String mcpUrl, List<Integer> lifetimes) {
    }
}

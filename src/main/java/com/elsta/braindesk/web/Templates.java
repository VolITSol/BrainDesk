package com.elsta.braindesk.web;

import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.entity.Ticket;
import com.elsta.braindesk.entity.TicketType;
import com.elsta.braindesk.request.RequestCategory;
import io.quarkus.qute.CheckedTemplate;
import io.quarkus.qute.TemplateInstance;

import java.util.List;

/**
 * Type-safe Qute templates (validated at build time). Files live in {@code src/main/resources/templates}.
 */
@CheckedTemplate
public class Templates {

    public static native TemplateInstance home(Views.HomeView v);

    /** Standalone page without navbar: signed out ({@code problem} null) or no usable account. */
    public static native TemplateInstance loggedOut(String problem);

    public static native TemplateInstance kbIndex(Views.KbIndexView v);

    public static native TemplateInstance kbResults(List<KnowledgeArticle> articles, String q);

    public static native TemplateInstance kbArticle(KnowledgeArticle article, String html, List<KnowledgeArticle> related,
                                                    List<com.elsta.braindesk.entity.ArticleAccess> acl);

    public static native TemplateInstance kbHelpful(int count);

    public static native TemplateInstance kbNotHelpful();

    public static native TemplateInstance kbAnswer(com.elsta.braindesk.knowledge.AnswerService.Answer answer);

    public static native TemplateInstance kbEdit(Views.KbEditView v);

    public static native TemplateInstance kbMaintenance(Views.KbMaintenanceView v);

    public static native TemplateInstance admin(Views.AdminView v);

    public static native TemplateInstance adminSpace(Views.AdminSpaceView v);

    public static native TemplateInstance ticketNew(TicketType type, String error, String title, String description,
                                                    String justification, RequestCategory[] categories,
                                                    RequestCategory selected, String requestData,
                                                    List<Long> watcherIds);

    public static native TemplateInstance deflection(List<KnowledgeArticle> articles);

    public static native TemplateInstance ideaNew(String error, String text);

    public static native TemplateInstance ticketList(Views.TicketListView v);

    public static native TemplateInstance ticketRows(List<Ticket> tickets, boolean itMode);

    public static native TemplateInstance ticketDetail(Views.TicketDetailView v);

    public static native TemplateInstance approvals(Views.ApprovalsView v);

    public static native TemplateInstance accessTokens(Views.AccessTokensView v);

    public static native TemplateInstance approvalDecided(Ticket t);

    public static native TemplateInstance error(int status, String title, String message);
}

package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.TicketCommentRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Writes timeline entries (comments, AI messages, audit events). */
@ApplicationScoped
public class TimelineService {

    @Inject
    TicketCommentRepository comments;

    public TicketComment comment(Ticket t, AppUser author, String body, boolean internal) {
        TicketComment c = new TicketComment();
        c.ticket = t;
        c.author = author;
        c.authorType = AuthorType.of(author.role);
        c.kind = CommentKind.COMMENT;
        c.body = body;
        c.internal = internal;
        comments.persist(c);
        return c;
    }

    public TicketComment ai(Ticket t, CommentKind kind, String body) {
        TicketComment c = new TicketComment();
        c.ticket = t;
        c.authorType = AuthorType.AI_AGENT;
        c.kind = kind;
        c.body = body;
        comments.persist(c);
        return c;
    }

    public TicketComment statusChange(Ticket t, AppUser actor, TicketStatus from, TicketStatus to, String text) {
        TicketComment c = new TicketComment();
        c.ticket = t;
        c.author = actor;
        c.authorType = actor == null ? AuthorType.SYSTEM : AuthorType.of(actor.role);
        c.kind = CommentKind.STATUS_CHANGE;
        c.oldStatus = from;
        c.newStatus = to;
        c.body = text;
        comments.persist(c);
        return c;
    }

    public TicketComment system(Ticket t, String text) {
        TicketComment c = new TicketComment();
        c.ticket = t;
        c.authorType = AuthorType.SYSTEM;
        c.kind = CommentKind.SYSTEM;
        c.body = text;
        comments.persist(c);
        return c;
    }
}

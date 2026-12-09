package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.SpaceRole;
import jakarta.persistence.Query;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link Viewer#canRead} as a SQL condition on {@code knowledge_article}, so that lists, full text search and
 * vector search only ever return what the person may read. Use {@link #where(String)} in a native query and
 * {@link #bind(Query)} before running it.
 */
public final class VisibilityFilter {

    private final List<Long> editorSpaces;
    private final List<Long> memberSpaces;
    private final List<String> groups;
    private final String locationLike;
    private final long userId;
    private final boolean excludeConfidential;

    public VisibilityFilter(Viewer v) {
        this(v, false);
    }

    /**
     * For other AI assistants (MCP): what the person may read, but never confidential articles –
     * their content must not leave BrainDesk towards an AI service.
     */
    public static VisibilityFilter forAssistant(Viewer v) {
        return new VisibilityFilter(v, true);
    }

    private VisibilityFilter(Viewer v, boolean excludeConfidential) {
        this.excludeConfidential = excludeConfidential;
        // never empty: "IN ()" is invalid SQL
        this.editorSpaces = orSentinel(new ArrayList<>(v.spacesWith(SpaceRole.EDITOR)), -1L);
        this.memberSpaces = orSentinel(new ArrayList<>(v.spacesWith(SpaceRole.MEMBER)), -1L);
        this.groups = orSentinel(new ArrayList<>(v.groups()), "-");
        this.locationLike = v.location() == null ? "-" : "%," + v.location().name() + ",%";
        this.userId = v.userId();
    }

    /** Condition for the article table alias {@code a}, in parentheses. */
    public String where(String a) {
        return "(" + (excludeConfidential ? a + ".visibility <> 'CONFIDENTIAL' AND (" : "(") + a + ".space_id IN (:vf_edit)"
                + " OR " + a + ".visibility = 'INTERNAL'"
                + " OR (" + a + ".visibility = 'LOCATION' AND (',' || coalesce(" + a + ".visible_locations, '') || ',') LIKE :vf_loc)"
                + " OR (" + a + ".visibility = 'SPACE' AND " + a + ".space_id IN (:vf_member))"
                + " OR (" + a + ".visibility = 'CONFIDENTIAL' AND EXISTS (SELECT 1 FROM kb_article_access vf_x"
                + " WHERE vf_x.article_id = " + a + ".id AND (vf_x.user_id = :vf_uid OR vf_x.group_id IN (:vf_groups))))))";
    }

    public boolean excludesConfidential() {
        return excludeConfidential;
    }

    public <Q extends Query> Q bind(Q q) {
        q.setParameter("vf_edit", editorSpaces);
        q.setParameter("vf_member", memberSpaces);
        q.setParameter("vf_groups", groups);
        q.setParameter("vf_loc", locationLike);
        q.setParameter("vf_uid", userId);
        return q;
    }

    private static <T> List<T> orSentinel(List<T> list, T sentinel) {
        if (list.isEmpty()) {
            list.add(sentinel);
        }
        return list;
    }
}

package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.Location;
import com.elsta.braindesk.entity.SpaceRole;
import com.elsta.braindesk.entity.Visibility;

import java.util.*;

/**
 * What the current person may see and do in the knowledge spaces – the single place where the visibility rules
 * live. {@link VisibilityFilter} is the same rule as SQL for lists and searches; both are covered by tests.
 *
 * @param spaceRoles    roles per space id, from personal assignments, Entra groups and implicit rules
 * @param platformAdmin manages spaces and groups (IT); does NOT grant reading restricted content
 */
public record Viewer(long userId, Location location, Set<String> groups, boolean platformAdmin,
                     Map<Long, Set<SpaceRole>> spaceRoles) {

    /** The facts about one article that decide who may read it. */
    public record ArticleRef(long spaceId, Visibility visibility, Collection<Location> locations,
                             Collection<Long> accessUsers, Collection<String> accessGroups) {
    }

    public Viewer {
        groups = groups == null ? Set.of() : Set.copyOf(groups);
        Map<Long, Set<SpaceRole>> copy = new HashMap<>();
        if (spaceRoles != null) {
            spaceRoles.forEach((k, v) -> copy.put(k, v == null || v.isEmpty() ? Set.of() : EnumSet.copyOf(v)));
        }
        spaceRoles = Map.copyOf(copy);
    }

    /** Does the person hold {@code role} in the space (directly or through a role that includes it)? */
    public boolean has(long spaceId, SpaceRole role) {
        return spaceRoles.getOrDefault(spaceId, Set.of()).stream().anyMatch(r -> r.includes(role));
    }

    /** Ids of the spaces in which the person holds {@code role}. */
    public Set<Long> spacesWith(SpaceRole role) {
        Set<Long> ids = new TreeSet<>();
        spaceRoles.forEach((space, roles) -> {
            if (roles.stream().anyMatch(r -> r.includes(role))) {
                ids.add(space);
            }
        });
        return ids;
    }

    public boolean canRead(ArticleRef a) {
        if (has(a.spaceId(), SpaceRole.EDITOR)) {
            return true; // editors and owners see everything in their space
        }
        return switch (a.visibility()) {
            case INTERNAL -> true;
            case LOCATION -> location != null && a.locations() != null && a.locations().contains(location);
            case SPACE -> has(a.spaceId(), SpaceRole.MEMBER);
            case CONFIDENTIAL -> (a.accessUsers() != null && a.accessUsers().contains(userId))
                    || (a.accessGroups() != null && a.accessGroups().stream().anyMatch(groups::contains));
        };
    }

    public boolean canEdit(long spaceId) {
        return has(spaceId, SpaceRole.EDITOR);
    }

    /** Maintain categories and roles of a space. */
    public boolean canManage(long spaceId) {
        return platformAdmin || has(spaceId, SpaceRole.OWNER);
    }

    public boolean isEditorAnywhere() {
        return !spacesWith(SpaceRole.EDITOR).isEmpty();
    }
}

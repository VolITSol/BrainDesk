package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.Location;
import com.elsta.braindesk.entity.SpaceRole;
import com.elsta.braindesk.entity.Visibility;
import com.elsta.braindesk.security.Viewer.ArticleRef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ViewerTest {

    private static final long IT = 1, QM = 2;
    private static final String QM_GROUP = "11111111-1111-1111-1111-111111111111";

    private static Viewer viewer(long id, Location loc, Set<String> groups, Map<Long, Set<SpaceRole>> roles) {
        return new Viewer(id, loc, groups, false, roles);
    }

    private static ArticleRef ref(long space, Visibility v) {
        return new ArticleRef(space, v, List.of(Location.KAINDORF), List.of(7L), List.of(QM_GROUP));
    }

    @Test
    void roleHierarchy() {
        assertTrue(SpaceRole.OWNER.includes(SpaceRole.EDITOR));
        assertTrue(SpaceRole.OWNER.includes(SpaceRole.MEMBER));
        assertTrue(SpaceRole.EDITOR.includes(SpaceRole.MEMBER));
        assertTrue(SpaceRole.HANDLER.includes(SpaceRole.MEMBER));
        assertFalse(SpaceRole.HANDLER.includes(SpaceRole.EDITOR));
        assertFalse(SpaceRole.EDITOR.includes(SpaceRole.OWNER));
        assertFalse(SpaceRole.MEMBER.includes(SpaceRole.EDITOR));
        assertFalse(SpaceRole.OWNER.includes(SpaceRole.HANDLER));
    }

    @Test
    void plainEmployee() {
        Viewer anna = viewer(1, Location.KAINDORF, Set.of(), Map.of());
        assertTrue(anna.canRead(ref(QM, Visibility.INTERNAL)));
        assertTrue(anna.canRead(ref(QM, Visibility.LOCATION)));
        assertFalse(anna.canRead(ref(QM, Visibility.SPACE)));
        assertFalse(anna.canRead(ref(QM, Visibility.CONFIDENTIAL)));
        assertFalse(anna.canEdit(QM));
        assertFalse(anna.canManage(QM));
        assertFalse(anna.isEditorAnywhere());

        Viewer emir = viewer(3, Location.TUZLA, Set.of(), Map.of());
        assertFalse(emir.canRead(ref(QM, Visibility.LOCATION)), "other location");
        Viewer noLocation = viewer(9, null, Set.of(), Map.of());
        assertFalse(noLocation.canRead(ref(QM, Visibility.LOCATION)));
    }

    @Test
    void memberReadsSpaceContentButNotConfidential() {
        Viewer m = viewer(3, Location.TUZLA, Set.of(), Map.of(QM, Set.of(SpaceRole.MEMBER)));
        assertTrue(m.canRead(ref(QM, Visibility.SPACE)));
        assertFalse(m.canRead(ref(IT, Visibility.SPACE)), "membership is per space");
        assertFalse(m.canRead(ref(QM, Visibility.CONFIDENTIAL)));
        assertFalse(m.canEdit(QM));

        Viewer h = viewer(3, Location.TUZLA, Set.of(), Map.of(QM, Set.of(SpaceRole.HANDLER)));
        assertTrue(h.canRead(ref(QM, Visibility.SPACE)));
        assertFalse(h.canEdit(QM));
    }

    @Test
    void confidentialByUserOrGroup() {
        Viewer named = viewer(7, Location.TUZLA, Set.of(), Map.of());
        assertTrue(named.canRead(ref(QM, Visibility.CONFIDENTIAL)));
        Viewer inGroup = viewer(4, Location.DESSAU, Set.of(QM_GROUP), Map.of());
        assertTrue(inGroup.canRead(ref(QM, Visibility.CONFIDENTIAL)));
        Viewer otherGroup = viewer(4, Location.DESSAU, Set.of("22222222-2222-2222-2222-222222222222"), Map.of());
        assertFalse(otherGroup.canRead(ref(QM, Visibility.CONFIDENTIAL)));
    }

    @Test
    void editorsAndOwnersSeeEverythingInTheirSpace() {
        Viewer editor = viewer(2, Location.TRUMAU, Set.of(), Map.of(QM, Set.of(SpaceRole.EDITOR)));
        for (Visibility v : Visibility.values()) {
            assertTrue(editor.canRead(ref(QM, v)), v.name());
        }
        assertFalse(editor.canRead(ref(IT, Visibility.CONFIDENTIAL)));
        assertTrue(editor.canEdit(QM));
        assertFalse(editor.canManage(QM));
        assertTrue(editor.isEditorAnywhere());

        Viewer owner = viewer(2, Location.TRUMAU, Set.of(), Map.of(QM, Set.of(SpaceRole.OWNER)));
        assertTrue(owner.canRead(ref(QM, Visibility.CONFIDENTIAL)));
        assertTrue(owner.canEdit(QM));
        assertTrue(owner.canManage(QM));
        assertEquals(Set.of(QM), owner.spacesWith(SpaceRole.MEMBER));
    }

    @Test
    void platformAdminManagesButDoesNotReadRestricted() {
        Viewer admin = new Viewer(5, Location.LUENEN, Set.of(), true, Map.of());
        assertTrue(admin.canManage(QM));
        assertFalse(admin.canEdit(QM));
        assertFalse(admin.canRead(ref(QM, Visibility.SPACE)));
        assertFalse(admin.canRead(ref(QM, Visibility.CONFIDENTIAL)));
    }
}

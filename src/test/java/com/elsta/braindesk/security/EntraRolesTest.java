package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.Role;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EntraRolesTest {

    @Test
    void noRolesMeansPlainUser() {
        assertEquals(new EntraRoles(Role.USER, false, false), EntraRoles.from(Set.of()));
        assertEquals(new EntraRoles(Role.USER, false, false), EntraRoles.from(null));
    }

    @Test
    void itAgentWinsOverApprover() {
        assertEquals(Role.IT_AGENT, EntraRoles.from(Set.of("APPROVER", "IT_AGENT")).role());
    }

    @Test
    void managingDirectorIsAlsoApprover() {
        EntraRoles r = EntraRoles.from(Set.of("MANAGING_DIRECTOR"));
        assertEquals(Role.APPROVER, r.role());
        assertTrue(r.managingDirector());
        assertFalse(r.hr());
    }

    @Test
    void hrFlagKeepsUserRole() {
        EntraRoles r = EntraRoles.from(Set.of("HR"));
        assertEquals(Role.USER, r.role());
        assertTrue(r.hr());
    }

    @Test
    void roleValuesAreCaseInsensitiveAndUnknownOnesIgnored() {
        EntraRoles r = EntraRoles.from(List.of(" it_agent ", "Something.Else", ""));
        assertEquals(Role.IT_AGENT, r.role());
        assertFalse(r.managingDirector());
    }
}

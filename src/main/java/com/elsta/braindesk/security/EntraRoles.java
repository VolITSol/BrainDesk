package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.Role;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Maps Entra ID app roles (claim {@code roles}) to BrainDesk role and flags.
 * <p>
 * App roles to define in the Entra app registration (value column):
 * <ul>
 *   <li>{@code IT_AGENT} – IT-Team</li>
 *   <li>{@code APPROVER} – Abteilungsleitung (Freigabe Stufe 1)</li>
 *   <li>{@code MANAGING_DIRECTOR} – Geschäftsführung (Freigabe Stufe 2)</li>
 *   <li>{@code HR} – Personalabteilung (beobachtet On-/Offboarding)</li>
 * </ul>
 * Users without any of these roles are plain {@link Role#USER}s.
 */
public record EntraRoles(Role role, boolean managingDirector, boolean hr) {

    public static final String IT_AGENT = "IT_AGENT";
    public static final String APPROVER = "APPROVER";
    public static final String MANAGING_DIRECTOR = "MANAGING_DIRECTOR";
    public static final String HR = "HR";

    public static EntraRoles from(Collection<String> tokenRoles) {
        Set<String> r = tokenRoles == null ? Set.of() : tokenRoles.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
        boolean md = r.contains(MANAGING_DIRECTOR);
        Role role;
        if (r.contains(IT_AGENT)) {
            role = Role.IT_AGENT;
        } else if (r.contains(APPROVER) || md) {
            // Geschäftsführung decides approvals, so it needs the approver views
            role = Role.APPROVER;
        } else {
            role = Role.USER;
        }
        return new EntraRoles(role, md, r.contains(HR));
    }
}

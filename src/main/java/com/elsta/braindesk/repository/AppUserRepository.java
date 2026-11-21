package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.Role;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class AppUserRepository implements PanacheRepository<AppUser> {

    public Optional<AppUser> findByEmail(String email) {
        return find("lower(email) = ?1 and active = true", email.toLowerCase()).firstResultOptional();
    }

    public Optional<AppUser> findByExternalId(String externalId) {
        return find("externalId = ?1 and active = true", externalId).firstResultOptional();
    }

    public List<AppUser> listActive() {
        return list("active = true order by role, name");
    }

    /** All active users alphabetically (e.g. for the watcher picker). */
    public List<AppUser> listActiveByName() {
        return list("active = true order by name");
    }

    /** Managers who can be chosen as Abteilungsleitung. */
    public List<AppUser> listApprovers() {
        return list("active = true and role = ?1 order by name", Role.APPROVER);
    }

    /** Geschäftsführung – second approval stage for on-/offboarding. */
    public Optional<AppUser> findManagingDirector() {
        return find("active = true and managingDirector = true order by id").firstResultOptional();
    }

    public List<AppUser> listHr() {
        return list("active = true and hr = true order by name");
    }
}

package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.AppUser;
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
}

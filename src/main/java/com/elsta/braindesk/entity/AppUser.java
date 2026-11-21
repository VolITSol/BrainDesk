package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

@Entity
@Table(name = "app_user")
@TemplateData
public class AppUser extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, length = 120)
    public String name;

    @Column(nullable = false, unique = true, length = 200)
    public String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Location location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Role role;

    @Column(length = 120)
    public String department;

    @Column(name = "job_title", length = 120)
    public String jobTitle;

    /** Responsible approver (Führungskraft). */
    @ManyToOne
    @JoinColumn(name = "manager_id")
    public AppUser manager;

    /** Subject / object id from the identity provider (Entra ID) – reserved for OIDC. */
    @Column(name = "external_id", unique = true, length = 200)
    public String externalId;

    @Column(nullable = false)
    public boolean active = true;

    /** Geschäftsführung – second approval stage for on-/offboarding. */
    @Column(name = "managing_director", nullable = false)
    public boolean managingDirector;

    /** Personalabteilung – automatically watches on-/offboarding tickets. */
    @Column(nullable = false)
    public boolean hr;

    public Long getManagerId() {
        return manager == null ? null : manager.id;
    }

    public String getInitials() {
        String[] parts = name.trim().split("\\s+");
        String first = parts[0].substring(0, 1);
        String last = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase();
    }

    public String getFirstName() {
        return name.trim().split("\\s+")[0];
    }

    public boolean isItAgent() {
        return role == Role.IT_AGENT;
    }

    public boolean isApprover() {
        return role == Role.APPROVER;
    }
}

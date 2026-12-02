package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A role in a knowledge space, given to one person or one Entra group. */
@Entity
@Table(name = "space_role")
@TemplateData
public class SpaceRoleAssignment extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "space_id")
    public KnowledgeSpace space;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public SpaceRole role;

    @ManyToOne
    @JoinColumn(name = "user_id")
    public AppUser user;

    @ManyToOne
    @JoinColumn(name = "group_id")
    public EntraGroup group;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt = LocalDateTime.now();

    @ManyToOne
    @JoinColumn(name = "created_by")
    public AppUser createdBy;

    public String getPrincipalName() {
        return user != null ? user.name : group.displayName;
    }

    public boolean isGroup() {
        return group != null;
    }
}

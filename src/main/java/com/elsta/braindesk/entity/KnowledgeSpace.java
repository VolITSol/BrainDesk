package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A knowledge space owned by one department, e.g. IT or Qualität. */
@Entity
@Table(name = "knowledge_space")
@TemplateData
public class KnowledgeSpace extends PanacheEntityBase {

    /** Slug of the space that holds all IT content; IT agents are its owners. */
    public static final String IT = "it";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 40)
    public String slug;

    @Column(name = "name_de", nullable = false, length = 120)
    public String nameDe;
    @Column(name = "name_en", length = 120)
    public String nameEn;
    @Column(name = "name_sl", length = 120)
    public String nameSl;
    @Column(name = "name_bs", length = 120)
    public String nameBs;

    @Column(name = "description_de", length = 400)
    public String descriptionDe;
    @Column(name = "description_en", length = 400)
    public String descriptionEn;
    @Column(name = "description_sl", length = 400)
    public String descriptionSl;
    @Column(name = "description_bs", length = 400)
    public String descriptionBs;

    @Column(nullable = false, length = 40)
    public String icon = "book-open";

    @Enumerated(EnumType.STRING)
    @Column(name = "default_visibility", nullable = false, length = 20)
    public Visibility defaultVisibility = Visibility.INTERNAL;

    @Column(name = "sort_order", nullable = false)
    public int sortOrder = 100;

    @Column(nullable = false)
    public boolean active = true;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt = LocalDateTime.now();

    public String getName() {
        return Localized.pick(nameDe, nameEn, nameSl, nameBs);
    }

    public String getDescription() {
        return Localized.pick(descriptionDe, descriptionEn, descriptionSl, descriptionBs);
    }

    public boolean isIt() {
        return IT.equals(slug);
    }
}

package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

/** Category within a knowledge space, optionally nested via {@link #parent}. */
@Entity
@Table(name = "kb_category")
@TemplateData
public class KbCategory extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    @JoinColumn(name = "space_id")
    public KnowledgeSpace space;

    @ManyToOne
    @JoinColumn(name = "parent_id")
    public KbCategory parent;

    /** Former enum constant of the built-in IT categories (null for categories created later). */
    @Column(length = 40)
    public String code;

    @Column(name = "name_de", nullable = false, length = 120)
    public String nameDe;
    @Column(name = "name_en", length = 120)
    public String nameEn;
    @Column(name = "name_sl", length = 120)
    public String nameSl;
    @Column(name = "name_bs", length = 120)
    public String nameBs;

    @Column(nullable = false, length = 40)
    public String icon = "folder";

    @Column(name = "sort_order", nullable = false)
    public int sortOrder = 100;

    @Column(nullable = false)
    public boolean active = true;

    public String getLabel() {
        return Localized.pick(nameDe, nameEn, nameSl, nameBs);
    }

    /** "Prüfmittel › Messschieber" for nested categories. */
    public String getPath() {
        return parent == null ? getLabel() : parent.getPath() + " › " + getLabel();
    }

    public String getIcon() {
        return icon;
    }

    /** Value used in filter URLs and forms. */
    public String getCode() {
        return String.valueOf(id);
    }

    public int getDepth() {
        return parent == null ? 0 : parent.getDepth() + 1;
    }
}

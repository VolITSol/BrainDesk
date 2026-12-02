package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

/** Who may read a confidential article: one person or one Entra group. */
@Entity
@Table(name = "kb_article_access")
@TemplateData
public class ArticleAccess extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "article_id")
    public KnowledgeArticle article;

    @ManyToOne
    @JoinColumn(name = "user_id")
    public AppUser user;

    @ManyToOne
    @JoinColumn(name = "group_id")
    public EntraGroup group;

    public String getPrincipalName() {
        return user != null ? user.name : group.displayName;
    }
}

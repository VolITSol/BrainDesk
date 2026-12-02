package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

/** An Entra security group registered for use in BrainDesk (space roles, confidential articles). */
@Entity
@Table(name = "entra_group")
@TemplateData
public class EntraGroup extends PanacheEntityBase {

    /** Object id from Entra ID. */
    @Id
    @Column(name = "group_id", length = 64)
    public String groupId;

    @Column(name = "display_name", nullable = false, length = 200)
    public String displayName;
}

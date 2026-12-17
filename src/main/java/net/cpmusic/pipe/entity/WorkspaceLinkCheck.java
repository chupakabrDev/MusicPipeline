package net.cpmusic.pipe.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Getter
@Setter
@Entity
@Table(
        name = "workspace_link_check",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_check_workspace_link",
                columnNames = {"workspace_id", "link"}
        )
)
public class WorkspaceLinkCheck {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workspace_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Workspace workspace;

    // nullable: строка вставляется раньше, чем появляется DownloadLinkData
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "link_id", unique = true)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private DownloadLinkData downloadLinkData;

    @Column(name = "link", nullable = false)
    private String link;
}